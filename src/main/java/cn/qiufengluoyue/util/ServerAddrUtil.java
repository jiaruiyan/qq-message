package cn.qiufengluoyue.util;

import cn.qiufengluoyue.common.BizException;
import org.springframework.util.StringUtils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 服务器地址（严格 IPv4:Port 格式）解析与强校验工具类
 */
public final class ServerAddrUtil {

    private static final Pattern IPV4_PORT_PATTERN = Pattern.compile(
            "^((?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(?:\\.(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}):([1-9]\\d{0,4})$"
    );

    private ServerAddrUtil() {
    }

    public record HostPort(String ip, int port) {
        public String addr() {
            return ip + ":" + port;
        }
    }

    /**
     * 解析严格的 IPv4:Port 字符串；不合法时返回 null。
     */
    public static HostPort parseIpPortOrNull(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String trimmed = raw.trim();
        Matcher matcher = IPV4_PORT_PATTERN.matcher(trimmed);
        if (!matcher.matches()) {
            return null;
        }
        String ip = matcher.group(1);
        if ("0.0.0.0".equals(ip)) {
            return null;
        }
        int port;
        try {
            port = Integer.parseInt(matcher.group(2));
        } catch (NumberFormatException e) {
            return null;
        }
        if (port < 1 || port > 65535) {
            return null;
        }
        return new HostPort(ip, port);
    }

    public static boolean isValidIpPort(String raw) {
        return parseIpPortOrNull(raw) != null;
    }

    /**
     * 强校验服务器地址必须为合法的 ip:port（IPv4 + 1~65535 端口），并返回去除首尾空白后的标准 ip:port。
     */
    public static String requireIpPort(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        HostPort parsed = parseIpPortOrNull(trimmed);
        if (parsed == null) {
            throw new BizException("服务器地址「" + trimmed + "」格式不正确，须为 ip:port 格式（端口 1-65535，如 127.0.0.1:27015）");
        }
        return parsed.addr();
    }
}
