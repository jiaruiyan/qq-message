package cn.qiufengluoyue.bot;

import cn.qiufengluoyue.po.UserConfig;
import cn.qiufengluoyue.service.UserConfigService;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 基于 Steam Web API（IGameServersService/GetServerList/v1）的服务器状态查询客户端
 * <p>
 * 使用任务创建者在 {@code user_config} 中的 Steam 配置。
 * </p>
 *
 * @author 索尔
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SteamServerQueryClient {

    private static final int CS2_APP_ID = 730;
    private static final int MAX_SERVERS_PER_QUERY = 100;
    private static final String DEFAULT_STEAM_BASE_URL = "https://api.steampowered.com";
    private static final int DEFAULT_STEAM_TIMEOUT_MS = 30000;

    private static final int MAX_CACHED_HTTP_CLIENTS = 32;

    private final UserConfigService userConfigService;
    private final Map<String, HttpClient> httpClientCache = new ConcurrentHashMap<>();

    public record ServerInfo(String addr, String serverName, String mapName, int players, int maxPlayers) {
    }

    public record QueryResult(List<ServerInfo> servers, String errorMsg) {
    }

    public List<ServerInfo> query(Integer gameType, String serverAddr) {
        return query(null, gameType, serverAddr);
    }

    public List<ServerInfo> query(Integer userId, Integer gameType, String serverAddr) {
        return queryWithStatus(userId, gameType, serverAddr).servers();
    }

    /**
     * 按指定用户的 Steam Web API 配置查询指定 ip 或 ip:port 的服务器列表，同时返回错误信息用于任务状态反馈。
     */
    public QueryResult queryWithStatus(Integer userId, Integer gameType, String serverAddr) {
        EffectiveSteamConfig cfg = resolveConfig(userId);
        if (!StringUtils.hasText(cfg.apiKey())) {
            log.warn("用户 {} 未配置 Steam Web API Key，跳过服务器查询: {}", userId, serverAddr);
            return new QueryResult(Collections.emptyList(), "未配置 Steam Web API Key，请先前往「配置设置」填写");
        }
        if (!StringUtils.hasText(serverAddr)) {
            return new QueryResult(Collections.emptyList(), null);
        }
        Integer appId = resolveAppId(gameType);
        if (appId == null) {
            log.warn("不支持的游戏类型，无法映射 Steam appId: gameType={}", gameType);
            return new QueryResult(Collections.emptyList(), "不支持的游戏类型：" + gameType);
        }

        String trimmed = serverAddr.trim();
        boolean hasPort = trimmed.contains(":");
        String filter = "\\appid\\" + appId + "\\addr\\" + trimmed;
        String baseUrl = cfg.baseUrl().trim().replaceAll("/+$", "");
        String url = baseUrl + "/IGameServersService/GetServerList/v1/"
                + "?key=" + urlEncode(cfg.apiKey().trim())
                + "&limit=" + MAX_SERVERS_PER_QUERY
                + "&filter=" + urlEncode(filter);

        try {
            HttpClient client = getOrCreateClient(cfg);
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(cfg.timeoutMs()))
                    .GET()
                    .build();

            log.info("Steam Web API 请求, userId={}, baseUrl={}, filter={}, limit={}",
                    userId, baseUrl, filter, MAX_SERVERS_PER_QUERY);
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            log.info("Steam Web API 响应, addr={}, status={}, body={}",
                    trimmed, response.statusCode(), response.body());
            if (response.statusCode() != 200) {
                log.warn("Steam Web API 返回非 200 状态, addr={}, status={}", trimmed, response.statusCode());
                return new QueryResult(Collections.emptyList(), "Steam API 返回 HTTP " + response.statusCode());
            }

            JSONObject root = JSON.parseObject(response.body());
            JSONObject respObj = root == null ? null : root.getJSONObject("response");
            JSONArray servers = respObj == null ? null : respObj.getJSONArray("servers");
            if (servers == null || servers.isEmpty()) {
                log.warn("Steam Web API 未查到在线服务器, addr={}", trimmed);
                return new QueryResult(Collections.emptyList(), "未查到在线服务器（" + trimmed + "）");
            }

            List<ServerInfo> matched = new ArrayList<>();
            for (int i = 0; i < servers.size(); i++) {
                JSONObject server = servers.getJSONObject(i);
                if (server == null) {
                    continue;
                }
                String actualAddr = server.getString("addr");
                if (hasPort && !trimmed.equalsIgnoreCase(actualAddr)) {
                    continue;
                }
                matched.add(new ServerInfo(
                        StringUtils.hasText(actualAddr) ? actualAddr.trim() : trimmed,
                        server.getString("name"),
                        server.getString("map"),
                        server.getIntValue("players"),
                        server.getIntValue("max_players")
                ));
            }
            return new QueryResult(matched, null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new QueryResult(Collections.emptyList(), "查服任务被中断");
        } catch (Exception e) {
            log.warn("调用 Steam Web API 查询服务器失败, addr={}, reason={}", trimmed, e.getMessage());
            return new QueryResult(Collections.emptyList(), "Steam API 请求异常：" + e.getMessage());
        }
    }

    private EffectiveSteamConfig resolveConfig(Integer userId) {
        UserConfig uc = userConfigService.findDecryptedByUserId(userId);
        if (uc == null) {
            return new EffectiveSteamConfig("", DEFAULT_STEAM_BASE_URL, DEFAULT_STEAM_TIMEOUT_MS, "", null);
        }
        String apiKey = trimToEmpty(uc.getSteamApiKey());
        String baseUrl = StringUtils.hasText(uc.getSteamApiBaseUrl())
                ? uc.getSteamApiBaseUrl().trim()
                : DEFAULT_STEAM_BASE_URL;
        int timeoutMs = Math.max(
                uc.getSteamApiTimeoutMs() != null ? uc.getSteamApiTimeoutMs() : DEFAULT_STEAM_TIMEOUT_MS,
                1000);
        String proxyHost = trimToEmpty(uc.getSteamProxyHost());
        Integer proxyPort = uc.getSteamProxyPort();
        return new EffectiveSteamConfig(apiKey, baseUrl, timeoutMs, proxyHost, proxyPort);
    }

    private HttpClient getOrCreateClient(EffectiveSteamConfig cfg) {
        String proxyKey = StringUtils.hasText(cfg.proxyHost()) && cfg.proxyPort() != null && cfg.proxyPort() > 0
                ? cfg.proxyHost().trim() + ":" + cfg.proxyPort()
                : "";
        String key = cfg.timeoutMs() + "|" + proxyKey;
        HttpClient cached = httpClientCache.get(key);
        if (cached != null) {
            return cached;
        }
        if (httpClientCache.size() >= MAX_CACHED_HTTP_CLIENTS) {
            httpClientCache.clear();
        }
        return httpClientCache.computeIfAbsent(key, k -> {
            HttpClient.Builder builder = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(cfg.timeoutMs()));
            if (StringUtils.hasText(proxyKey)) {
                builder.proxy(ProxySelector.of(
                        new InetSocketAddress(cfg.proxyHost().trim(), cfg.proxyPort())));
            }
            return builder.build();
        });
    }

    private static Integer resolveAppId(Integer gameType) {
        if (gameType == null || gameType == 1) {
            return CS2_APP_ID;
        }
        return null;
    }

    private static String trimToEmpty(String value) {
        return StringUtils.hasText(value) ? value.trim() : "";
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private record EffectiveSteamConfig(
            String apiKey,
            String baseUrl,
            int timeoutMs,
            String proxyHost,
            Integer proxyPort
    ) {
    }
}
