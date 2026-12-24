package cn.qiufengluoyue.service.impl;

import cn.qiufengluoyue.bot.QqBotRuntime;
import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.common.ResultCode;
import cn.qiufengluoyue.dto.NotificationTarget;
import cn.qiufengluoyue.dto.NotificationTestRequest;
import cn.qiufengluoyue.dto.ServerTarget;
import cn.qiufengluoyue.dto.TaskRequest;
import cn.qiufengluoyue.mapper.ServerGroupMapper;
import cn.qiufengluoyue.mapper.TaskMapper;
import cn.qiufengluoyue.po.BotConfig;
import cn.qiufengluoyue.po.ServerGroup;
import cn.qiufengluoyue.po.Task;
import cn.qiufengluoyue.scheduler.TaskExecutionScheduler;
import cn.qiufengluoyue.service.BotConfigService;
import cn.qiufengluoyue.service.BotGroupMemberService;
import cn.qiufengluoyue.service.PushFailLogService;
import cn.qiufengluoyue.service.QqBotApiService;
import cn.qiufengluoyue.service.TaskService;
import cn.qiufengluoyue.util.JsonUtil;
import cn.qiufengluoyue.util.ServerAddrUtil;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.QqGroupVO;
import cn.qiufengluoyue.vo.QqMemberVO;
import cn.qiufengluoyue.vo.QqPushResultVO;
import cn.qiufengluoyue.vo.TaskVO;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * <p>
 * 定时任务 服务实现类
 * </p>
 * <p>
 * 三个列表列（IP、地图、通知配置）库里都是文本，接口进出用结构化对象，转换收在 {@link JsonUtil}。
 * 页面要的群候选、群成员、测试推送都走 {@link QqBotApiService}，AppSecret 只在这条链路里出现，
 * 不会进任何出参。
 * </p>
 *
 * @author YJR
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TaskServiceImpl extends ServiceImpl<TaskMapper, Task> implements TaskService {

    /**
     * 单页最大条数，避免前端传个巨大的 size 把表拖出来
     */
    private static final long MAX_PAGE_SIZE = 100L;

    /**
     * 兜底页大小：size 传 0 或负数时按默认值走，MP 的 size=0 会查出空列表、负数则不分页
     */
    private static final long DEFAULT_PAGE_SIZE = 10L;

    /**
     * 与 task 建表语句的列长度保持一致；超长直接 400，别让 MySQL 抛 truncation 变成 500
     */
    private static final int NAME_MAX_LENGTH = 200;

    /**
     * corn 这列只有 varchar(20)，六段式表达式基本够用，超了说明填的是别的东西
     */
    private static final int CORN_MAX_LENGTH = 20;

    /**
     * IP / 地图列表：一条最长多少字符、最多几条。列是 TEXT，限制是防有人一次粘进来整段网段
     */
    private static final int LIST_ITEM_MAX_LENGTH = 200;
    private static final int LIST_MAX_ITEMS = 50;

    /**
     * 通知配置：群标识和成员 openid 都是 QQ 给的定长串，昵称/群名按页面输入框收一下
     */
    private static final int GROUP_MAX_LENGTH = 64;
    private static final int GROUP_NAME_MAX_LENGTH = 100;
    private static final int USER_MAX_ITEMS = 50;
    private static final int USER_NAME_MAX_LENGTH = 100;
    private static final int NOTIFICATION_MAX_GROUPS = 20;

    /**
     * notification_list 整列的 JSON 长度上限（列本身是 longtext，这里是防极端输入）
     */
    private static final int NOTIFICATION_JSON_MAX_LENGTH = 20_000;

    /**
     * 群成员一次给页面多少条；QQ 接口单页 30，服务层会翻页凑到这个数
     */
    private static final int DEFAULT_MEMBER_LIMIT = 60;
    private static final int MAX_MEMBER_LIMIT = 300;

    /**
     * 聚合「可选群」时最多翻多少条任务，历史任务再多也不该为了一次下拉把整表读出来
     */
    private static final long GROUP_SCAN_TASK_LIMIT = 100L;

    /**
     * 群信息接口是给「校验」用的，下拉里逐个补名时最多问这么多群，剩下的直接用存好的群名
     */
    private static final int GROUP_INFO_LOOKUP_LIMIT = 20;

    /**
     * 一次请求里同时打 QQ 的上限：够快，又不会把平台频控打满
     */
    private static final int MAX_PARALLEL_QQ_CALLS = 10;

    private static final String CORN_EXAMPLE = "0 0/10 * * * ?";

    private static final String DEFAULT_TEST_CONTENT = "这是一条通知配置自检消息，收到即可，无需回复。";

    /**
     * 机器人只用来校验绑定关系和补名字，逻辑删除由 BotConfigService 自己处理
     */
    private final BotConfigService botConfigService;

    /**
     * QQ 开放平台出口：群信息、群成员、发送测试消息
     */
    private final QqBotApiService qqBotApiService;

    /**
     * 定时任务动态调度器：增删改后立即刷新/取消调度
     */
    private final TaskExecutionScheduler taskExecutionScheduler;

    private final ServerGroupMapper serverGroupMapper;

    private final BotGroupMemberService botGroupMemberService;

    private final PushFailLogService pushFailLogService;

    /**
     * QQ 调用是纯 IO，用虚拟线程并发跑，别让群下拉和批量测试推送串行占住请求线程
     */
    private final ExecutorService qqCallExecutor = Executors.newVirtualThreadPerTaskExecutor();

    @PreDestroy
    void shutdownQqCallExecutor() {
        qqCallExecutor.shutdownNow();
    }

    @Override
    public PageResult<TaskVO> pageQuery(Integer id, String name, long current, long size,
                                        Integer currentUserId, boolean admin) {
        long pageCurrent = Math.max(current, 1L);
        long pageSize = size < 1L ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        String nameKeyword = name == null ? "" : name.trim();

        Page<Task> page = lambdaQuery()
                // 非管理员的可见范围直接钉在自己创建的记录上，越权的 id/name 查询自然查不到东西
                .eq(!admin, Task::getCreateUserId, currentUserId)
                .eq(id != null, Task::getId, id)
                .like(StringUtils.hasText(nameKeyword), Task::getName, nameKeyword)
                .orderByDesc(Task::getId)
                .page(new Page<>(pageCurrent, pageSize));

        Map<Integer, String> botNames = botNames(page.getRecords().stream()
                .map(Task::getBotId)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
        Map<Integer, String> groupNames = serverGroupNames(page.getRecords());

        return PageResult.of(page.convert(task -> new TaskVO(
                task,
                botNames.get(task.getBotId()),
                resolveGroupNames(task.getServerGroupIdList(), groupNames))));
    }

    @Override
    public TaskVO create(TaskRequest request, Integer currentUserId, boolean admin) {
        BotConfig bot = requireBot(request.getBotId(), currentUserId, admin);
        List<ServerTarget> serverIps = optionalIpList(request.getServerIpList());
        List<Integer> groupIds = requireServerGroupIds(request.getServerGroupIdList(), currentUserId, admin);
        if (serverIps.isEmpty() && groupIds.isEmpty()) {
            throw new BizException("IP 列表和服务器组至少填写一项");
        }
        Task task = new Task()
                .setName(requireName(request.getName()))
                .setEnable(requireEnable(request.getEnable()))
                .setCorn(requireCorn(request.getCorn()))
                .setGameType(requireGameType(request.getGameType()))
                .setServerIpList(JsonUtil.write(serverIps))
                .setServerGroupIdList(JsonUtil.write(groupIds))
                .setMapNameList(JsonUtil.write(requireItemList(request.getMapNameList(), "地图名列表")))
                .setNotificationList(JsonUtil.write(requireTargets(request.getNotificationList())))
                .setBotId(bot.getId())
                .setCreateUserId(currentUserId)
                .setCreateTime(LocalDateTime.now())
                .setDel(false);
        save(task);
        taskExecutionScheduler.refreshTask(task.getId());
        return new TaskVO(task, bot.getName(), resolveGroupNames(task.getServerGroupIdList(),
                serverGroupNames(List.of(task))));
    }

    @Override
    public TaskVO update(TaskRequest request, Integer currentUserId, boolean admin) {
        if (request.getId() == null) {
            throw new BizException("缺少任务 id");
        }
        Task exists = getById(request.getId());
        if (exists == null) {
            throw new BizException("任务不存在");
        }
        checkEditable(exists, currentUserId, admin);
        BotConfig bot = requireBot(request.getBotId(), currentUserId, admin);
        List<ServerTarget> serverIps = optionalIpList(request.getServerIpList());
        List<Integer> groupIds = requireServerGroupIds(request.getServerGroupIdList(), currentUserId, admin);
        if (serverIps.isEmpty() && groupIds.isEmpty()) {
            throw new BizException("IP 列表和服务器组至少填写一项");
        }

        lambdaUpdate()
                .set(Task::getName, requireName(request.getName()))
                .set(Task::getEnable, requireEnable(request.getEnable()))
                .set(Task::getCorn, requireCorn(request.getCorn()))
                .set(Task::getGameType, requireGameType(request.getGameType()))
                // 列表列均显式 set：避免 updateById 的 null 跳过策略
                .set(Task::getServerIpList, JsonUtil.write(serverIps))
                .set(Task::getServerGroupIdList, JsonUtil.write(groupIds))
                .set(Task::getMapNameList, JsonUtil.write(requireItemList(request.getMapNameList(), "地图名列表")))
                .set(Task::getNotificationList, JsonUtil.write(requireTargets(request.getNotificationList())))
                .set(Task::getBotId, bot.getId())
                // 创建人和创建时间不随修改变化，这里一概不动
                .eq(Task::getId, exists.getId())
                .update();

        taskExecutionScheduler.refreshTask(exists.getId());
        Task updated = getById(exists.getId());
        return new TaskVO(updated, bot.getName(), resolveGroupNames(updated.getServerGroupIdList(),
                serverGroupNames(List.of(updated))));
    }

    @Override
    public void remove(Integer id, Integer currentUserId, boolean admin) {
        if (id == null) {
            throw new BizException("缺少任务 id");
        }
        Task exists = getById(id);
        if (exists == null) {
            throw new BizException("任务不存在");
        }
        checkEditable(exists, currentUserId, admin);
        // 实体上标了 @TableLogic，这里是把 del 置为 1，不物理删行
        removeById(id);
        taskExecutionScheduler.cancelTask(id);
    }

    @Override
    public List<QqGroupVO> selectableGroups(Integer botId, Integer currentUserId, boolean admin) {
        BotConfig bot = requireBot(botId, currentUserId, admin);
        Map<String, String> stored = storedGroups(bot.getId(), currentUserId, admin);
        // 群信息最多问前 20 个，剩下的直接用存好的群名；一个个串行打接口时下拉会明显卡顿
        List<Supplier<QqGroupVO>> tasks = new ArrayList<>(stored.size());
        int index = 0;
        for (Map.Entry<String, String> entry : stored.entrySet()) {
            if (index < GROUP_INFO_LOOKUP_LIMIT) {
                tasks.add(() -> lookupGroupInfo(bot.getId(), entry));
            } else {
                tasks.add(() -> new QqGroupVO(entry.getKey(), entry.getValue(), null));
            }
            index++;
        }
        return runBounded(tasks);
    }

    @Override
    public QqGroupVO checkGroup(Integer botId, String groupOpenid, Integer currentUserId, boolean admin) {
        BotConfig bot = requireBot(botId, currentUserId, admin);
        String openid = requireGroupOpenid(groupOpenid);
        return qqBotApiService.groupInfo(bot.getId(), openid);
    }

    @Override
    public List<QqMemberVO> groupMembers(Integer botId, String groupOpenid, Integer limit, boolean refresh,
                                         Integer currentUserId, boolean admin) {
        BotConfig bot = requireBot(botId, currentUserId, admin);
        String openid = requireGroupOpenid(groupOpenid);
        int size = limit == null || limit < 1 ? DEFAULT_MEMBER_LIMIT : Math.min(limit, MAX_MEMBER_LIMIT);
        if (!refresh) {
            List<QqMemberVO> cached = botGroupMemberService.listCached(bot.getId(), openid, size);
            if (!cached.isEmpty()) {
                return cached;
            }
        }
        List<QqMemberVO> remote = qqBotApiService.groupMembers(bot.getId(), openid, size);
        botGroupMemberService.syncMembers(bot.getId(), openid, remote);
        return remote.stream()
                // 机器人自己也在成员列表里，@ 它没意义
                .filter(member -> !Boolean.TRUE.equals(member.getBot()))
                .toList();
    }

    @Override
    public List<QqPushResultVO> testPush(NotificationTestRequest request, Integer currentUserId, boolean admin) {
        BotConfig bot = requireBot(request == null ? null : request.getBotId(), currentUserId, admin);
        String text = requireText(request.getContent());
        List<NotificationTarget> targets = requireTargets(request.getNotificationList());
        Task relatedTask = resolveAccessibleTask(request.getTaskId(), currentUserId, admin);
        // 逐群串行发送时，20 个群 × 单次超时就能超过前端的 30 秒；这里按有界并发发，结果顺序不变
        List<Supplier<QqPushResultVO>> tasks = new ArrayList<>(targets.size());
        for (NotificationTarget target : targets) {
            tasks.add(() -> pushToGroup(bot, relatedTask, currentUserId, target, text));
        }
        return runBounded(tasks);
    }

    private Task resolveAccessibleTask(Integer taskId, Integer currentUserId, boolean admin) {
        if (taskId == null) {
            return null;
        }
        Task candidate = getById(taskId);
        if (candidate == null) {
            return null;
        }
        if (!admin && !Objects.equals(candidate.getCreateUserId(), currentUserId)) {
            return null;
        }
        return candidate;
    }

    /**
     * 群信息接口本身可能没开权限，问不动就退回存好的群名，别让下拉整块空掉
     */
    private QqGroupVO lookupGroupInfo(Integer botId, Map.Entry<String, String> entry) {
        String openid = entry.getKey();
        String storedName = entry.getValue();
        try {
            QqGroupVO info = qqBotApiService.groupInfo(botId, openid);
            return new QqGroupVO(openid,
                    StringUtils.hasText(info.getGroupName()) ? info.getGroupName() : storedName,
                    info.getMemberCount());
        } catch (BizException e) {
            log.info("群信息接口未取得, botId={}, groupOpenid={}, reason={}", botId, openid, e.getMessage());
            return new QqGroupVO(openid, storedName, null);
        }
    }

    /**
     * 一个群失败不影响其它群，把原因带回去让页面逐条展示：
     * <ul>
     *     <li>若开启了「通知全员」且仅因无 @全体成员 权限或次数超限失败：自动去掉 @全体成员 降级发送；</li>
     *     <li>若无群内主动发消息权限或其它原因导致发送失败：不做二次推送，直接记录到推送失败日志表。</li>
     * </ul>
     */
    private QqPushResultVO pushToGroup(BotConfig bot, Task relatedTask, Integer currentUserId,
                                       NotificationTarget target, String text) {
        String group = target.getNotificationGroup();
        try {
            String messageId = qqBotApiService.sendGroupText(bot.getId(), group, target.buildContent(text));
            return new QqPushResultVO(group, target.getGroupName(), true, messageId, null, "已发送");
        } catch (BizException e) {
            if (!QqBotRuntime.isNoProactiveMsgPermission(e)
                    && Integer.valueOf(1).equals(target.getNotification())
                    && QqBotRuntime.isAtEveryoneError(e)) {
                try {
                    String messageId = qqBotApiService.sendGroupText(
                            bot.getId(), group, target.buildUsersOnlyContent(text));
                    return new QqPushResultVO(group, target.getGroupName(), true, messageId, null,
                            "无 @全体成员 权限或次数超限，已自动去掉 @全体成员 降级发送");
                } catch (BizException retryEx) {
                    pushFailLogService.recordTestFail(currentUserId, bot, relatedTask, target, retryEx.getMessage());
                    return new QqPushResultVO(group, target.getGroupName(), false, null,
                            QqBotRuntime.extractErrCode(retryEx), retryEx.getMessage());
                } catch (RuntimeException retryEx) {
                    String reason = QqBotRuntime.describe(retryEx, "测试推送降级重试");
                    pushFailLogService.recordTestFail(currentUserId, bot, relatedTask, target, reason);
                    return new QqPushResultVO(group, target.getGroupName(), false, null,
                            QqBotRuntime.extractErrCode(retryEx), reason);
                }
            }
            pushFailLogService.recordTestFail(currentUserId, bot, relatedTask, target, e.getMessage());
            return new QqPushResultVO(group, target.getGroupName(), false, null,
                    QqBotRuntime.extractErrCode(e), e.getMessage());
        } catch (RuntimeException e) {
            String reason = "测试推送失败：" + (StringUtils.hasText(e.getMessage())
                    ? e.getMessage()
                    : e.getClass().getSimpleName());
            pushFailLogService.recordTestFail(currentUserId, bot, relatedTask, target, reason);
            return new QqPushResultVO(group, target.getGroupName(), false, null,
                    QqBotRuntime.extractErrCode(e), reason);
        }
    }

    /**
     * 有界并发执行，返回顺序与任务入参一致；任务内部的业务失败自己转成结果，这里只负责调度
     */
    private <T> List<T> runBounded(List<Supplier<T>> tasks) {
        Semaphore permits = new Semaphore(MAX_PARALLEL_QQ_CALLS);
        List<CompletableFuture<T>> futures = tasks.stream()
                .map(task -> CompletableFuture.supplyAsync(() -> {
                    try {
                        permits.acquire();
                        try {
                            return task.get();
                        } finally {
                            permits.release();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new BizException("请求已中断，请稍后重试");
                    }
                }, qqCallExecutor))
                .toList();
        return futures.stream().map(CompletableFuture::join).toList();
    }

    /**
     * 归属校验：管理员可以改删任意记录，普通用户只能动自己创建的
     */
    private void checkEditable(Task task, Integer currentUserId, boolean admin) {
        if (admin) {
            return;
        }
        if (!Objects.equals(task.getCreateUserId(), currentUserId)) {
            throw new BizException(ResultCode.FORBIDDEN, "只能操作自己创建的任务");
        }
    }

    /**
     * 批量补机器人名字：一次 listByIds 而不是每行查一次；
     * 已被删除的机器人查不到，前端拿到 null 显示占位符
     * <p>
     * 空集合特意用 Collections.emptyMap() 而不是 Map.of()：后者 get(null) 会抛 NPE，
     * 而 bot_id 理论上可能是历史脏数据的 null，这里不该把列表接口炸掉。
     * </p>
     */
    private Map<Integer, String> botNames(List<Integer> botIds) {
        if (botIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return botConfigService.listByIds(botIds).stream()
                .collect(Collectors.toMap(BotConfig::getId, BotConfig::getName, (first, second) -> first));
    }

    private Map<Integer, String> serverGroupNames(List<Task> tasks) {
        List<Integer> allIds = tasks.stream()
                .flatMap(t -> JsonUtil.readIntList(t.getServerGroupIdList()).stream())
                .distinct()
                .toList();
        if (allIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return serverGroupMapper.selectByIds(allIds).stream()
                .collect(Collectors.toMap(ServerGroup::getId, ServerGroup::getName, (first, second) -> first));
    }

    private List<String> resolveGroupNames(String storedGroupIds, Map<Integer, String> nameMap) {
        List<Integer> ids = JsonUtil.readIntList(storedGroupIds);
        if (ids.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> names = new ArrayList<>(ids.size());
        for (Integer id : ids) {
            String name = nameMap.get(id);
            if (StringUtils.hasText(name)) {
                names.add(name);
            }
        }
        return names;
    }

    private List<ServerTarget> optionalIpList(List<ServerTarget> items) {
        if (items == null || items.isEmpty()) {
            return new ArrayList<>();
        }
        Map<String, ServerTarget> distinct = new LinkedHashMap<>();
        for (ServerTarget item : items) {
            if (item == null) {
                continue;
            }
            String trimmed = item.getAddr() == null ? "" : item.getAddr().trim();
            if (!StringUtils.hasText(trimmed)) {
                continue;
            }
            if (trimmed.length() > LIST_ITEM_MAX_LENGTH) {
                throw new BizException("IP 列表每条不能超过 " + LIST_ITEM_MAX_LENGTH + " 个字符");
            }
            String normalized = ServerAddrUtil.requireIpPort(trimmed);
            String mode = ServerTarget.parseValidModeOrNull(item.getQueryMode());
            if (mode == null) {
                throw new BizException("服务器地址「" + normalized + "」的查询模式不合法");
            }
            String key = normalized.toLowerCase(Locale.ROOT);
            distinct.putIfAbsent(key, new ServerTarget(normalized, mode));
        }
        if (distinct.size() > LIST_MAX_ITEMS) {
            throw new BizException("IP 列表最多 " + LIST_MAX_ITEMS + " 条");
        }
        return new ArrayList<>(distinct.values());
    }

    private List<Integer> requireServerGroupIds(List<Integer> ids, Integer currentUserId, boolean admin) {
        if (ids == null || ids.isEmpty()) {
            return new ArrayList<>();
        }
        Set<Integer> distinct = new LinkedHashSet<>();
        for (Integer id : ids) {
            if (id != null) {
                distinct.add(id);
            }
        }
        if (distinct.isEmpty()) {
            return new ArrayList<>();
        }
        if (distinct.size() > LIST_MAX_ITEMS) {
            throw new BizException("绑定服务器组最多 " + LIST_MAX_ITEMS + " 个");
        }
        List<ServerGroup> found = serverGroupMapper.selectByIds(distinct);
        Map<Integer, ServerGroup> foundMap = found.stream()
                .collect(Collectors.toMap(ServerGroup::getId, g -> g, (a, b) -> a));
        for (Integer id : distinct) {
            ServerGroup group = foundMap.get(id);
            if (group == null) {
                throw new BizException("绑定的服务器组不存在（id=" + id + "）");
            }
            if (!admin && !Objects.equals(group.getCreateUserId(), currentUserId)) {
                throw new BizException(ResultCode.FORBIDDEN, "只能绑定自己创建的服务器组");
            }
        }
        return new ArrayList<>(distinct);
    }

    /**
     * 绑定关系校验：机器人得存在；非管理员还只能绑自己创建的，
     * 否则就等于能把别人名下的机器人挂到自己的任务上跑
     */
    private BotConfig requireBot(Integer botId, Integer currentUserId, boolean admin) {
        if (botId == null) {
            throw new BizException("绑定的机器人不能为空");
        }
        BotConfig bot = botConfigService.getById(botId);
        if (bot == null) {
            throw new BizException("绑定的机器人不存在");
        }
        if (!admin && !Objects.equals(bot.getCreateUserId(), currentUserId)) {
            throw new BizException(ResultCode.FORBIDDEN, "只能绑定自己创建的机器人");
        }
        return bot;
    }

    /**
     * 把该机器人已保存任务里配过的群聚合出来当候选项，key 是群 openid，value 是当时存下的群名
     */
    private Map<String, String> storedGroups(Integer botId, Integer currentUserId, boolean admin) {
        Map<String, String> groups = new LinkedHashMap<>();
        lambdaQuery()
                .eq(Task::getBotId, botId)
                .eq(!admin, Task::getCreateUserId, currentUserId)
                .orderByDesc(Task::getId)
                .last("LIMIT " + GROUP_SCAN_TASK_LIMIT)
                .list()
                .forEach(task -> JsonUtil.readTargets(task.getNotificationList())
                        .forEach(target -> {
                            String openid = target.getNotificationGroup();
                            if (StringUtils.hasText(openid)) {
                                groups.putIfAbsent(openid.trim(), target.getGroupName());
                            }
                        }));
        return groups;
    }

    private String requireName(String name) {
        return requireLength(name, NAME_MAX_LENGTH, "任务名字", true);
    }

    /**
     * enable 在库里是 NOT NULL，不接受"没填"，让前端把开关的状态明确传过来
     */
    private boolean requireEnable(Boolean enable) {
        if (enable == null) {
            throw new BizException("是否启用不能为空");
        }
        return enable;
    }

    private int requireGameType(Integer gameType) {
        if (gameType == null || gameType < 1) {
            throw new BizException("所属游戏不合法");
        }
        return gameType;
    }

    /**
     * corn 校验：先按列宽限长，再交给 Spring 的 CronExpression 解析。
     * <p>
     * Spring 只认六段式（秒 分 时 日 月 周），且不支持 Quartz 的 "?"，
     * 而页面习惯写 "0 0 2 * * ?" 这种，所以校验前把 "?" 换成 "*"，
     * 存进库里的仍是原串，将来接调度时按原样取。
     * </p>
     */
    private String requireCorn(String corn) {
        String trimmed = requireLength(corn, CORN_MAX_LENGTH, "corn 表达式", true);
        String forParse = trimmed.replace('?', '*');
        try {
            CronExpression.parse(forParse);
        } catch (IllegalArgumentException e) {
            throw new BizException("corn 表达式不合法，示例：" + CORN_EXAMPLE + "（秒 分 时 日 月 周，最长 " + CORN_MAX_LENGTH + " 个字符）");
        }
        return trimmed;
    }

    /**
     * IP / 地图这类字符串列表：必填、至少一条、逐条去空白后限长，重复项直接去掉
     */
    private List<String> requireItemList(List<String> items, String label) {
        if (items == null || items.isEmpty()) {
            throw new BizException(label + "至少填一条");
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String item : items) {
            String trimmed = item == null ? "" : item.trim();
            if (!StringUtils.hasText(trimmed)) {
                throw new BizException(label + "里有空的输入项");
            }
            if (trimmed.length() > LIST_ITEM_MAX_LENGTH) {
                throw new BizException(label + "每条不能超过 " + LIST_ITEM_MAX_LENGTH + " 个字符");
            }
            distinct.add(trimmed);
        }
        if (distinct.size() > LIST_MAX_ITEMS) {
            throw new BizException(label + "最多 " + LIST_MAX_ITEMS + " 条");
        }
        return new ArrayList<>(distinct);
    }

    /**
     * 通知配置校验：绑了机器人就得至少配一个群（机器人本身是必填的，所以这里等价于永远必填）；
     * 同一个群不允许配两条；@ 人员选填，但每条 openid 要限长。
     * <p>
     * 群 openid 只在校验非空和长度，不判断格式：QQ 给的是 32 位十六进制串，
     * 真正"这个群对不对"由页面上的校验/测试推送去问接口，比在这里猜格式靠谱。
     * </p>
     */
    private List<NotificationTarget> requireTargets(List<NotificationTarget> targets) {
        if (targets == null || targets.isEmpty()) {
            throw new BizException("至少配置一个通知群");
        }
        if (targets.size() > NOTIFICATION_MAX_GROUPS) {
            throw new BizException("通知群最多 " + NOTIFICATION_MAX_GROUPS + " 个");
        }
        Set<String> groups = new LinkedHashSet<>();
        List<NotificationTarget> cleaned = new ArrayList<>(targets.size());
        for (int i = 0; i < targets.size(); i++) {
            NotificationTarget target = targets.get(i);
            String seq = "第 " + (i + 1) + " 个通知群";
            if (target == null) {
                throw new BizException(seq + "的配置是空的");
            }
            String group = target.getNotificationGroup() == null ? "" : target.getNotificationGroup().trim();
            if (!StringUtils.hasText(group)) {
                throw new BizException(seq + "不能为空");
            }
            if (group.length() > GROUP_MAX_LENGTH) {
                throw new BizException(seq + "不能超过 " + GROUP_MAX_LENGTH + " 个字符");
            }
            if (!groups.add(group)) {
                throw new BizException(seq + "和其他项重复了，同一个群只配一条");
            }
            NotificationTarget item = new NotificationTarget();
            item.setNotificationGroup(group);
            item.setGroupName(requireOptionalLength(target.getGroupName(), GROUP_NAME_MAX_LENGTH, seq + "的群名"));
            item.setNotification(requireNotificationFlag(target.getNotification(), seq));
            item.setNotificationUser(requireUserList(target.getNotificationUser(), seq));
            item.setNotificationUserName(requireUserNames(target.getNotificationUserName(), seq));
            cleaned.add(item);
        }
        String json = JsonUtil.write(cleaned);
        if (json.length() > NOTIFICATION_JSON_MAX_LENGTH) {
            throw new BizException("通知配置整体过长，请减少群或 @ 人员数量");
        }
        return cleaned;
    }

    /**
     * 群 openid 的统一入口校验，QQ 那边路径参数直接拼它，这里先挡住空值和超长
     */
    private String requireGroupOpenid(String groupOpenid) {
        String trimmed = groupOpenid == null ? "" : groupOpenid.trim();
        if (!StringUtils.hasText(trimmed)) {
            throw new BizException("群 openid 不能为空");
        }
        if (trimmed.length() > GROUP_MAX_LENGTH) {
            throw new BizException("群 openid 不能超过 " + GROUP_MAX_LENGTH + " 个字符");
        }
        return trimmed;
    }

    /**
     * 通知全员只认 0/1，不传按 0；库里注释就是这个字段，取值别扩
     */
    private int requireNotificationFlag(Integer flag, String seq) {
        if (flag == null) {
            return 0;
        }
        if (flag != 0 && flag != 1) {
            throw new BizException(seq + "的「通知全员」只能选是或否");
        }
        return flag;
    }

    private List<String> requireUserList(List<String> users, String seq) {
        if (users == null || users.isEmpty()) {
            return new ArrayList<>();
        }
        if (users.size() > USER_MAX_ITEMS) {
            throw new BizException(seq + "的 @ 人员最多 " + USER_MAX_ITEMS + " 个");
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String user : users) {
            String trimmed = user == null ? "" : user.trim();
            if (!StringUtils.hasText(trimmed)) {
                continue;
            }
            if (trimmed.length() > GROUP_MAX_LENGTH) {
                throw new BizException(seq + "的 @ 人员 openid 过长");
            }
            distinct.add(trimmed);
        }
        return new ArrayList<>(distinct);
    }

    /**
     * 昵称快照只做长度限制：它只是回显用，缺了或数量对不上都不该挡住保存
     */
    private List<String> requireUserNames(List<String> names, String seq) {
        if (names == null || names.isEmpty()) {
            return new ArrayList<>();
        }
        if (names.size() > USER_MAX_ITEMS) {
            throw new BizException(seq + "的 @ 人员昵称最多 " + USER_MAX_ITEMS + " 个");
        }
        List<String> cleaned = new ArrayList<>(names.size());
        for (String name : names) {
            String trimmed = name == null ? "" : name.trim();
            if (!StringUtils.hasText(trimmed)) {
                continue;
            }
            cleaned.add(trimmed.length() > USER_NAME_MAX_LENGTH
                    ? trimmed.substring(0, USER_NAME_MAX_LENGTH)
                    : trimmed);
        }
        return cleaned;
    }

    private String requireText(String content) {
        String trimmed = content == null ? "" : content.trim();
        if (!StringUtils.hasText(trimmed)) {
            return DEFAULT_TEST_CONTENT;
        }
        if (trimmed.length() > LIST_ITEM_MAX_LENGTH) {
            throw new BizException("测试内容不能超过 " + LIST_ITEM_MAX_LENGTH + " 个字符");
        }
        return trimmed;
    }

    /**
     * @param required 为 true 时空值直接报错，为 false 时空值返回 null
     */
    private String requireLength(String value, int maxLength, String label, boolean required) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            if (required) {
                throw new BizException(label + "不能为空");
            }
            return null;
        }
        // 按字符数而不是字节数限制，列宽是 varchar(n) 存的就是 n 个字符
        if (trimmed.length() > maxLength) {
            throw new BizException(label + "长度不能超过 " + maxLength + " 个字符");
        }
        return trimmed;
    }

    private String requireOptionalLength(String value, int maxLength, String label) {
        return requireLength(value, maxLength, label, false);
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
