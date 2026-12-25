package cn.qiufengluoyue.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户个人配置（腾讯云 COS 与 Steam Web API）
 *
 * @author YJR
 */
@Getter
@Setter
@ToString
@TableName("user_config")
@Accessors(chain = true)
public class UserConfig implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    @TableField("user_id")
    private Integer userId;

    @TableField("cos_bucket")
    private String cosBucket;

    @TableField("cos_region")
    private String cosRegion;

    @ToString.Exclude
    @TableField("cos_secret_id")
    private String cosSecretId;

    @ToString.Exclude
    @TableField("cos_secret_key")
    private String cosSecretKey;

    @TableField("cos_base_url")
    private String cosBaseUrl;

    @TableField("cos_key_prefix")
    private String cosKeyPrefix;

    @TableField("cos_upload_expire_seconds")
    private Long cosUploadExpireSeconds;

    @ToString.Exclude
    @TableField("steam_api_key")
    private String steamApiKey;

    @TableField("steam_api_base_url")
    private String steamApiBaseUrl;

    @TableField("steam_api_timeout_ms")
    private Integer steamApiTimeoutMs;

    @TableField("steam_proxy_host")
    private String steamProxyHost;

    @TableField("steam_proxy_port")
    private Integer steamProxyPort;

    @TableField("a2s_timeout_ms")
    private Integer a2sTimeoutMs;

    @TableField("a2s_retry_count")
    private Integer a2sRetryCount;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;
}
