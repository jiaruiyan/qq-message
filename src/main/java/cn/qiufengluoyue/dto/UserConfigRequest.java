package cn.qiufengluoyue.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * 用户个人配置保存请求（密钥字段只写，留空时保留原有密钥）
 *
 * @author YJR
 */
@Getter
@Setter
@ToString
public class UserConfigRequest {

    private String cosBucket;

    private String cosRegion;

    @ToString.Exclude
    private String cosSecretId;

    @ToString.Exclude
    private String cosSecretKey;

    private Boolean clearCosSecretId;

    private Boolean clearCosSecretKey;

    private String cosBaseUrl;

    private String cosKeyPrefix;

    private Long cosUploadExpireSeconds;

    @ToString.Exclude
    private String steamApiKey;

    private Boolean clearSteamApiKey;

    private String steamApiBaseUrl;

    private Integer steamApiTimeoutMs;

    private String steamProxyHost;

    private Integer steamProxyPort;

    private Integer a2sTimeoutMs;

    private Integer a2sRetryCount;
}
