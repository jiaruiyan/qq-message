package cn.qiufengluoyue.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Steam Web API 配置（用于调用 IGameServersService/GetServerList/v1 查询游戏服务器）
 *
 * @author 索尔
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.steam")
public class SteamProperties {

    /**
     * Steam Web API Key（必填，通过环境变量 STEAM_API_KEY 注入）
     */
    private String apiKey = "";

    /**
     * Steam Web API 基地址，支持替换为反代域名
     */
    private String baseUrl = "https://api.steampowered.com";

    /**
     * 单次查询超时（毫秒）
     */
    private int timeoutMs = 5000;

    /**
     * 可选 HTTP 代理主机（如 Clash/v2ray 本地代理 127.0.0.1）；留空则直连
     */
    private String proxyHost = "";

    /**
     * 可选 HTTP 代理端口（如 7890）；需与 proxyHost 同时有效才启用代理
     */
    private Integer proxyPort;
}
