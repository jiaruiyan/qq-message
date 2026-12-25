package cn.qiufengluoyue.scheduler;

import cn.qiufengluoyue.bot.QqBotRuntime;
import cn.qiufengluoyue.bot.QqBotRuntimeManager;
import cn.qiufengluoyue.bot.SteamServerQueryClient;
import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.dto.NotificationTarget;
import cn.qiufengluoyue.dto.ServerTarget;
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
import cn.qiufengluoyue.util.ServerAddrUtil;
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
import java.util.Collection;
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
    private static final int MAX_PARALLEL_UDP_QUERIES = 16;
    private static final int DEFAULT_SOURCE_PORT = 27015;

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

        Map<String, ServerTarget> mergedTargets = new LinkedHashMap<>();
        mergeServerTargets(mergedTargets, JsonUtil.readServerTargets(task.getServerIpList()));
        List<Integer> groupIds = JsonUtil.readIntList(task.getServerGroupIdList());
        if (!groupIds.isEmpty()) {
            for (ServerGroup group : serverGroupMapper.selectByIds(groupIds)) {
                if (group != null) {
                    mergeServerTargets(mergedTargets, JsonUtil.readServerTargets(group.getServerIpList()));
                }
            }
        }
        List<String> targetMaps = JsonUtil.readStringList(task.getMapNameList());
        List<NotificationTarget> targets = JsonUtil.readTargets(task.getNotificationList());
        if (mergedTargets.isEmpty() || targetMaps.isEmpty() || targets.isEmpty() || task.getBotId() == null) {
            return;
        }

        BotConfig bot = botConfigMapper.selectById(task.getBotId());
        String botName = resolveBotName(task.getBotId(), bot);
        Boolean botReady = null;
        String botNotReadyReason = null;

        QueryBatchResult queryBatch = queryServersConcurrently(
                task.getCreateUserId(), task.getGameType(), mergedTargets.values());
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

    private static void mergeServerTargets(Map<String, ServerTarget> merged, List<ServerTarget> incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return;
        }
        for (ServerTarget item : incoming) {
            if (item == null || !StringUtils.hasText(item.getAddr())) {
                continue;
            }
            String addr = item.getAddr().trim();
            String key = addr.toLowerCase(Locale.ROOT);
            // 任务自身的列表先入表，绑定的服务器组后入表；同 ip:port 以任务自身配置优先
            merged.putIfAbsent(key, new ServerTarget(addr, item.effectiveMode()));
        }
    }

    /**
     * 按每条地址的查询模式（queryMode）分流执行：
     * <ul>
     *     <li>STEAM_THEN_A2S（默认）：优先按 IP 去重调 Steam Web API，未命中该 ip:port 时再调 UDP A2S_INFO；</li>
     *     <li>STEAM_ONLY：仅按 IP 去重调 Steam Web API，未命中时不调 UDP A2S_INFO；</li>
     *     <li>A2S_ONLY：跳过 Steam Web API，直接调用 UDP A2S_INFO。</li>
     * </ul>
     */
    private QueryBatchResult queryServersConcurrently(Integer userId,
                                                     Integer gameType,
                                                     Collection<ServerTarget> serverTargets) {
        Map<String, HostQueryTarget> steamGrouped = new LinkedHashMap<>();
        List<ResolvedTargetEntry> orderedEntries = new ArrayList<>();
        Map<String, Boolean> udpPlan = new LinkedHashMap<>(); // addr -> true 表示单 A2S_INFO 直连，false 表示 Steam 缺失兜底

        for (ServerTarget item : serverTargets) {
            if (item == null || !StringUtils.hasText(item.getAddr())) {
                continue;
            }
            String trimmed = item.getAddr().trim();
            String mode = item.effectiveMode();
            ServerAddrUtil.HostPort parsed = ServerAddrUtil.parseIpPortOrNull(trimmed);

            String host;
            String targetAddr;
            boolean portlessLegacy = false;
            if (parsed != null) {
                host = parsed.ip();
                targetAddr = parsed.addr();
            } else {
                int colon = trimmed.lastIndexOf(':');
                if (colon > 0 && colon < trimmed.length() - 1) {
                    host = trimmed.substring(0, colon).trim();
                    targetAddr = trimmed;
                } else {
                    host = trimmed;
                    targetAddr = trimmed + ":" + DEFAULT_SOURCE_PORT;
                    portlessLegacy = true;
                }
            }

            if (ServerTarget.MODE_A2S_ONLY.equals(mode)) {
                udpPlan.putIfAbsent(targetAddr, Boolean.TRUE);
                orderedEntries.add(new ResolvedTargetEntry(host, targetAddr, mode, false));
                continue;
            }

            HostQueryTarget hostTarget = steamGrouped.computeIfAbsent(host, HostQueryTarget::new);
            if (portlessLegacy) {
                hostTarget.queryAllPorts = true;
                if (ServerTarget.MODE_STEAM_THEN_A2S.equals(mode)) {
                    hostTarget.fallbackPortlessToUdp = true;
                }
                orderedEntries.add(new ResolvedTargetEntry(host, targetAddr, mode, true));
            } else {
                hostTarget.desiredAddrs.add(targetAddr);
                if (ServerTarget.MODE_STEAM_THEN_A2S.equals(mode)) {
                    hostTarget.udpFallbackAddrs.add(targetAddr);
                }
                orderedEntries.add(new ResolvedTargetEntry(host, targetAddr, mode, false));
            }
        }

        // 1. 对需要走 Steam Web API（STEAM_THEN_A2S / STEAM_ONLY）的目标，按纯 IP 去重并发查询
        if (!steamGrouped.isEmpty()) {
            Semaphore steamPermits = new Semaphore(MAX_PARALLEL_STEAM_QUERIES);
            List<CompletableFuture<Void>> steamFutures = steamGrouped.values().stream()
                    .map(target -> CompletableFuture.runAsync(() -> {
                        try {
                            steamPermits.acquire();
                            try {
                                SteamServerQueryClient.QueryResult raw =
                                        serverQueryClient.queryWithStatus(userId, gameType, target.host);
                                target.steamResult = raw != null
                                        ? raw
                                        : new SteamServerQueryClient.QueryResult(List.of(), null);
                            } finally {
                                steamPermits.release();
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            target.steamResult = new SteamServerQueryClient.QueryResult(List.of(), "查服任务被中断");
                        }
                    }, steamQueryExecutor))
                    .toList();
            steamFutures.forEach(CompletableFuture::join);
        }

        // 2. 仅对配置了 STEAM_THEN_A2S 且 Steam Web API 未命中的 ip:port 安排兜底 UDP，与 A2S_ONLY 一并执行
        for (HostQueryTarget target : steamGrouped.values()) {
            for (SteamServerQueryClient.ServerInfo info : target.steamResult.servers()) {
                if (StringUtils.hasText(info.addr())) {
                    target.steamByAddr.putIfAbsent(info.addr().trim().toLowerCase(Locale.ROOT), info);
                }
            }
            for (String fallbackAddr : target.udpFallbackAddrs) {
                String key = fallbackAddr.toLowerCase(Locale.ROOT);
                if (!target.steamByAddr.containsKey(key)) {
                    udpPlan.putIfAbsent(fallbackAddr, Boolean.FALSE);
                }
            }
            if (target.queryAllPorts && target.fallbackPortlessToUdp
                    && target.desiredAddrs.isEmpty() && target.steamByAddr.isEmpty()) {
                udpPlan.putIfAbsent(target.host + ":" + DEFAULT_SOURCE_PORT, Boolean.FALSE);
            }
        }

        Map<String, SteamServerQueryClient.QueryResult> udpResults = new ConcurrentHashMap<>();
        if (!udpPlan.isEmpty()) {
            Semaphore udpPermits = new Semaphore(MAX_PARALLEL_UDP_QUERIES);
            List<CompletableFuture<Void>> udpFutures = udpPlan.entrySet().stream()
                    .map(entry -> CompletableFuture.runAsync(() -> {
                        String addr = entry.getKey();
                        boolean direct = Boolean.TRUE.equals(entry.getValue());
                        String key = addr.toLowerCase(Locale.ROOT);
                        try {
                            udpPermits.acquire();
                            try {
                                if (direct) {
                                    log.info("服务器 {} 配置为单 A2S_INFO 模式，直接执行 UDP 查询", addr);
                                } else {
                                    log.info("Steam Web API 未返回 {}，降级执行 UDP A2S_INFO 查询", addr);
                                }
                                SteamServerQueryClient.QueryResult res = serverQueryClient.queryByUdp(userId, addr);
                                udpResults.put(key, res != null
                                        ? res
                                        : new SteamServerQueryClient.QueryResult(List.of(), "未查到在线服务器（" + addr + "）"));
                            } finally {
                                udpPermits.release();
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            udpResults.put(key, new SteamServerQueryClient.QueryResult(List.of(), "查服任务被中断"));
                        }
                    }, steamQueryExecutor))
                    .toList();
            udpFutures.forEach(CompletableFuture::join);
        }

        // 3. 按配置顺序汇总结果与错误信息
        Map<String, SteamServerQueryClient.ServerInfo> deduped = new LinkedHashMap<>();
        Set<String> errorMsgs = new LinkedHashSet<>();
        for (ResolvedTargetEntry entry : orderedEntries) {
            String key = entry.targetAddr.toLowerCase(Locale.ROOT);
            if (ServerTarget.MODE_A2S_ONLY.equals(entry.mode)) {
                collectUdpOutcome(key, entry.targetAddr, udpResults.get(key), null, deduped, errorMsgs);
                continue;
            }

            HostQueryTarget hostTarget = steamGrouped.get(entry.host);
            String steamErr = hostTarget == null ? null : hostTarget.steamResult.errorMsg();

            if (entry.portlessLegacy) {
                if (hostTarget != null && !hostTarget.steamByAddr.isEmpty()) {
                    hostTarget.steamByAddr.forEach(deduped::putIfAbsent);
                } else if (ServerTarget.MODE_STEAM_ONLY.equals(entry.mode)) {
                    errorMsgs.add(StringUtils.hasText(steamErr)
                            ? steamErr
                            : "Steam Web API 未查到在线服务器（" + entry.host + "）");
                } else {
                    collectUdpOutcome(key, entry.targetAddr, udpResults.get(key), steamErr, deduped, errorMsgs);
                }
                continue;
            }

            SteamServerQueryClient.ServerInfo fromSteam = hostTarget == null ? null : hostTarget.steamByAddr.get(key);
            if (fromSteam != null) {
                deduped.putIfAbsent(key, fromSteam);
            } else if (ServerTarget.MODE_STEAM_ONLY.equals(entry.mode)) {
                errorMsgs.add(StringUtils.hasText(steamErr)
                        ? steamErr
                        : "Steam Web API 未查到在线服务器（" + entry.targetAddr + "）");
            } else {
                collectUdpOutcome(key, entry.targetAddr, udpResults.get(key), steamErr, deduped, errorMsgs);
            }
        }
        return new QueryBatchResult(new ArrayList<>(deduped.values()), new ArrayList<>(errorMsgs));
    }

    private static void collectUdpOutcome(String key,
                                          String displayAddr,
                                          SteamServerQueryClient.QueryResult udpRes,
                                          String fallbackSteamErr,
                                          Map<String, SteamServerQueryClient.ServerInfo> deduped,
                                          Set<String> errorMsgs) {
        if (udpRes != null && !udpRes.servers().isEmpty()) {
            for (SteamServerQueryClient.ServerInfo info : udpRes.servers()) {
                String infoKey = StringUtils.hasText(info.addr())
                        ? info.addr().trim().toLowerCase(Locale.ROOT)
                        : key;
                deduped.putIfAbsent(infoKey, info);
            }
        } else if (udpRes != null && StringUtils.hasText(udpRes.errorMsg())) {
            errorMsgs.add(udpRes.errorMsg());
        } else if (StringUtils.hasText(fallbackSteamErr)) {
            errorMsgs.add(fallbackSteamErr);
        } else {
            errorMsgs.add("未查到在线服务器（" + displayAddr + "）");
        }
    }

    private record ResolvedTargetEntry(String host, String targetAddr, String mode, boolean portlessLegacy) {
    }

    private record QueryBatchResult(List<SteamServerQueryClient.ServerInfo> servers, List<String> errorMsgs) {
    }

    private static final class HostQueryTarget {
        final String host;
        boolean queryAllPorts;
        boolean fallbackPortlessToUdp;
        final Set<String> desiredAddrs = new LinkedHashSet<>();
        final Set<String> udpFallbackAddrs = new LinkedHashSet<>();
        final Map<String, SteamServerQueryClient.ServerInfo> steamByAddr = new LinkedHashMap<>();
        volatile SteamServerQueryClient.QueryResult steamResult =
                new SteamServerQueryClient.QueryResult(List.of(), null);

        private HostQueryTarget(String host) {
            this.host = host;
        }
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
