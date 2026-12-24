package cn.qiufengluoyue.bot;

import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.mapper.BotConfigMapper;
import cn.qiufengluoyue.po.BotConfig;
import cn.qiufengluoyue.service.SecretCryptoService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 机器人运行对象注册表
 * <p>
 * 一个机器人 id 对应一个 {@link QqBotRuntime}（内部是一整套 simbot Application + QGBot），
 * 生命周期跟着配置走：
 * </p>
 * <ul>
 *     <li>服务启动：扫一遍 bot_config，逐个拉起来；</li>
 *     <li>新增/修改配置：凭证没变就只改名字，凭证变了就停掉旧 Application 重建；</li>
 *     <li>删除配置：取消 Application，运行对象从表里摘掉。</li>
 * </ul>
 * <p>
 * 注册表是进程内的，重启即失效、多实例部署各存各的。本项目目前单进程，够用。
 * </p>
 *
 * @author YJR
 */
@Slf4j
@Component
public class QqBotRuntimeManager {

    private final BotConfigMapper botConfigMapper;

    private final QqBotEventBinder eventBinder;

    private final SecretCryptoService secretCryptoService;

    private final Map<Integer, QqBotRuntime> runtimes = new ConcurrentHashMap<>();

    private final Object lifecycleLock = new Object();

    /**
     * 事件接收通道开关；false 时只建 REST 客户端，不连 WebSocket（群事件也就不会自动写 bot_group）
     */
    @Value("${qq.bot.ws.enabled:true}")
    private boolean wsEnabled;

    /**
     * 订阅的事件位标记，默认 1&lt;&lt;25 = GROUP_AND_C2C_EVENT
     */
    @Value("${qq.bot.ws.intents:33554432}")
    private long intents;

    /**
     * 单次 API 调用超时（毫秒）
     */
    @Value("${qq.bot.timeout-ms:10000}")
    private long timeoutMs;

    /**
     * eventBinder 用 @Lazy：它依赖 BotGroupService，而后者又依赖 QqBotApiService，
     * 这个服务反过来要拿本注册表，直接构造注入会成环；延迟到真正绑监听时再取即可
     */
    public QqBotRuntimeManager(BotConfigMapper botConfigMapper,
                               @Lazy QqBotEventBinder eventBinder,
                               SecretCryptoService secretCryptoService) {
        this.botConfigMapper = botConfigMapper;
        this.eventBinder = eventBinder;
        this.secretCryptoService = secretCryptoService;
    }

    /**
     * 启动时自动把配置好的机器人拉起来
     * <p>
     * 放在 ApplicationReadyEvent 而不是 @PostConstruct：那时数据源都已经就绪，
     * 而且端口已经开放，连 QQ 慢也不会拖住服务启动。
     * </p>
     */
    @EventListener(ApplicationReadyEvent.class)
    public void startOnBoot() {
        Thread.startVirtualThread(this::startAll);
    }

    private void startAll() {
        List<BotConfig> bots;
        try {
            // @TableLogic 会自动过滤 del=1
            bots = botConfigMapper.selectList(Wrappers.lambdaQuery(BotConfig.class));
        } catch (RuntimeException e) {
            log.warn("启动时读取机器人配置失败，运行对象注册表先留空，调用时再按需创建：{}", e.getMessage());
            return;
        }
        if (bots.isEmpty()) {
            log.info("机器人运行对象注册表：库里没有配置好的机器人，暂未拉起任何运行对象");
            return;
        }
        int failed = 0;
        for (BotConfig bot : bots) {
            QqBotRuntime runtime = register(bot, true);
            if (runtime.getState() == QqBotRunState.FAILED) {
                failed++;
            }
        }
        log.info("机器人运行对象注册表：已拉起 {} 个，其中 {} 个启动失败", bots.size(), failed);
    }

    /**
     * 注册（或复用）一台机器人的运行对象
     *
     * @param bot     最新的一条配置
     * @param restart true-不管凭证有没有变都重建（页面"刷新凭证"、启动扫描用）；false-凭证没变就复用
     */
    public QqBotRuntime register(BotConfig bot, boolean restart) {
        String appSecret = secretCryptoService.decrypt(bot.getAppSecret());
        synchronized (lifecycleLock) {
            QqBotRuntime current = runtimes.get(bot.getId());
            if (current != null && current.sameCredential(bot.getAppId(), appSecret)) {
                current.updateName(bot.getName());
                if (!restart) {
                    log.debug("机器人 [{}] {} 运行对象复用，状态 {}", bot.getId(), bot.getName(), current.getState().getText());
                    return current;
                }
                // 凭证没变但页面上要求重新连一次：旧 Application 一起停掉再建
                runtimes.remove(bot.getId());
                current.stop();
            } else if (current != null) {
                // 凭证换了：旧 Application 连同它手里的 token/session 一起作废
                runtimes.remove(bot.getId());
                current.stop();
            }

            QqBotRuntime runtime = new QqBotRuntime(bot.getId(), bot.getName(), bot.getAppId(), appSecret);
            runtimes.put(bot.getId(), runtime);
            try {
                runtime.start(eventBinder, wsEnabled, (int) intents, timeoutMs);
            } catch (RuntimeException e) {
                // 启动失败也留在表里：页面要能看到"未就绪 + 原因"，而不是"未启动"
                runtime.fail(e);
            }
            log.info("机器人 [{}] {} 运行对象已{}，状态 {}，原因 {}", bot.getId(), bot.getName(),
                    current == null ? "创建" : "重建", runtime.getState().getText(),
                    runtime.getLastError() == null ? "无" : runtime.getLastError());
            return runtime;
        }
    }

    /**
     * 配置新增或保存完之后的同步：凭证没变只改名字，变了就重建
     */
    public QqBotRuntime syncOnSaved(BotConfig bot) {
        String appSecret = secretCryptoService.decrypt(bot.getAppSecret());
        synchronized (lifecycleLock) {
            QqBotRuntime current = runtimes.get(bot.getId());
            if (current != null && current.sameCredential(bot.getAppId(), appSecret)) {
                current.updateName(bot.getName());
                return current;
            }
        }
        return register(bot, true);
    }

    /**
     * 删除配置时停掉运行对象
     */
    public void unregister(Integer botId) {
        if (botId == null) {
            return;
        }
        synchronized (lifecycleLock) {
            QqBotRuntime removed = runtimes.remove(botId);
            if (removed != null) {
                removed.stop();
                log.info("机器人运行对象 [{}] {} 已清除", botId, removed.getBotName());
            }
        }
    }

    /**
     * 取运行对象；注册表里没有就回源数据库补一个（配置可能是在另一个进程里新建的）
     */
    public QqBotRuntime require(Integer botId) {
        if (botId == null) {
            throw new BizException("缺少机器人 id");
        }
        QqBotRuntime runtime = runtimes.get(botId);
        if (runtime != null) {
            return runtime;
        }
        BotConfig bot = botConfigMapper.selectById(botId);
        if (bot == null) {
            throw new BizException("机器人配置不存在或已被删除");
        }
        return register(bot, false);
    }

    /**
     * 校验机器人是否就绪；若处于未启动/失败/已停止状态则尝试重新拉起并等待落定
     */
    public boolean ensureStarted(Integer botId) {
        if (botId == null) {
            return false;
        }
        QqBotRuntime runtime = runtimes.get(botId);
        if (runtime != null) {
            if (runtime.getState() == QqBotRunState.RUNNING) {
                return true;
            }
            if (runtime.getState() == QqBotRunState.STARTING) {
                runtime.awaitSettled(Math.min(timeoutMs, 10_000L));
                if (runtime.getState() == QqBotRunState.RUNNING) {
                    return true;
                }
            }
        }

        BotConfig bot = botConfigMapper.selectById(botId);
        if (bot == null) {
            log.warn("机器人配置不存在或已删除，无法启动: botId={}", botId);
            return false;
        }
        log.info("机器人 [{}] {} 未就绪，尝试重新启动...", bot.getId(), bot.getName());
        QqBotRuntime restarted = register(bot, true);
        restarted.awaitSettled(Math.min(timeoutMs, 10_000L));
        return restarted.getState() == QqBotRunState.RUNNING;
    }

    /**
     * 只看注册表，不建对象、不查库，给状态列表用
     */
    public QqBotRuntime peek(Integer botId) {
        return botId == null ? null : runtimes.get(botId);
    }

    /**
     * 当前注册表里的运行对象快照
     */
    public Collection<QqBotRuntime> snapshot() {
        return new ArrayList<>(runtimes.values());
    }

    public boolean isWsEnabled() {
        return wsEnabled;
    }

    public long getIntents() {
        return intents;
    }

    /**
     * intents 翻成官方事件类型名，便于对着文档核对
     */
    public List<String> intentNames() {
        List<String> names = new ArrayList<>();
        if ((intents & (1L << 0)) != 0L) {
            names.add("GUILDS");
        }
        if ((intents & (1L << 1)) != 0L) {
            names.add("GUILD_MEMBERS");
        }
        if ((intents & (1L << 24)) != 0L) {
            names.add("GROUP_MEMBER_EVENT");
        }
        if ((intents & (1L << 25)) != 0L) {
            names.add("GROUP_AND_C2C_EVENT");
        }
        if ((intents & (1L << 26)) != 0L) {
            names.add("INTERACTION");
        }
        if ((intents & (1L << 30)) != 0L) {
            names.add("PUBLIC_GUILD_MESSAGES");
        }
        return names;
    }

    /**
     * 服务停机：把每个 Application 都取消，别让协程和连接拖住退出
     */
    @PreDestroy
    void shutdown() {
        log.info("服务退出，关闭 {} 个机器人运行对象", runtimes.size());
        runtimes.values().forEach(QqBotRuntime::stop);
        runtimes.clear();
    }
}
