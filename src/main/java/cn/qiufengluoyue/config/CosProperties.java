package cn.qiufengluoyue.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 腾讯云 COS 配置（app.cos.*）
 * <p>
 * 地图图片走前端直传：后端只负责签发预签名 PUT，文件不经过应用服务器。
 * 密钥用环境变量注入，不落仓库；没配齐时上传接口会直接提示，不影响其他功能。
 * </p>
 *
 * @author YJR
 */
@Component
@Getter
@Setter
@ConfigurationProperties(prefix = "app.cos")
public class CosProperties {

    /**
     * 存储桶名，形如 map-1300000000
     */
    private String bucket;

    /**
     * 存储桶地域，形如 ap-guangzhou
     */
    private String region;

    private String secretId;

    private String secretKey;

    /**
     * 图片访问域名（自定义 CDN 或桶默认域名），拼在对象 key 前面；末尾不要带 /
     */
    private String baseUrl;

    /**
     * 对象 key 前缀，最终路径为 {prefix}/{yyyyMMdd}/{uuid}.{ext}
     */
    private String keyPrefix = "qq-message/map";

    /**
     * 预签名有效期（秒）
     */
    private long uploadExpireSeconds = 600L;

    /**
     * 五项都齐了才认为可用；缺一项就当作未配置，避免拿空密钥去签名
     */
    public boolean isConfigured() {
        return StringUtils.hasText(bucket)
                && StringUtils.hasText(region)
                && StringUtils.hasText(secretId)
                && StringUtils.hasText(secretKey)
                && StringUtils.hasText(baseUrl);
    }
}
