package cn.qiufengluoyue.bot;

import cn.qiufengluoyue.po.UserConfig;
import cn.qiufengluoyue.service.UserConfigService;
import cn.qiufengluoyue.util.ServerAddrUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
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
import java.util.Arrays;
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
    private static final int DEFAULT_UDP_TIMEOUT_MS = 3000;
    private static final int DEFAULT_UDP_RETRY_COUNT = 2;
    private static final int UDP_BUFFER_SIZE = 4096;
    private static final int MAX_UDP_CHALLENGE_RETRIES = 2;

    /**
     * Valve 标准 A2S_INFO 查询报文：0xFFFFFFFF + 'T'(0x54) + "Source Engine Query\0"
     */
    private static final byte[] A2S_INFO_REQUEST = new byte[]{
            (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF,
            0x54,
            'S', 'o', 'u', 'r', 'c', 'e', ' ',
            'E', 'n', 'g', 'i', 'n', 'e', ' ',
            'Q', 'u', 'e', 'r', 'y', 0x00
    };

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
                if (!hasPort && StringUtils.hasText(actualAddr)) {
                    int colon = actualAddr.lastIndexOf(':');
                    String actualHost = colon > 0 ? actualAddr.substring(0, colon).trim() : actualAddr.trim();
                    if (!trimmed.equalsIgnoreCase(actualHost)) {
                        continue;
                    }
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

    /**
     * 通过 Valve 标准 UDP A2S_INFO 协议直连查询单个 ip:port 服务器状态（含 CS2 0x41 Challenge 二次握手）。
     * <p>
     * 当 Steam Web API 返回结果中未包含目标 ip:port（如高防/BGP 转发节点或未上报 Master Server）时调用。
     * </p>
     */
    public QueryResult queryByUdp(String serverAddr) {
        return queryByUdp(serverAddr, DEFAULT_UDP_TIMEOUT_MS, DEFAULT_UDP_RETRY_COUNT);
    }

    public QueryResult queryByUdp(Integer userId, String serverAddr) {
        UserConfig uc = userConfigService.findByUserId(userId);
        int timeoutMs = (uc != null && uc.getA2sTimeoutMs() != null)
                ? uc.getA2sTimeoutMs()
                : DEFAULT_UDP_TIMEOUT_MS;
        int retryCount = (uc != null && uc.getA2sRetryCount() != null)
                ? uc.getA2sRetryCount()
                : DEFAULT_UDP_RETRY_COUNT;
        return queryByUdp(serverAddr, timeoutMs, retryCount);
    }

    public QueryResult queryByUdp(String serverAddr, int timeoutMs) {
        return queryByUdp(serverAddr, timeoutMs, DEFAULT_UDP_RETRY_COUNT);
    }

    public QueryResult queryByUdp(String serverAddr, int timeoutMs, int retryCount) {
        ServerAddrUtil.HostPort hp = ServerAddrUtil.parseIpPortOrNull(serverAddr);
        if (hp == null) {
            return new QueryResult(Collections.emptyList(),
                    "UDP 查询地址必须为合法的 ip:port 格式：" + (serverAddr == null ? "" : serverAddr.trim()));
        }
        String normalizedAddr = hp.addr();
        int effectiveTimeout = Math.max(timeoutMs, 500);
        int maxRetries = Math.max(retryCount, 0);
        int totalAttempts = 1 + maxRetries;

        QueryResult lastFailure = null;
        for (int attempt = 1; attempt <= totalAttempts; attempt++) {
            long startNanos = System.nanoTime();
            int challengeRetries = 0;
            long challengeCostMs = 0L;

            try (DatagramSocket socket = new DatagramSocket()) {
                socket.setSoTimeout(effectiveTimeout);
                InetSocketAddress target = new InetSocketAddress(hp.ip(), hp.port());
                if (target.isUnresolved()) {
                    return new QueryResult(Collections.emptyList(), "无法解析服务器地址（" + normalizedAddr + "）");
                }

                byte[] recvBuf = new byte[UDP_BUFFER_SIZE];
                DatagramPacket sendPacket = new DatagramPacket(A2S_INFO_REQUEST, A2S_INFO_REQUEST.length, target);
                socket.send(sendPacket);

                DatagramPacket recvPacket = new DatagramPacket(recvBuf, recvBuf.length);
                socket.receive(recvPacket);

                while (challengeRetries < MAX_UDP_CHALLENGE_RETRIES
                        && recvPacket.getLength() >= 9
                        && isSinglePacketHeader(recvBuf)
                        && recvBuf[4] == 0x41) {
                    if (challengeRetries == 0) {
                        challengeCostMs = elapsedMillis(startNanos);
                    }
                    byte[] challengeReq = Arrays.copyOf(A2S_INFO_REQUEST, A2S_INFO_REQUEST.length + 4);
                    System.arraycopy(recvBuf, 5, challengeReq, A2S_INFO_REQUEST.length, 4);
                    socket.send(new DatagramPacket(challengeReq, challengeReq.length, target));
                    recvPacket.setLength(recvBuf.length);
                    socket.receive(recvPacket);
                    challengeRetries++;
                    challengeCostMs = elapsedMillis(startNanos) - challengeCostMs > 0 && challengeRetries > 1
                            ? elapsedMillis(startNanos)
                            : challengeCostMs;
                }

                long totalCostMs = elapsedMillis(startNanos);
                int len = recvPacket.getLength();
                if (len < 6 || !isSinglePacketHeader(recvBuf)) {
                    log.warn("UDP A2S 返回异常报文头, addr={}, attempt={}/{}, len={}, challengeRetries={}, costMs={}",
                            normalizedAddr, attempt, totalAttempts, len, challengeRetries, totalCostMs);
                    lastFailure = new QueryResult(Collections.emptyList(), "UDP 响应报文格式无效（" + normalizedAddr + "）");
                    continue;
                }

                ParsedA2sDetail detail = parseA2sInfoPayload(normalizedAddr, recvBuf, len);
                if (detail == null) {
                    log.warn("UDP A2S 报文解析失败, addr={}, attempt={}/{}, type=0x{}, challengeRetries={}, costMs={}",
                            normalizedAddr, attempt, totalAttempts, String.format("%02X", recvBuf[4]), challengeRetries, totalCostMs);
                    lastFailure = new QueryResult(Collections.emptyList(), "UDP 响应报文解析失败（" + normalizedAddr + "）");
                    continue;
                }

                ServerInfo parsed = detail.serverInfo();
                log.info("UDP A2S 查询成功, addr={}, attempt={}/{}, name={}, map={}, players={}/{}(bots={}), protocol={}, version={}, challengeRetries={}, challengeCostMs={}, totalCostMs={}",
                        normalizedAddr, attempt, totalAttempts, parsed.serverName(), parsed.mapName(),
                        parsed.players(), parsed.maxPlayers(), detail.bots(),
                        detail.protocol(), detail.version(),
                        challengeRetries, challengeCostMs, totalCostMs);
                return new QueryResult(List.of(parsed), null);
            } catch (IOException e) {
                long costMs = elapsedMillis(startNanos);
                log.warn("UDP A2S 查询失败, addr={}, attempt={}/{}, challengeRetries={}, costMs={}, reason={}",
                        normalizedAddr, attempt, totalAttempts, challengeRetries, costMs, e.getMessage());
                lastFailure = new QueryResult(Collections.emptyList(),
                        "未查到在线服务器（" + normalizedAddr + "，UDP 查询失败：" + e.getMessage() + "）");
            }
        }
        return lastFailure != null
                ? lastFailure
                : new QueryResult(Collections.emptyList(), "未查到在线服务器（" + normalizedAddr + "）");
    }

    private static long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private static boolean isSinglePacketHeader(byte[] buf) {
        return buf[0] == (byte) 0xFF
                && buf[1] == (byte) 0xFF
                && buf[2] == (byte) 0xFF
                && buf[3] == (byte) 0xFF;
    }

    private static ParsedA2sDetail parseA2sInfoPayload(String normalizedAddr, byte[] buf, int len) {
        ByteCursor cursor = new ByteCursor(buf, 5, len);
        byte headerType = buf[4];
        if (headerType == 0x49) {
            // Source / CS2 A2S_INFO 响应 (0x49 = 'I')
            int protocol = cursor.readUnsignedByte();
            if (protocol < 0) {
                return null;
            }
            String serverName = cursor.readCString();
            String mapName = cursor.readCString();
            String folder = cursor.readCString();
            String game = cursor.readCString();
            if (serverName == null || mapName == null || folder == null || game == null) {
                return null;
            }
            if (!cursor.skip(2)) {
                return null; // 16-bit Steam AppID
            }
            int players = cursor.readUnsignedByte();
            int maxPlayers = cursor.readUnsignedByte();
            if (players < 0 || maxPlayers < 0) {
                return null;
            }
            int bots = Math.max(cursor.readUnsignedByte(), 0);
            String version = "-";
            // serverType(1) + environment(1) + visibility(1) + vac(1) 后紧跟 version 字符串
            if (cursor.skip(4)) {
                String parsedVer = cursor.readCString();
                if (StringUtils.hasText(parsedVer)) {
                    version = parsedVer.trim();
                }
            }
            ServerInfo info = new ServerInfo(normalizedAddr, serverName, mapName, players, maxPlayers);
            return new ParsedA2sDetail(info, protocol, bots, version);
        }
        if (headerType == 0x6D) {
            // 兼容旧版 GoldSrc A2S_INFO 响应 (0x6D = 'm')
            String address = cursor.readCString();
            String serverName = cursor.readCString();
            String mapName = cursor.readCString();
            String folder = cursor.readCString();
            String game = cursor.readCString();
            if (address == null || serverName == null || mapName == null || folder == null || game == null) {
                return null;
            }
            int players = cursor.readUnsignedByte();
            int maxPlayers = cursor.readUnsignedByte();
            if (players < 0 || maxPlayers < 0) {
                return null;
            }
            int protocol = Math.max(cursor.readUnsignedByte(), 0);
            ServerInfo info = new ServerInfo(normalizedAddr, serverName, mapName, players, maxPlayers);
            return new ParsedA2sDetail(info, protocol, 0, "-");
        }
        return null;
    }

    private record ParsedA2sDetail(ServerInfo serverInfo, int protocol, int bots, String version) {
    }

    private static final class ByteCursor {
        private final byte[] buf;
        private final int limit;
        private int pos;

        private ByteCursor(byte[] buf, int start, int limit) {
            this.buf = buf;
            this.pos = start;
            this.limit = limit;
        }

        private boolean skip(int bytes) {
            if (pos + bytes > limit) {
                return false;
            }
            pos += bytes;
            return true;
        }

        private int readUnsignedByte() {
            if (pos >= limit) {
                return -1;
            }
            return Byte.toUnsignedInt(buf[pos++]);
        }

        private String readCString() {
            if (pos >= limit) {
                return null;
            }
            int start = pos;
            while (pos < limit && buf[pos] != 0) {
                pos++;
            }
            if (pos >= limit) {
                return null;
            }
            String str = new String(buf, start, pos - start, StandardCharsets.UTF_8);
            pos++; // skip '\0'
            return str;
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
