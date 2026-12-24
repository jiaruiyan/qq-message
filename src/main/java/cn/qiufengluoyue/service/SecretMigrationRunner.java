package cn.qiufengluoyue.service;

import cn.qiufengluoyue.mapper.BotConfigMapper;
import cn.qiufengluoyue.mapper.UserConfigMapper;
import cn.qiufengluoyue.po.BotConfig;
import cn.qiufengluoyue.po.UserConfig;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * v0.0.7 一次性历史密钥加密迁移任务：
 * 启动就绪后扫描 bot_config 与 user_config，将尚未加密的明文密钥加密落库，已加密记录自动跳过。
 *
 * @author YJR
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SecretMigrationRunner {

    private final BotConfigMapper botConfigMapper;
    private final UserConfigMapper userConfigMapper;
    private final SecretCryptoService secretCryptoService;

    @EventListener(ApplicationReadyEvent.class)
    public void migratePlainSecrets() {
        int botMigrated = migrateBotSecrets();
        int userConfigMigrated = migrateUserConfigSecrets();
        if (botMigrated > 0 || userConfigMigrated > 0) {
            log.info("历史明文密钥加密迁移完成：bot_config {} 条，user_config {} 条",
                    botMigrated, userConfigMigrated);
        }
    }

    private int migrateBotSecrets() {
        int count = 0;
        try {
            List<BotConfig> bots = botConfigMapper.selectList(Wrappers.lambdaQuery(BotConfig.class));
            for (BotConfig bot : bots) {
                String secret = bot.getAppSecret();
                if (StringUtils.hasText(secret) && !secretCryptoService.isEncrypted(secret)) {
                    botConfigMapper.update(null, Wrappers.lambdaUpdate(BotConfig.class)
                            .set(BotConfig::getAppSecret, secretCryptoService.encrypt(secret))
                            .eq(BotConfig::getId, bot.getId()));
                    count++;
                }
            }
        } catch (RuntimeException e) {
            log.warn("迁移 bot_config 历史明文密钥失败: {}", e.getMessage());
        }
        return count;
    }

    private int migrateUserConfigSecrets() {
        int count = 0;
        try {
            List<UserConfig> configs = userConfigMapper.selectList(Wrappers.lambdaQuery(UserConfig.class));
            for (UserConfig cfg : configs) {
                boolean needCosId = StringUtils.hasText(cfg.getCosSecretId())
                        && !secretCryptoService.isEncrypted(cfg.getCosSecretId());
                boolean needCosKey = StringUtils.hasText(cfg.getCosSecretKey())
                        && !secretCryptoService.isEncrypted(cfg.getCosSecretKey());
                boolean needSteamKey = StringUtils.hasText(cfg.getSteamApiKey())
                        && !secretCryptoService.isEncrypted(cfg.getSteamApiKey());
                if (!needCosId && !needCosKey && !needSteamKey) {
                    continue;
                }
                userConfigMapper.update(null, Wrappers.lambdaUpdate(UserConfig.class)
                        .set(needCosId, UserConfig::getCosSecretId, secretCryptoService.encrypt(cfg.getCosSecretId()))
                        .set(needCosKey, UserConfig::getCosSecretKey, secretCryptoService.encrypt(cfg.getCosSecretKey()))
                        .set(needSteamKey, UserConfig::getSteamApiKey, secretCryptoService.encrypt(cfg.getSteamApiKey()))
                        .eq(UserConfig::getId, cfg.getId()));
                count++;
            }
        } catch (RuntimeException e) {
            log.warn("迁移 user_config 历史明文密钥失败: {}", e.getMessage());
        }
        return count;
    }
}
