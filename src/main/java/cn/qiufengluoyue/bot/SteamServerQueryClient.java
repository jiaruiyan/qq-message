package cn.qiufengluoyue.bot;

import cn.qiufengluoyue.config.SteamProperties;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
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

/**
 * 基于 Steam Web API（IGameServersService/GetServerList/v1）的服务器状态查询客户端
 *
 * @author 索尔
 */
@Slf4j
@Component
public class SteamServerQueryClient {

    private static final int CS2_APP_ID = 730;
    private static final int MAX_SERVERS_PER_QUERY = 100;

    private final SteamProperties properties;
    private final HttpClient httpClient;

    public SteamServerQueryClient(SteamProperties properties) {
        this.properties = properties;
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(properties.getTimeoutMs(), 1000)));
        if (StringUtils.hasText(properties.getProxyHost())
                && properties.getProxyPort() != null && properties.getProxyPort() > 0) {
            builder.proxy(ProxySelector.of(
                    new InetSocketAddress(properties.getProxyHost().trim(), properties.getProxyPort())));
            log.info("Steam Web API 已启用 HTTP 代理: {}:{}",
                    properties.getProxyHost().trim(), properties.getProxyPort());
        }
        this.httpClient = builder.build();
    }

    public record ServerInfo(String addr, String serverName, String mapName, int players, int maxPlayers) {
    }

    /**
     * 通过 Steam Web API 查询指定 ip 或 ip:port 的服务器列表；未配置 key 或查询失败返回空列表。
     * <p>
     * 同一 IP 下可能挂了多个不同端口的实例，因此不能用 limit=1，需要拉回该 IP 下的全部实例后按端口精确过滤；
     * 若配置未带端口，则返回该 IP 下所有在线实例。
     * </p>
     */
    public List<ServerInfo> query(Integer gameType, String serverAddr) {
        if (!StringUtils.hasText(properties.getApiKey())) {
            log.warn("未配置 app.steam.api-key（STEAM_API_KEY），跳过服务器查询: {}", serverAddr);
            return Collections.emptyList();
        }
        if (!StringUtils.hasText(serverAddr)) {
            return Collections.emptyList();
        }
        Integer appId = resolveAppId(gameType);
        if (appId == null) {
            log.warn("不支持的游戏类型，无法映射 Steam appId: gameType={}", gameType);
            return Collections.emptyList();
        }

        String trimmed = serverAddr.trim();
        boolean hasPort = trimmed.contains(":");
        String filter = "\\appid\\" + appId + "\\addr\\" + trimmed;
        String baseUrl = properties.getBaseUrl().trim().replaceAll("/+$", "");
        String url = baseUrl + "/IGameServersService/GetServerList/v1/"
                + "?key=" + urlEncode(properties.getApiKey().trim())
                + "&limit=" + MAX_SERVERS_PER_QUERY
                + "&filter=" + urlEncode(filter);

        try {
            int timeoutMs = Math.max(properties.getTimeoutMs(), 1000);
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .GET()
                    .build();

            log.info("Steam Web API 请求, baseUrl={}, filter={}, limit={}",
                    baseUrl, filter, MAX_SERVERS_PER_QUERY);
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            log.info("Steam Web API 响应, addr={}, status={}, body={}",
                    trimmed, response.statusCode(), response.body());
            if (response.statusCode() != 200) {
                log.warn("Steam Web API 返回非 200 状态, addr={}, status={}", trimmed, response.statusCode());
                return Collections.emptyList();
            }

            JSONObject root = JSON.parseObject(response.body());
            JSONObject respObj = root == null ? null : root.getJSONObject("response");
            JSONArray servers = respObj == null ? null : respObj.getJSONArray("servers");
            if (servers == null || servers.isEmpty()) {
                log.warn("Steam Web API 未查到在线服务器, addr={}", trimmed);
                return Collections.emptyList();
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
            return matched;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Collections.emptyList();
        } catch (Exception e) {
            log.warn("调用 Steam Web API 查询服务器失败, addr={}, reason={}", trimmed, e.getMessage());
            return Collections.emptyList();
        }
    }

    private static Integer resolveAppId(Integer gameType) {
        if (gameType == null || gameType == 1) {
            return CS2_APP_ID;
        }
        return null;
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
