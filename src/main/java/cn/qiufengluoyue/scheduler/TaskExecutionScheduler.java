package cn.qiufengluoyue.scheduler;

import cn.qiufengluoyue.bot.QqBotRuntime;
import cn.qiufengluoyue.bot.QqBotRuntimeManager;
import cn.qiufengluoyue.bot.SteamServerQueryClient;
import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.dto.NotificationTarget;
import cn.qiufengluoyue.mapper.BotConfigMapper;
import cn.qiufengluoyue.mapper.MapInfoMapper;
import cn.qiufengluoyue.mapper.ServerGroupMapper;
import cn.qiufengluoyue.mapper.TaskMapper;
import cn.qiufengluoyue.po.BotConfig;
import cn.qiufengluoyue.po.MapInfo;
import cn.qiufengluoyue.po.ServerGroup;
import cn.qiufengluoyue.po.Task;
import cn.qiufengluoyue.service.CosStorageService;
import cn.qiufengluoyue.service.PushFailLogService;
import cn.qiufengluoyue.service.QqBotApiService;
import cn.qiufengluoyue.service.TaskPushStateService;
import cn.qiufengluoyue.util.JsonUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Semaphore;

/**
 * 定时推送任务动态调度器
 * <p>
 * 启动时加载所有 {@code enable = 1} 的任务按其 cron 表达式注册调度；
 * 网页端新增、编辑、启停、删除任务时通过 {@link #refreshTask(Integer)} / {@link #cancelTask(Integer)} 即时生效。
 * 每次触发时查询各服务器当前地图，并通过 {@link TaskPushStateService} 去重后再发送 QQ 群消息。
 * </p>
 *
 * @author 索尔
 */
@Slf4j
@Component
public class TaskExecutionScheduler {

    private static final int MAX_PARALLEL_STEAM_QUERIES = 8;

    private final TaskMapper taskMapper;
    private final BotConfigMapper botConfigMapper;
    private final ServerGroupMapper serverGroupMapper;
    private final MapInfoMapper mapInfoMapper;
    private final CosStorageService cosStorageService;
    private final SteamServerQueryClient serverQueryClient;
    private final TaskPushStateService taskPushStateService;
    private final QqBotApiService qqBotApiService;
    private final QqBotRuntimeManager qqBotRuntimeManager;
    private final PushFailLogService pushFailLogService;
    private final ThreadPoolTaskScheduler taskScheduler;
    private final ExecutorService steamQueryExecutor = Executors.newVirtualThreadPerTaskExecutor();

    private final Map<Integer, ScheduledFuture<?>> scheduledTasks = new ConcurrentHashMap<>();

    public TaskExecutionScheduler(TaskMapper taskMapper,
                                  BotConfigMapper botConfigMapper,
                                  ServerGroupMapper serverGroupMapper,
                                  MapInfoMapper mapInfoMapper,
                                  CosStorageService cosStorageService,
                                  SteamServerQueryClient serverQueryClient,
                                  TaskPushStateService taskPushStateService,
                                  QqBotApiService qqBotApiService,
                                  QqBotRuntimeManager qqBotRuntimeManager,
                                  PushFailLogService pushFailLogService) {
        this.taskMapper = taskMapper;
        this.botConfigMapper = botConfigMapper;
        this.serverGroupMapper = serverGroupMapper;
        this.mapInfoMapper = mapInfoMapper;
        this.cosStorageService = cosStorageService;
        this.serverQueryClient = serverQueryClient;
        this.taskPushStateService = taskPushStateService;
        this.qqBotApiService = qqBotApiService;
        this.qqBotRuntimeManager = qqBotRuntimeManager;
        this.pushFailLogService = pushFailLogService;

        this.taskScheduler = new ThreadPoolTaskScheduler();
        this.taskScheduler.setPoolSize(4);
        this.taskScheduler.setThreadNamePrefix("task-push-");
        this.taskScheduler.initialize();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void loadAllOnBoot() {
        List<Task> tasks;
        try {
            tasks = taskMapper.selectList(
                    Wrappers.lambdaQuery(Task.class).eq(Task::getEnable, true));
        } catch (RuntimeException e) {
            log.warn("启动时加载定时推送任务失败：{}", e.getMessage());
            return;
        }
        for (Task task : tasks) {
            scheduleTask(task);
        }
        log.info("定时推送调度器启动完成，已注册 {} 个启用中的任务", scheduledTasks.size());
    }

    /**
     * 新增或修改任务后刷新其调度状态（禁用或不存在则取消调度）
     */
    public void refreshTask(Integer taskId) {
        if (taskId == null) {
            return;
        }
        cancelTask(taskId);
        Task task = taskMapper.selectById(taskId);
        if (task != null && Boolean.TRUE.equals(task.getEnable())) {
            scheduleTask(task);
        }
    }

    /**
     * 取消指定任务的调度
     */
    public void cancelTask(Integer taskId) {
        if (taskId == null) {
            return;
        }
        ScheduledFuture<?> existing = scheduledTasks.remove(taskId);
        if (existing != null) {
            existing.cancel(false);
        }
    }

    @PreDestroy
    public void shutdown() {
        scheduledTasks.values().forEach(future -> future.cancel(false));
        scheduledTasks.clear();
        taskScheduler.shutdown();
        steamQueryExecutor.shutdownNow();
    }

    private void scheduleTask(Task task) {
        if (task == null || task.getId() == null || !StringUtils.hasText(task.getCorn())) {
            return;
        }
        String cronExpr = task.getCorn().trim().replace('?', '*');
        try {
            CronTrigger trigger = new CronTrigger(cronExpr);
            Integer taskId = task.getId();
            ScheduledFuture<?> future = taskScheduler.schedule(() -> executeTask(taskId), trigger);
            if (future != null) {
                ScheduledFuture<?> previous = scheduledTasks.put(taskId, future);
                if (previous != null) {
                    previous.cancel(false);
                }
            }
        } catch (IllegalArgumentException e) {
            log.warn("任务 cron 表达式无效，跳过调度: taskId={}, corn={}", task.getId(), task.getCorn());
        }
    }

    private void executeTask(Integer taskId) {
        Task task = taskMapper.selectById(taskId);
        if (task == null || !Boolean.TRUE.equals(task.getEnable())) {
            cancelTask(taskId);
            return;
        }

        Set<String> serverIps = new LinkedHashSet<>(JsonUtil.readStringList(task.getServerIpList()));
        List<Integer> groupIds = JsonUtil.readIntList(task.getServerGroupIdList());
        if (!groupIds.isEmpty()) {
            for (ServerGroup group : serverGroupMapper.selectByIds(groupIds)) {
                if (group != null) {
                    serverIps.addAll(JsonUtil.readStringList(group.getServerIpList()));
                }
            }
        }
        List<String> targetMaps = JsonUtil.readStringList(task.getMapNameList());
        List<NotificationTarget> targets = JsonUtil.readTargets(task.getNotificationList());
        if (serverIps.isEmpty() || targetMaps.isEmpty() || targets.isEmpty() || task.getBotId() == null) {
            return;
        }

        BotConfig bot = botConfigMapper.selectById(task.getBotId());
        String botName = resolveBotName(task.getBotId(), bot);
        Boolean botReady = null;
        String botNotReadyReason = null;

        QueryBatchResult queryBatch = queryServersConcurrently(
                task.getCreateUserId(), task.getGameType(), serverIps);
        List<SteamServerQueryClient.ServerInfo> servers = queryBatch.servers();
        int pushedCount = 0;
        int failCount = 0;
        for (SteamServerQueryClient.ServerInfo info : servers) {
            if (!StringUtils.hasText(info.mapName())) {
                continue;
            }
            MapInfo mapInfo = null;
            String imageUrl = null;
            String plainBody = null;
            String markdownBody = null;

            for (NotificationTarget target : targets) {
                String groupOpenid = target.getNotificationGroup();
                if (!StringUtils.hasText(groupOpenid)) {
                    continue;
                }
                boolean shouldPush = taskPushStateService.shouldPush(
                        task.getId(), info.addr(), groupOpenid, info.mapName(), targetMaps);
                if (!shouldPush) {
                    continue;
                }
                if (botReady == null) {
                    botReady = qqBotRuntimeManager.ensureStarted(task.getBotId());
                    if (!botReady) {
                        botNotReadyReason = buildBotNotReadyReason(task.getBotId(), bot);
                        log.warn("关联机器人未就绪且重启失败，记录推送失败日志: taskId={}, botId={}, reason={}",
                                taskId, task.getBotId(), botNotReadyReason);
                    }
                }
                if (!botReady) {
                    pushFailLogService.recordTaskFail(task, botName, target,
                            info.addr(), info.serverName(), info.mapName(), botNotReadyReason);
                    failCount++;
                    continue;
                }
                if (plainBody == null) {
                    mapInfo = findMapInfo(task.getGameType(), info.mapName());
                    Integer cosOwnerId = (mapInfo != null && mapInfo.getUploadUserId() != null)
                            ? mapInfo.getUploadUserId()
                            : task.getCreateUserId();
                    imageUrl = mapInfo == null ? "" : cosStorageService.accessUrlOf(cosOwnerId, mapInfo.getImageKey());
                    plainBody = buildPushBody(info, mapInfo);
                    markdownBody = buildMarkdownBody(info, mapInfo, imageUrl);
                }
                PushAttemptOutcome outcome = pushToTarget(task, botName, target, info, markdownBody, plainBody, imageUrl);
                if (outcome == PushAttemptOutcome.PUSHED) {
                    // 该群发送成功（含去掉 @全体成员 降级推送成功），记录已推送状态
                    taskPushStateService.recordPushed(task.getId(), info.addr(), groupOpenid, info.mapName());
                    pushedCount++;
                } else if (outcome == PushAttemptOutcome.SKIP_CURRENT_MAP) {
                    // 没有群内主动发消息权限：已记入推送失败日志表，标记当前地图不再重复发起二次推送
                    taskPushStateService.recordSkipOnCurrentMap(task.getId(), info.addr(), groupOpenid, info.mapName());
                    failCount++;
                } else {
                    failCount++;
                }
            }
        }
        recordLastRun(taskId, servers.size(), pushedCount, failCount, queryBatch.errorMsgs());
    }

    private void recordLastRun(Integer taskId, int serverCount, int pushedCount, int failCount, List<String> queryErrors) {
        String status;
        String msg;
        if (failCount > 0) {
            status = "ERROR";
            msg = "查服 " + serverCount + " 台，推送成功 " + pushedCount + " 次，失败 " + failCount + " 次（详见推送失败日志）";
        } else if (!queryErrors.isEmpty() && serverCount == 0) {
            status = "ERROR";
            msg = String.join("；", queryErrors);
        } else if (!queryErrors.isEmpty()) {
            status = "WARN";
            msg = "查到 " + serverCount + " 台在线，部分异常：" + String.join("；", queryErrors);
        } else {
            status = "SUCCESS";
            msg = pushedCount > 0
                    ? "查到 " + serverCount + " 台在线，已触发推送 " + pushedCount + " 次"
                    : "查到 " + serverCount + " 台在线，当前地图未命中或已推送";
        }
        if (msg.length() > 500) {
            msg = msg.substring(0, 497) + "...";
        }
        try {
            taskMapper.update(null, Wrappers.lambdaUpdate(Task.class)
                    .set(Task::getLastRunTime, java.time.LocalDateTime.now())
                    .set(Task::getLastRunStatus, status)
                    .set(Task::getLastRunMsg, msg)
                    .eq(Task::getId, taskId));
        } catch (RuntimeException e) {
            log.debug("更新任务最近执行状态失败: taskId={}, err={}", taskId, e.getMessage());
        }
    }

    private enum PushAttemptOutcome {
        PUSHED,
        SKIP_CURRENT_MAP,
        RETRY_NEXT_POLL
    }

    private String resolveBotName(Integer botId, BotConfig bot) {
        if (bot != null && StringUtils.hasText(bot.getName())) {
            return bot.getName();
        }
        QqBotRuntime runtime = qqBotRuntimeManager.peek(botId);
        return runtime == null ? null : runtime.getBotName();
    }

    private String buildBotNotReadyReason(Integer botId, BotConfig bot) {
        if (bot == null) {
            return "关联机器人配置不存在或已被删除（botId=" + botId + "）";
        }
        QqBotRuntime runtime = qqBotRuntimeManager.peek(botId);
        if (runtime != null && StringUtils.hasText(runtime.getLastError())) {
            return "关联机器人未就绪：" + runtime.getLastError();
        }
        return "关联机器人未就绪且自动重连失败";
    }

    /**
     * 按主机 IP 去重合并后用虚拟线程并发查服（同一 IP 配了多个端口时只打一次 Steam API，再按端口过滤）
     */
    private QueryBatchResult queryServersConcurrently(Integer userId,
                                                     Integer gameType,
                                                     Set<String> serverIps) {
        Map<String, HostQueryTarget> grouped = new LinkedHashMap<>();
        for (String rawAddr : serverIps) {
            if (!StringUtils.hasText(rawAddr)) {
                continue;
            }
            String trimmed = rawAddr.trim();
            int colon = trimmed.lastIndexOf(':');
            String host = (colon > 0 && colon < trimmed.length() - 1)
                    ? trimmed.substring(0, colon).trim()
                    : trimmed;
            HostQueryTarget target = grouped.computeIfAbsent(host, ignored -> new HostQueryTarget());
            if (colon > 0 && colon < trimmed.length() - 1) {
                target.desiredAddrs.add(trimmed.toLowerCase(Locale.ROOT));
            } else {
                target.queryAllPorts = true;
            }
        }

        Semaphore permits = new Semaphore(MAX_PARALLEL_STEAM_QUERIES);
        List<CompletableFuture<SteamServerQueryClient.QueryResult>> futures = grouped.entrySet().stream()
                .map(entry -> CompletableFuture.supplyAsync(() -> {
                    try {
                        permits.acquire();
                        try {
                            SteamServerQueryClient.QueryResult raw =
                                    serverQueryClient.queryWithStatus(userId, gameType, entry.getKey());
                            HostQueryTarget filter = entry.getValue();
                            if (filter.queryAllPorts || raw.servers().isEmpty()) {
                                return raw;
                            }
                            List<SteamServerQueryClient.ServerInfo> filtered = raw.servers().stream()
                                    .filter(info -> StringUtils.hasText(info.addr())
                                            && filter.desiredAddrs.contains(info.addr().trim().toLowerCase(Locale.ROOT)))
                                    .toList();
                            String err = filtered.isEmpty() && !StringUtils.hasText(raw.errorMsg())
                                    ? "未匹配到指定端口"
                                    : raw.errorMsg();
                            return new SteamServerQueryClient.QueryResult(filtered, err);
                        } finally {
                            permits.release();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return new SteamServerQueryClient.QueryResult(List.of(), "查服任务被中断");
                    }
                }, steamQueryExecutor))
                .toList();

        Map<String, SteamServerQueryClient.ServerInfo> deduped = new LinkedHashMap<>();
        Set<String> errorMsgs = new LinkedHashSet<>();
        for (CompletableFuture<SteamServerQueryClient.QueryResult> future : futures) {
            SteamServerQueryClient.QueryResult result = future.join();
            if (StringUtils.hasText(result.errorMsg())) {
                errorMsgs.add(result.errorMsg());
            }
            for (SteamServerQueryClient.ServerInfo info : result.servers()) {
                if (StringUtils.hasText(info.addr())) {
                    deduped.putIfAbsent(info.addr().trim().toLowerCase(Locale.ROOT), info);
                }
            }
        }
        return new QueryBatchResult(new ArrayList<>(deduped.values()), new ArrayList<>(errorMsgs));
    }

    private record QueryBatchResult(List<SteamServerQueryClient.ServerInfo> servers, List<String> errorMsgs) {
    }

    private static final class HostQueryTarget {
        boolean queryAllPorts;
        final Set<String> desiredAddrs = new LinkedHashSet<>();
    }

    /**
     * 构造正文（第 1 行为 @ 人员，地图图片随 media 附带）：
     * 服务器名称
     * 地图中文名
     * 地图英文名
     * 人数信息
     * connect ip:port
     */
    private String buildPushBody(SteamServerQueryClient.ServerInfo info, MapInfo mapInfo) {
        String englishName = info.mapName().trim();
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(info.serverName())) {
            sb.append(info.serverName().trim()).append('\n');
        }
        if (mapInfo != null && StringUtils.hasText(mapInfo.getName())) {
            sb.append(mapInfo.getName().trim()).append('\n');
        }
        sb.append(englishName).append('\n');
        sb.append("人数：").append(info.players()).append('/').append(info.maxPlayers()).append('\n');
        String connectAddr = info.addr().contains(":") ? info.addr() : info.addr() + ":27015";
        sb.append("connect ").append(connectAddr);
        return sb.toString();
    }

    /**
     * 构造原生 Markdown 正文（@ 在第 1 行，服务器名作标题，随后为地图图片、引用块信息与独立成行的 connect 指令）
     */
    private String buildMarkdownBody(SteamServerQueryClient.ServerInfo info, MapInfo mapInfo, String imageUrl) {
        String englishName = info.mapName().trim();
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(info.serverName())) {
            sb.append("### ").append(escapeMarkdown(info.serverName().trim())).append('\n');
        }
        if (StringUtils.hasText(imageUrl)) {
            sb.append("![").append(escapeMarkdown(englishName))
                    .append(" #512px #288px](").append(imageUrl.trim()).append(")\n");
        }
        if (mapInfo != null && StringUtils.hasText(mapInfo.getName())) {
            sb.append("> 🗺️ **").append(escapeMarkdown(mapInfo.getName().trim())).append("**\n");
        }
        sb.append("> 📌 ").append(escapeMarkdown(englishName)).append('\n');
        sb.append("> 👥 **人数**：").append(info.players()).append(" / ").append(info.maxPlayers()).append('\n');
        sb.append("\n---\n");
        String connectAddr = info.addr().contains(":") ? info.addr() : info.addr() + ":27015";
        sb.append("connect ").append(connectAddr);
        return sb.toString();
    }

    private static String escapeMarkdown(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ("\\*_[]()~`>#+-!|".indexOf(c) >= 0) {
                out.append('\\');
            }
            out.append(c);
        }
        return out.toString();
    }

    private MapInfo findMapInfo(Integer gameType, String englishName) {
        if (gameType == null || !StringUtils.hasText(englishName)) {
            return null;
        }
        try {
            return mapInfoMapper.selectOne(Wrappers.lambdaQuery(MapInfo.class)
                    .eq(MapInfo::getGameType, gameType)
                    .eq(MapInfo::getEnglishName, englishName.trim())
                    .last("LIMIT 1"));
        } catch (RuntimeException e) {
            log.debug("查询地图信息失败: {}", e.getMessage());
            return null;
        }
    }

    private PushAttemptOutcome pushToTarget(Task task, String botName, NotificationTarget target,
                                            SteamServerQueryClient.ServerInfo info,
                                            String markdownBody, String plainBody, String imageUrl) {
        Integer taskId = task.getId();
        Integer botId = task.getBotId();
        String groupOpenid = target.getNotificationGroup();
        String atPrefix = target.buildAtPrefix();
        String markdownContent = StringUtils.hasText(atPrefix) ? atPrefix + "\n" + markdownBody : markdownBody;
        String plainContent = StringUtils.hasText(atPrefix) ? atPrefix + "\n" + plainBody : plainBody;
        try {
            qqBotApiService.sendGroupMarkdown(botId, groupOpenid, markdownContent, plainContent, imageUrl);
            return PushAttemptOutcome.PUSHED;
        } catch (BizException e) {
            if (QqBotRuntime.isNoProactiveMsgPermission(e)) {
                log.warn("群 {} 没有主动发消息权限，不进行二次推送并记录失败日志, taskId={}, reason={}",
                        groupOpenid, taskId, e.getMessage());
                pushFailLogService.recordTaskFail(task, botName, target,
                        info.addr(), info.serverName(), info.mapName(), e.getMessage());
                return PushAttemptOutcome.SKIP_CURRENT_MAP;
            }
            if (Integer.valueOf(1).equals(target.getNotification()) && QqBotRuntime.isAtEveryoneError(e)) {
                log.warn("群 {} 没有 @全体成员 权限或次数超限，自动去掉 @全体成员 降级推送, taskId={}, reason={}",
                        groupOpenid, taskId, e.getMessage());
                String usersOnly = target.buildAtUsersOnlyPrefix();
                String fallbackMd = StringUtils.hasText(usersOnly) ? usersOnly + "\n" + markdownBody : markdownBody;
                String fallbackPlain = StringUtils.hasText(usersOnly) ? usersOnly + "\n" + plainBody : plainBody;
                try {
                    qqBotApiService.sendGroupMarkdown(botId, groupOpenid, fallbackMd, fallbackPlain, imageUrl);
                    return PushAttemptOutcome.PUSHED;
                } catch (BizException retryEx) {
                    log.warn("定时推送降级重试仍失败, taskId={}, groupOpenid={}, reason={}",
                            taskId, groupOpenid, retryEx.getMessage());
                    pushFailLogService.recordTaskFail(task, botName, target,
                            info.addr(), info.serverName(), info.mapName(), retryEx.getMessage());
                    return QqBotRuntime.isNoProactiveMsgPermission(retryEx)
                            ? PushAttemptOutcome.SKIP_CURRENT_MAP
                            : PushAttemptOutcome.RETRY_NEXT_POLL;
                } catch (RuntimeException retryEx) {
                    String reason = QqBotRuntime.describe(retryEx, "定时推送降级重试");
                    log.warn("定时推送降级重试异常, taskId={}, groupOpenid={}, reason={}",
                            taskId, groupOpenid, reason);
                    pushFailLogService.recordTaskFail(task, botName, target,
                            info.addr(), info.serverName(), info.mapName(), reason);
                    return QqBotRuntime.isNoProactiveMsgPermission(retryEx)
                            ? PushAttemptOutcome.SKIP_CURRENT_MAP
                            : PushAttemptOutcome.RETRY_NEXT_POLL;
                }
            }
            log.warn("定时推送失败, taskId={}, groupOpenid={}, reason={}", taskId, groupOpenid, e.getMessage());
            pushFailLogService.recordTaskFail(task, botName, target,
                    info.addr(), info.serverName(), info.mapName(), e.getMessage());
            return PushAttemptOutcome.RETRY_NEXT_POLL;
        } catch (RuntimeException e) {
            String reason = QqBotRuntime.describe(e, "定时推送");
            log.warn("定时推送异常, taskId={}, groupOpenid={}, reason={}", taskId, groupOpenid, reason);
            pushFailLogService.recordTaskFail(task, botName, target,
                    info.addr(), info.serverName(), info.mapName(), reason);
            return QqBotRuntime.isNoProactiveMsgPermission(e)
                    ? PushAttemptOutcome.SKIP_CURRENT_MAP
                    : PushAttemptOutcome.RETRY_NEXT_POLL;
        }
    }
}
