package cn.qiufengluoyue.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * 单条服务器查询目标配置（ip:port + 查询模式）
 */
@Getter
@Setter
@ToString
@NoArgsConstructor
public class ServerTarget {

    /**
     * 默认模式：优先按 IP 走 Steam Web API，未返回对应 ip:port 时再走 UDP A2S_INFO
     */
    public static final String MODE_STEAM_THEN_A2S = "STEAM_THEN_A2S";

    /**
     * 仅按 IP 走 Steam Web API，未返回时不执行 UDP A2S_INFO
     */
    public static final String MODE_STEAM_ONLY = "STEAM_ONLY";

    /**
     * 跳过 Steam Web API，直接执行 UDP A2S_INFO 查询
     */
    public static final String MODE_A2S_ONLY = "A2S_ONLY";

    /**
     * 服务器地址（严格 ip:port 格式，如 202.189.10.196:27002）
     */
    private String addr;

    /**
     * 查询模式：STEAM_THEN_A2S（默认） / STEAM_ONLY / A2S_ONLY
     */
    private String queryMode = MODE_STEAM_THEN_A2S;

    public ServerTarget(String addr) {
        this.addr = addr;
        this.queryMode = MODE_STEAM_THEN_A2S;
    }

    public ServerTarget(String addr, String queryMode) {
        this.addr = addr;
        this.queryMode = normalizeModeOrDefault(queryMode);
    }

    /**
     * 校验并返回标准化的查询模式；为空时默认 STEAM_THEN_A2S，非法值返回 null。
     */
    public static String parseValidModeOrNull(String rawMode) {
        if (!StringUtils.hasText(rawMode)) {
            return MODE_STEAM_THEN_A2S;
        }
        String upper = rawMode.trim().toUpperCase(Locale.ROOT);
        return switch (upper) {
            case MODE_STEAM_THEN_A2S, MODE_STEAM_ONLY, MODE_A2S_ONLY -> upper;
            default -> null;
        };
    }

    public static String normalizeModeOrDefault(String rawMode) {
        String valid = parseValidModeOrNull(rawMode);
        return valid != null ? valid : MODE_STEAM_THEN_A2S;
    }

    public String effectiveMode() {
        return normalizeModeOrDefault(queryMode);
    }
}
