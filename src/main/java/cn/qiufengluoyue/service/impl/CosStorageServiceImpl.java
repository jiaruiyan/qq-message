package cn.qiufengluoyue.service.impl;

import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.config.CosProperties;
import cn.qiufengluoyue.service.CosStorageService;
import cn.qiufengluoyue.vo.MapImageUploadVO;
import com.qcloud.cos.COSClient;
import com.qcloud.cos.ClientConfig;
import com.qcloud.cos.auth.BasicCOSCredentials;
import com.qcloud.cos.http.HttpMethodName;
import com.qcloud.cos.model.GeneratePresignedUrlRequest;
import com.qcloud.cos.region.Region;
import jakarta.annotation.PreDestroy;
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

/**
 * <p>
 * 腾讯云 COS 服务实现：只签发前端直传用的预签名 PUT
 * </p>
 * <p>
 * COSClient 线程安全，构造时就建一次；配置不全时保持 null，调用签名接口直接报业务错误，
 * 不影响应用启动和其它模块。
 * </p>
 *
 * @author 索尔
 */
@Service
public class CosStorageServiceImpl implements CosStorageService {

    /**
     * 允许的图片扩展名（按对象 key 的落盘格式）；Content-Type 也必须落在 image/*
     */
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp", "gif");

    /**
     * Content-Type 到扩展名的兜底映射：文件名没有扩展名时用它
     */
    private static final Map<String, String> CONTENT_TYPE_EXTENSIONS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp",
            "image/gif", "gif");

    /**
     * 有效期上限，配置写大了也不至于签出一个长期可写的地址
     */
    private static final long MAX_EXPIRE_SECONDS = 3600L;

    private static final DateTimeFormatter DAY_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final CosProperties properties;

    /**
     * 未配置时为 null
     */
    private final COSClient cosClient;

    public CosStorageServiceImpl(CosProperties properties) {
        this.properties = properties;
        this.cosClient = properties.isConfigured() ? buildClient(properties) : null;
    }

    /**
     * COS 客户端内部持有连接池和空闲连接回收线程，应用停掉时要主动关
     */
    @PreDestroy
    public void shutdown() {
        if (cosClient != null) {
            cosClient.shutdown();
        }
    }

    @Override
    public MapImageUploadVO signUpload(String fileName, String contentType) {
        if (cosClient == null) {
            throw new BizException("对象存储未配置，请先配置 COS_BUCKET / COS_REGION / COS_SECRET_ID / COS_SECRET_KEY / COS_BASE_URL 环境变量");
        }
        String mime = contentType == null ? "" : contentType.trim().toLowerCase(Locale.ROOT);
        if (!mime.startsWith("image/")) {
            throw new BizException("只支持上传图片文件");
        }
        String extension = resolveExtension(fileName, mime);
        String key = buildKey(extension);

        GeneratePresignedUrlRequest request =
                new GeneratePresignedUrlRequest(properties.getBucket(), key, HttpMethodName.PUT);
        request.setExpiration(new Date(System.currentTimeMillis() + expireSeconds() * 1000L));

        String uploadUrl = cosClient.generatePresignedUrl(request).toString();
        return new MapImageUploadVO(uploadUrl, accessUrlOf(key), key);
    }

    private static COSClient buildClient(CosProperties properties) {
        ClientConfig config = new ClientConfig(new Region(properties.getRegion()));
        return new COSClient(new BasicCOSCredentials(properties.getSecretId(), properties.getSecretKey()), config);
    }

    /**
     * 先认文件名的扩展名，没有或不认识再看 Content-Type；两者都不行就拒绝
     */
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

    /**
     * 按日期分目录，避免单目录对象过多；后缀用随机 uuid，同名文件互不覆盖
     */
    private String buildKey(String extension) {
        String prefix = StringUtils.hasText(properties.getKeyPrefix())
                ? properties.getKeyPrefix().trim().replaceAll("^/+|/+$", "")
                : "";
        String day = LocalDate.now(ZoneId.systemDefault()).format(DAY_FORMATTER);
        String uuid = UUID.randomUUID().toString().replace("-", "");
        String name = uuid + "." + extension;
        return StringUtils.hasText(prefix) ? prefix + "/" + day + "/" + name : day + "/" + name;
    }

    @Override
    public String accessUrlOf(String key) {
        if (!StringUtils.hasText(key) || !StringUtils.hasText(properties.getBaseUrl())) {
            return "";
        }
        String baseUrl = properties.getBaseUrl().trim().replaceAll("/+$", "");
        String cleanKey = key.trim().replaceAll("^/+", "");
        return baseUrl + "/" + cleanKey;
    }

    private long expireSeconds() {
        long configured = properties.getUploadExpireSeconds();
        if (configured <= 0) {
            return 600L;
        }
        return Math.min(configured, MAX_EXPIRE_SECONDS);
    }
}
