package cn.qiufengluoyue.vo;

import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

/**
 * 用户个人配置视图（密钥字段只返回是否已配置标记，绝不回显明文）
 *
 * @author YJR
 */
@Getter
@Setter
@Accessors(chain = true)
public class UserConfigVO {

    private String cosBucket;

    private String cosRegion;

    private boolean cosSecretIdSet;

    private boolean cosSecretKeySet;

    private boolean cosConfigured;

    private String cosBaseUrl;

    private String cosKeyPrefix;

    private Long cosUploadExpireSeconds;

    private boolean steamApiKeySet;

    private String steamApiBaseUrl;

    private Integer steamApiTimeoutMs;

    private String steamProxyHost;

    private Integer steamProxyPort;

    private Integer a2sTimeoutMs;

    private Integer a2sRetryCount;
}
