package cn.qiufengluoyue.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.dto.UserConfigRequest;
import cn.qiufengluoyue.mapper.UserConfigMapper;
import cn.qiufengluoyue.po.UserConfig;
import cn.qiufengluoyue.service.SecretCryptoService;
import cn.qiufengluoyue.service.UserConfigService;
import cn.qiufengluoyue.vo.UserConfigVO;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * 用户个人配置服务实现
 *
 * @author YJR
 */
@Service
@RequiredArgsConstructor
public class UserConfigServiceImpl extends ServiceImpl<UserConfigMapper, UserConfig> implements UserConfigService {

    private static final long MAX_EXPIRE_SECONDS = 3600L;
    private static final String DEFAULT_COS_REGION = "ap-beijing";
    private static final String DEFAULT_COS_KEY_PREFIX = "qq-message/map";
    private static final long DEFAULT_COS_UPLOAD_EXPIRE_SECONDS = 600L;
    private static final String DEFAULT_STEAM_BASE_URL = "https://api.steampowered.com";
    private static final int DEFAULT_STEAM_TIMEOUT_MS = 30000;
    private static final int DEFAULT_A2S_TIMEOUT_MS = 3000;
    private static final int DEFAULT_A2S_RETRY_COUNT = 2;

    private final SecretCryptoService secretCryptoService;

    @Override
    public UserConfigVO getCurrentUserConfig() {
        Integer userId = StpUtil.getLoginIdAsInt();
        UserConfig config = findByUserId(userId);
        return toVO(config);
    }

    @Override
    public UserConfigVO saveCurrentUserConfig(UserConfigRequest request) {
        if (request == null) {
            throw new BizException("请求参数不能为空");
        }
        Integer userId = StpUtil.getLoginIdAsInt();
        UserConfig existing = findByUserId(userId);
        LocalDateTime now = LocalDateTime.now();

        String cosBucket = trimToNull(request.getCosBucket());
        String cosRegion = trimToNull(request.getCosRegion());
        String cosBaseUrl = trimBaseUrl(request.getCosBaseUrl());
        String cosKeyPrefix = trimToNull(request.getCosKeyPrefix());
        Long cosUploadExpireSeconds = normalizeExpireSeconds(request.getCosUploadExpireSeconds());

        String steamApiBaseUrl = trimBaseUrl(request.getSteamApiBaseUrl());
        if (!StringUtils.hasText(steamApiBaseUrl)) {
            steamApiBaseUrl = DEFAULT_STEAM_BASE_URL;
        }
        Integer steamApiTimeoutMs = normalizeTimeoutMs(request.getSteamApiTimeoutMs());
        String steamProxyHost = trimToNull(request.getSteamProxyHost());
        Integer steamProxyPort = normalizePort(request.getSteamProxyPort());
        Integer a2sTimeoutMs = normalizeA2sTimeoutMs(request.getA2sTimeoutMs());
        Integer a2sRetryCount = normalizeA2sRetryCount(request.getA2sRetryCount());

        String cosSecretId = resolveSecret(
                request.getCosSecretId(),
                Boolean.TRUE.equals(request.getClearCosSecretId()),
                existing == null ? null : existing.getCosSecretId());
        String cosSecretKey = resolveSecret(
                request.getCosSecretKey(),
                Boolean.TRUE.equals(request.getClearCosSecretKey()),
                existing == null ? null : existing.getCosSecretKey());
        String steamApiKey = resolveSecret(
                request.getSteamApiKey(),
                Boolean.TRUE.equals(request.getClearSteamApiKey()),
                existing == null ? null : existing.getSteamApiKey());

        if (existing == null) {
            UserConfig created = new UserConfig()
                    .setUserId(userId)
                    .setCosBucket(cosBucket)
                    .setCosRegion(cosRegion)
                    .setCosSecretId(cosSecretId)
                    .setCosSecretKey(cosSecretKey)
                    .setCosBaseUrl(cosBaseUrl)
                    .setCosKeyPrefix(cosKeyPrefix)
                    .setCosUploadExpireSeconds(cosUploadExpireSeconds)
                    .setSteamApiKey(steamApiKey)
                    .setSteamApiBaseUrl(steamApiBaseUrl)
                    .setSteamApiTimeoutMs(steamApiTimeoutMs)
                    .setSteamProxyHost(steamProxyHost)
                    .setSteamProxyPort(steamProxyPort)
                    .setA2sTimeoutMs(a2sTimeoutMs)
                    .setA2sRetryCount(a2sRetryCount)
                    .setCreateTime(now)
                    .setUpdateTime(now);
            save(created);
            return toVO(created);
        }

        lambdaUpdate()
                .set(UserConfig::getCosBucket, cosBucket)
                .set(UserConfig::getCosRegion, cosRegion)
                .set(UserConfig::getCosSecretId, cosSecretId)
                .set(UserConfig::getCosSecretKey, cosSecretKey)
                .set(UserConfig::getCosBaseUrl, cosBaseUrl)
                .set(UserConfig::getCosKeyPrefix, cosKeyPrefix)
                .set(UserConfig::getCosUploadExpireSeconds, cosUploadExpireSeconds)
                .set(UserConfig::getSteamApiKey, steamApiKey)
                .set(UserConfig::getSteamApiBaseUrl, steamApiBaseUrl)
                .set(UserConfig::getSteamApiTimeoutMs, steamApiTimeoutMs)
                .set(UserConfig::getSteamProxyHost, steamProxyHost)
                .set(UserConfig::getSteamProxyPort, steamProxyPort)
                .set(UserConfig::getA2sTimeoutMs, a2sTimeoutMs)
                .set(UserConfig::getA2sRetryCount, a2sRetryCount)
                .set(UserConfig::getUpdateTime, now)
                .eq(UserConfig::getId, existing.getId())
                .update();

        return toVO(findByUserId(userId));
    }

    @Override
    public UserConfig findByUserId(Integer userId) {
        if (userId == null) {
            return null;
        }
        return lambdaQuery().eq(UserConfig::getUserId, userId).one();
    }

    @Override
    public UserConfig findDecryptedByUserId(Integer userId) {
        UserConfig config = findByUserId(userId);
        if (config == null) {
            return null;
        }
        return new UserConfig()
                .setId(config.getId())
                .setUserId(config.getUserId())
                .setCosBucket(config.getCosBucket())
                .setCosRegion(config.getCosRegion())
                .setCosSecretId(secretCryptoService.decrypt(config.getCosSecretId()))
                .setCosSecretKey(secretCryptoService.decrypt(config.getCosSecretKey()))
                .setCosBaseUrl(config.getCosBaseUrl())
                .setCosKeyPrefix(config.getCosKeyPrefix())
                .setCosUploadExpireSeconds(config.getCosUploadExpireSeconds())
                .setSteamApiKey(secretCryptoService.decrypt(config.getSteamApiKey()))
                .setSteamApiBaseUrl(config.getSteamApiBaseUrl())
                .setSteamApiTimeoutMs(config.getSteamApiTimeoutMs())
                .setSteamProxyHost(config.getSteamProxyHost())
                .setSteamProxyPort(config.getSteamProxyPort())
                .setA2sTimeoutMs(config.getA2sTimeoutMs())
                .setA2sRetryCount(config.getA2sRetryCount())
                .setCreateTime(config.getCreateTime())
                .setUpdateTime(config.getUpdateTime());
    }

    @Override
    public String findAnyCosBaseUrl() {
        UserConfig row = lambdaQuery()
                .isNotNull(UserConfig::getCosBaseUrl)
                .ne(UserConfig::getCosBaseUrl, "")
                .orderByAsc(UserConfig::getId)
                .last("LIMIT 1")
                .one();
        return row == null ? null : trimBaseUrl(row.getCosBaseUrl());
    }

    private UserConfigVO toVO(UserConfig config) {
        if (config == null) {
            return new UserConfigVO()
                    .setCosRegion(DEFAULT_COS_REGION)
                    .setCosConfigured(false)
                    .setCosKeyPrefix(DEFAULT_COS_KEY_PREFIX)
                    .setCosUploadExpireSeconds(DEFAULT_COS_UPLOAD_EXPIRE_SECONDS)
                    .setSteamApiBaseUrl(DEFAULT_STEAM_BASE_URL)
                    .setSteamApiTimeoutMs(DEFAULT_STEAM_TIMEOUT_MS)
                    .setA2sTimeoutMs(DEFAULT_A2S_TIMEOUT_MS)
                    .setA2sRetryCount(DEFAULT_A2S_RETRY_COUNT);
        }
        String region = StringUtils.hasText(config.getCosRegion()) ? config.getCosRegion().trim() : DEFAULT_COS_REGION;
        boolean cosConfigured = StringUtils.hasText(config.getCosBucket())
                && StringUtils.hasText(region)
                && StringUtils.hasText(config.getCosSecretId())
                && StringUtils.hasText(config.getCosSecretKey())
                && StringUtils.hasText(config.getCosBaseUrl());
        return new UserConfigVO()
                .setCosBucket(config.getCosBucket())
                .setCosRegion(region)
                .setCosSecretIdSet(StringUtils.hasText(config.getCosSecretId()))
                .setCosSecretKeySet(StringUtils.hasText(config.getCosSecretKey()))
                .setCosConfigured(cosConfigured)
                .setCosBaseUrl(config.getCosBaseUrl())
                .setCosKeyPrefix(StringUtils.hasText(config.getCosKeyPrefix()) ? config.getCosKeyPrefix() : DEFAULT_COS_KEY_PREFIX)
                .setCosUploadExpireSeconds(config.getCosUploadExpireSeconds() != null ? config.getCosUploadExpireSeconds() : DEFAULT_COS_UPLOAD_EXPIRE_SECONDS)
                .setSteamApiKeySet(StringUtils.hasText(config.getSteamApiKey()))
                .setSteamApiBaseUrl(StringUtils.hasText(config.getSteamApiBaseUrl()) ? config.getSteamApiBaseUrl() : DEFAULT_STEAM_BASE_URL)
                .setSteamApiTimeoutMs(config.getSteamApiTimeoutMs() != null ? config.getSteamApiTimeoutMs() : DEFAULT_STEAM_TIMEOUT_MS)
                .setSteamProxyHost(config.getSteamProxyHost())
                .setSteamProxyPort(config.getSteamProxyPort())
                .setA2sTimeoutMs(config.getA2sTimeoutMs() != null ? config.getA2sTimeoutMs() : DEFAULT_A2S_TIMEOUT_MS)
                .setA2sRetryCount(config.getA2sRetryCount() != null ? config.getA2sRetryCount() : DEFAULT_A2S_RETRY_COUNT);
    }

    private String resolveSecret(String incoming, boolean clear, String existing) {
        if (clear) {
            return null;
        }
        if (StringUtils.hasText(incoming)) {
            return secretCryptoService.encrypt(incoming.trim());
        }
        return existing;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String trimBaseUrl(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim().replaceAll("/+$", "");
    }

    private Long normalizeExpireSeconds(Long expireSeconds) {
        if (expireSeconds == null) {
            return null;
        }
        if (expireSeconds <= 0) {
            throw new BizException("预签名有效期必须大于 0 秒");
        }
        return Math.min(expireSeconds, MAX_EXPIRE_SECONDS);
    }

    private Integer normalizeTimeoutMs(Integer timeoutMs) {
        if (timeoutMs == null) {
            return null;
        }
        if (timeoutMs < 1000 || timeoutMs > 120000) {
            throw new BizException("Steam 请求超时需在 1000 ~ 120000 毫秒之间");
        }
        return timeoutMs;
    }

    private Integer normalizePort(Integer port) {
        if (port == null) {
            return null;
        }
        if (port < 1 || port > 65535) {
            throw new BizException("代理端口需在 1 ~ 65535 之间");
        }
        return port;
    }

    private Integer normalizeA2sTimeoutMs(Integer timeoutMs) {
        if (timeoutMs == null) {
            return null;
        }
        if (timeoutMs < 500 || timeoutMs > 30000) {
            throw new BizException("A2S_INFO 查询超时需在 500 ~ 30000 毫秒之间");
        }
        return timeoutMs;
    }

    private Integer normalizeA2sRetryCount(Integer retryCount) {
        if (retryCount == null) {
            return null;
        }
        if (retryCount < 0 || retryCount > 10) {
            throw new BizException("A2S_INFO 重试次数需在 0 ~ 10 次之间");
        }
        return retryCount;
    }
}
