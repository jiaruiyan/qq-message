package cn.qiufengluoyue.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.po.UserConfig;
import cn.qiufengluoyue.service.CosStorageService;
import cn.qiufengluoyue.service.UserConfigService;
import cn.qiufengluoyue.vo.MapImageUploadVO;
import com.qcloud.cos.COSClient;
import com.qcloud.cos.ClientConfig;
import com.qcloud.cos.auth.BasicCOSCredentials;
import com.qcloud.cos.http.HttpMethodName;
import com.qcloud.cos.model.GeneratePresignedUrlRequest;
import com.qcloud.cos.region.Region;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <p>
 * 腾讯云 COS 服务实现：只签发前端直传用的预签名 PUT
 * </p>
 * <p>
 * 读取当前用户的数据库配置（{@code user_config}）。
 * 按凭证指纹缓存 {@link COSClient}，修改配置后无需重启即可生效。
 * </p>
 *
 * @author 索尔
 */
@Service
@RequiredArgsConstructor
public class CosStorageServiceImpl implements CosStorageService {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp", "gif");

    private static final Map<String, String> CONTENT_TYPE_EXTENSIONS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp",
            "image/gif", "gif");

    private static final long MAX_EXPIRE_SECONDS = 3600L;
    private static final String DEFAULT_REGION = "ap-beijing";
    private static final String DEFAULT_KEY_PREFIX = "qq-message/map";
    private static final long DEFAULT_EXPIRE_SECONDS = 600L;

    private static final DateTimeFormatter DAY_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final UserConfigService userConfigService;

    /**
     * 按 userId 缓存 COSClient；用户更新密钥时自动销毁旧实例，避免连接池泄漏
     */
    private final Map<Integer, CachedCosClient> clientCache = new ConcurrentHashMap<>();

    @PreDestroy
    public void shutdown() {
        clientCache.values().forEach(cached -> cached.client().shutdown());
        clientCache.clear();
    }

    @Override
    public MapImageUploadVO signUpload(String fileName, String contentType) {
        Integer userId = StpUtil.isLogin() ? StpUtil.getLoginIdAsInt() : null;
        EffectiveCosConfig cfg = resolveForUpload(userId);
        if (!cfg.isConfigured()) {
            throw new BizException("对象存储未配置，请先在「配置设置」页面完善腾讯云 COS 配置");
        }
        String mime = contentType == null ? "" : contentType.trim().toLowerCase(Locale.ROOT);
        if (!mime.startsWith("image/")) {
            throw new BizException("只支持上传图片文件");
        }
        String extension = resolveExtension(fileName, mime);
        String key = buildKey(cfg.keyPrefix(), extension);

        COSClient client = getOrCreateClient(userId, cfg);
        GeneratePresignedUrlRequest request =
                new GeneratePresignedUrlRequest(cfg.bucket(), key, HttpMethodName.PUT);
        request.setExpiration(new Date(System.currentTimeMillis() + expireSeconds(cfg.uploadExpireSeconds()) * 1000L));

        String uploadUrl = client.generatePresignedUrl(request).toString();
        return new MapImageUploadVO(uploadUrl, formatAccessUrl(cfg.baseUrl(), key), key);
    }

    @Override
    public String accessUrlOf(String key) {
        Integer userId = StpUtil.isLogin() ? StpUtil.getLoginIdAsInt() : null;
        return accessUrlOf(userId, key);
    }

    @Override
    public String accessUrlOf(Integer userId, String key) {
        if (!StringUtils.hasText(key)) {
            return "";
        }
        String baseUrl = resolveBaseUrl(userId);
        return formatAccessUrl(baseUrl, key);
    }

    private COSClient getOrCreateClient(Integer userId, EffectiveCosConfig cfg) {
        Integer cacheKey = userId != null ? userId : 0;
        String fingerprint = cfg.region() + "|" + cfg.secretId() + "|" + cfg.secretKey();
        CachedCosClient existing = clientCache.get(cacheKey);
        if (existing != null && existing.fingerprint().equals(fingerprint)) {
            return existing.client();
        }
        CachedCosClient updated = clientCache.compute(cacheKey, (key, current) -> {
            if (current != null && current.fingerprint().equals(fingerprint)) {
                return current;
            }
            if (current != null) {
                current.client().shutdown();
            }
            ClientConfig config = new ClientConfig(new Region(cfg.region()));
            COSClient client = new COSClient(new BasicCOSCredentials(cfg.secretId(), cfg.secretKey()), config);
            return new CachedCosClient(fingerprint, client);
        });
        return updated.client();
    }

    private record CachedCosClient(String fingerprint, COSClient client) {
    }

    private EffectiveCosConfig resolveForUpload(Integer userId) {
        UserConfig uc = userConfigService.findDecryptedByUserId(userId);
        if (uc == null) {
            return new EffectiveCosConfig(null, DEFAULT_REGION, null, null, null, DEFAULT_KEY_PREFIX, DEFAULT_EXPIRE_SECONDS);
        }
        return new EffectiveCosConfig(
                trimToNull(uc.getCosBucket()),
                firstNonBlank(uc.getCosRegion(), DEFAULT_REGION),
                trimToNull(uc.getCosSecretId()),
                trimToNull(uc.getCosSecretKey()),
                trimToNull(uc.getCosBaseUrl()),
                firstNonBlank(uc.getCosKeyPrefix(), DEFAULT_KEY_PREFIX),
                uc.getCosUploadExpireSeconds() != null ? uc.getCosUploadExpireSeconds() : DEFAULT_EXPIRE_SECONDS
        );
    }

    private String resolveBaseUrl(Integer userId) {
        if (userId != null) {
            UserConfig uc = userConfigService.findByUserId(userId);
            if (uc != null && StringUtils.hasText(uc.getCosBaseUrl())) {
                return uc.getCosBaseUrl().trim();
            }
        }
        String anyBaseUrl = userConfigService.findAnyCosBaseUrl();
        return StringUtils.hasText(anyBaseUrl) ? anyBaseUrl.trim() : "";
    }

    private String resolveExtension(String fileName, String mime) {
        String name = fileName == null ? "" : fileName.trim();
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot < name.length() - 1) {
            String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
            if (ALLOWED_EXTENSIONS.contains(extension)) {
                return extension;
            }
        }
        String byMime = CONTENT_TYPE_EXTENSIONS.get(mime);
        if (byMime != null) {
            return byMime;
        }
        throw new BizException("只支持 jpg / jpeg / png / webp / gif 格式的图片");
    }

    private String buildKey(String keyPrefix, String extension) {
        String prefix = StringUtils.hasText(keyPrefix)
                ? keyPrefix.trim().replaceAll("^/+|/+$", "")
                : "";
        String day = LocalDate.now(ZoneId.systemDefault()).format(DAY_FORMATTER);
        String uuid = UUID.randomUUID().toString().replace("-", "");
        String name = uuid + "." + extension;
        return StringUtils.hasText(prefix) ? prefix + "/" + day + "/" + name : day + "/" + name;
    }

    private String formatAccessUrl(String baseUrl, String key) {
        if (!StringUtils.hasText(key) || !StringUtils.hasText(baseUrl)) {
            return "";
        }
        String cleanBase = baseUrl.trim().replaceAll("/+$", "");
        String cleanKey = key.trim().replaceAll("^/+", "");
        return cleanBase + "/" + cleanKey;
    }

    private long expireSeconds(long configured) {
        if (configured <= 0) {
            return 600L;
        }
        return Math.min(configured, MAX_EXPIRE_SECONDS);
    }

    private static String firstNonBlank(String primary, String fallback) {
        return StringUtils.hasText(primary) ? primary.trim() : trimToNull(fallback);
    }

    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private record EffectiveCosConfig(
            String bucket,
            String region,
            String secretId,
            String secretKey,
            String baseUrl,
            String keyPrefix,
            long uploadExpireSeconds
    ) {
        boolean isConfigured() {
            return StringUtils.hasText(bucket)
                    && StringUtils.hasText(region)
                    && StringUtils.hasText(secretId)
                    && StringUtils.hasText(secretKey)
                    && StringUtils.hasText(baseUrl);
        }
    }
}
