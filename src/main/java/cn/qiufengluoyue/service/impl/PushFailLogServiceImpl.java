package cn.qiufengluoyue.service.impl;

import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.common.ResultCode;
import cn.qiufengluoyue.dto.NotificationTarget;
import cn.qiufengluoyue.mapper.BotConfigMapper;
import cn.qiufengluoyue.mapper.BotGroupMapper;
import cn.qiufengluoyue.mapper.PushFailLogMapper;
import cn.qiufengluoyue.mapper.TaskMapper;
import cn.qiufengluoyue.mapper.UserMapper;
import cn.qiufengluoyue.po.BotConfig;
import cn.qiufengluoyue.po.BotGroup;
import cn.qiufengluoyue.po.PushFailLog;
import cn.qiufengluoyue.po.Task;
import cn.qiufengluoyue.po.User;
import cn.qiufengluoyue.service.PushFailLogService;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.PushFailLogOptionsVO;
import cn.qiufengluoyue.vo.PushFailLogVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 推送失败日志 服务实现类
 *
 * @author YJR
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PushFailLogServiceImpl extends ServiceImpl<PushFailLogMapper, PushFailLog> implements PushFailLogService {

    private static final long MAX_PAGE_SIZE = 100L;
    private static final long DEFAULT_PAGE_SIZE = 10L;

    private static final int BOT_NAME_MAX = 100;
    private static final int TASK_NAME_MAX = 200;
    private static final int GROUP_OPENID_MAX = 64;
    private static final int GROUP_NAME_MAX = 100;
    private static final int SERVER_ADDR_MAX = 200;
    private static final int SERVER_NAME_MAX = 200;
    private static final int MAP_NAME_MAX = 100;
    private static final int ERROR_MSG_MAX = 4000;

    private final UserMapper userMapper;
    private final BotConfigMapper botConfigMapper;
    private final TaskMapper taskMapper;
    private final BotGroupMapper botGroupMapper;

    @Override
    public void recordTaskFail(Task task,
                               String botName,
                               NotificationTarget target,
                               String serverAddr,
                               String serverName,
                               String mapName,
                               String errorMsg) {
        if (task == null || task.getCreateUserId() == null || task.getBotId() == null || target == null) {
            return;
        }
        String groupOpenid = trimAndCap(target.getNotificationGroup(), GROUP_OPENID_MAX);
        if (!StringUtils.hasText(groupOpenid)) {
            return;
        }
        try {
            String groupName = resolveGroupNameSnapshot(task.getBotId(), groupOpenid, target.getGroupName());
            PushFailLog entity = new PushFailLog()
                    .setCreateUserId(task.getCreateUserId())
                    .setBotId(task.getBotId())
                    .setBotName(trimAndCap(botName, BOT_NAME_MAX))
                    .setTaskId(task.getId())
                    .setTaskName(trimAndCap(task.getName(), TASK_NAME_MAX))
                    .setPushType(PushFailLog.TYPE_TASK)
                    .setGroupOpenid(groupOpenid)
                    .setGroupName(trimAndCap(groupName, GROUP_NAME_MAX))
                    .setServerAddr(trimAndCap(serverAddr, SERVER_ADDR_MAX))
                    .setServerName(trimAndCap(serverName, SERVER_NAME_MAX))
                    .setMapName(trimAndCap(mapName, MAP_NAME_MAX))
                    .setErrorMsg(normalizeErrorMsg(errorMsg))
                    .setCreateTime(LocalDateTime.now());
            save(entity);
        } catch (RuntimeException e) {
            log.warn("写入定时任务推送失败日志异常: taskId={}, groupOpenid={}, err={}",
                    task.getId(), groupOpenid, e.getMessage());
        }
    }

    @Override
    public void recordTestFail(Integer createUserId,
                               BotConfig bot,
                               Task task,
                               NotificationTarget target,
                               String errorMsg) {
        if (createUserId == null || bot == null || bot.getId() == null || target == null) {
            return;
        }
        String groupOpenid = trimAndCap(target.getNotificationGroup(), GROUP_OPENID_MAX);
        if (!StringUtils.hasText(groupOpenid)) {
            return;
        }
        try {
            Integer ownerId = (task != null && task.getCreateUserId() != null) ? task.getCreateUserId() : createUserId;
            String groupName = resolveGroupNameSnapshot(bot.getId(), groupOpenid, target.getGroupName());
            PushFailLog entity = new PushFailLog()
                    .setCreateUserId(ownerId)
                    .setBotId(bot.getId())
                    .setBotName(trimAndCap(bot.getName(), BOT_NAME_MAX))
                    .setTaskId(task == null ? null : task.getId())
                    .setTaskName(task == null ? null : trimAndCap(task.getName(), TASK_NAME_MAX))
                    .setPushType(PushFailLog.TYPE_TEST)
                    .setGroupOpenid(groupOpenid)
                    .setGroupName(trimAndCap(groupName, GROUP_NAME_MAX))
                    .setErrorMsg(normalizeErrorMsg(errorMsg))
                    .setCreateTime(LocalDateTime.now());
            save(entity);
        } catch (RuntimeException e) {
            log.warn("写入测试推送失败日志异常: botId={}, groupOpenid={}, err={}",
                    bot.getId(), groupOpenid, e.getMessage());
        }
    }

    @Override
    public PageResult<PushFailLogVO> pageQuery(Integer userId,
                                               Integer botId,
                                               Integer taskId,
                                               String pushType,
                                               String keyword,
                                               long current,
                                               long size,
                                               Integer currentUserId,
                                               boolean admin) {
        long pageCurrent = Math.max(current, 1L);
        long pageSize = size < 1L ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);

        LambdaQueryWrapper<PushFailLog> wrapper = buildFilterWrapper(
                userId, botId, taskId, pushType, keyword, currentUserId, admin);
        wrapper.orderByDesc(PushFailLog::getId);

        Page<PushFailLog> page = page(new Page<>(pageCurrent, pageSize), wrapper);
        List<PushFailLog> records = page.getRecords();
        if (records.isEmpty()) {
            return PageResult.of(page.convert(item -> new PushFailLogVO(item, null, null, null, null, null)));
        }

        Map<Integer, User> userMap = admin
                ? loadUsers(records.stream().map(PushFailLog::getCreateUserId).filter(Objects::nonNull).distinct().toList())
                : Collections.emptyMap();
        Map<Integer, String> botNameMap = loadBotNames(
                records.stream().map(PushFailLog::getBotId).filter(Objects::nonNull).distinct().toList());
        Map<Integer, String> taskNameMap = loadTaskNames(
                records.stream().map(PushFailLog::getTaskId).filter(Objects::nonNull).distinct().toList());
        Map<String, String> groupNameMap = loadMissingGroupNames(records);

        return PageResult.of(page.convert(item -> {
            User owner = userMap.get(item.getCreateUserId());
            String groupKey = item.getBotId() + ":" + item.getGroupOpenid();
            return new PushFailLogVO(
                    item,
                    owner == null ? null : owner.getAccount(),
                    owner == null ? null : owner.getName(),
                    botNameMap.get(item.getBotId()),
                    item.getTaskId() == null ? null : taskNameMap.get(item.getTaskId()),
                    groupNameMap.get(groupKey)
            );
        }));
    }

    @Override
    public PushFailLogOptionsVO filterOptions(Integer currentUserId, boolean admin) {
        List<PushFailLogOptionsVO.UserOption> userOptions = admin
                ? userMapper.selectList(Wrappers.lambdaQuery(User.class)
                        .select(User::getId, User::getAccount, User::getName)
                        .orderByAsc(User::getId))
                .stream()
                .map(u -> new PushFailLogOptionsVO.UserOption(u.getId(), u.getAccount(), u.getName()))
                .toList()
                : Collections.emptyList();

        List<PushFailLogOptionsVO.BotOption> botOptions = buildBotOptions(currentUserId, admin);
        List<PushFailLogOptionsVO.TaskOption> taskOptions = buildTaskOptions(currentUserId, admin);
        return new PushFailLogOptionsVO(userOptions, botOptions, taskOptions);
    }

    @Override
    public void remove(Long id, Integer currentUserId, boolean admin) {
        if (id == null) {
            throw new BizException("缺少日志 id");
        }
        PushFailLog exists = getById(id);
        if (exists == null) {
            throw new BizException("日志记录不存在");
        }
        if (!admin && !Objects.equals(exists.getCreateUserId(), currentUserId)) {
            throw new BizException(ResultCode.FORBIDDEN, "只能删除自己名下的推送失败日志");
        }
        removeById(id);
    }

    @Override
    public int clear(Integer userId,
                     Integer botId,
                     Integer taskId,
                     String pushType,
                     String keyword,
                     Integer currentUserId,
                     boolean admin) {
        LambdaQueryWrapper<PushFailLog> wrapper = buildFilterWrapper(
                userId, botId, taskId, pushType, keyword, currentUserId, admin);
        return getBaseMapper().delete(wrapper);
    }

    private LambdaQueryWrapper<PushFailLog> buildFilterWrapper(Integer userId,
                                                               Integer botId,
                                                               Integer taskId,
                                                               String pushType,
                                                               String keyword,
                                                               Integer currentUserId,
                                                               boolean admin) {
        String normalizedType = StringUtils.hasText(pushType) ? pushType.trim().toUpperCase(Locale.ROOT) : null;
        String kw = StringUtils.hasText(keyword) ? keyword.trim() : null;

        LambdaQueryWrapper<PushFailLog> wrapper = Wrappers.lambdaQuery(PushFailLog.class);
        if (!admin) {
            wrapper.eq(PushFailLog::getCreateUserId, currentUserId);
        } else if (userId != null) {
            wrapper.eq(PushFailLog::getCreateUserId, userId);
        }
        wrapper.eq(botId != null, PushFailLog::getBotId, botId)
                .eq(taskId != null, PushFailLog::getTaskId, taskId)
                .eq(normalizedType != null, PushFailLog::getPushType, normalizedType);

        if (kw != null) {
            wrapper.and(w -> w.like(PushFailLog::getErrorMsg, kw)
                    .or().like(PushFailLog::getGroupName, kw)
                    .or().like(PushFailLog::getGroupOpenid, kw)
                    .or().like(PushFailLog::getServerAddr, kw)
                    .or().like(PushFailLog::getServerName, kw)
                    .or().like(PushFailLog::getMapName, kw)
                    .or().like(PushFailLog::getTaskName, kw)
                    .or().like(PushFailLog::getBotName, kw));
        }
        return wrapper;
    }

    private List<PushFailLogOptionsVO.BotOption> buildBotOptions(Integer currentUserId, boolean admin) {
        List<BotConfig> activeBots = botConfigMapper.selectList(Wrappers.lambdaQuery(BotConfig.class)
                .select(BotConfig::getId, BotConfig::getName, BotConfig::getAppId, BotConfig::getCreateUserId)
                .eq(!admin, BotConfig::getCreateUserId, currentUserId)
                .orderByDesc(BotConfig::getId));

        List<PushFailLogOptionsVO.BotOption> options = new ArrayList<>(activeBots.size());
        Set<Integer> seenIds = new HashSet<>();
        for (BotConfig bot : activeBots) {
            if (bot.getId() != null && seenIds.add(bot.getId())) {
                options.add(new PushFailLogOptionsVO.BotOption(
                        bot.getId(), bot.getName(), bot.getAppId(), bot.getCreateUserId(), false));
            }
        }

        // 补充已被逻辑删除但在失败日志里仍有历史记录的机器人，确保历史日志依然可按机器人筛选
        List<PushFailLog> loggedBots = getBaseMapper().selectList(Wrappers.lambdaQuery(PushFailLog.class)
                .select(PushFailLog::getBotId, PushFailLog::getBotName, PushFailLog::getCreateUserId)
                .eq(!admin, PushFailLog::getCreateUserId, currentUserId)
                .groupBy(PushFailLog::getBotId, PushFailLog::getBotName, PushFailLog::getCreateUserId));
        for (PushFailLog row : loggedBots) {
            if (row.getBotId() != null && seenIds.add(row.getBotId())) {
                String fallbackName = StringUtils.hasText(row.getBotName())
                        ? row.getBotName()
                        : "#" + row.getBotId();
                options.add(new PushFailLogOptionsVO.BotOption(
                        row.getBotId(), fallbackName, null, row.getCreateUserId(), true));
            }
        }
        return options;
    }

    private List<PushFailLogOptionsVO.TaskOption> buildTaskOptions(Integer currentUserId, boolean admin) {
        List<Task> activeTasks = taskMapper.selectList(Wrappers.lambdaQuery(Task.class)
                .select(Task::getId, Task::getName, Task::getBotId, Task::getCreateUserId)
                .eq(!admin, Task::getCreateUserId, currentUserId)
                .orderByDesc(Task::getId));

        List<PushFailLogOptionsVO.TaskOption> options = new ArrayList<>(activeTasks.size());
        Set<Integer> seenIds = new HashSet<>();
        for (Task task : activeTasks) {
            if (task.getId() != null && seenIds.add(task.getId())) {
                options.add(new PushFailLogOptionsVO.TaskOption(
                        task.getId(), task.getName(), task.getBotId(), task.getCreateUserId(), false));
            }
        }

        // 补充已被逻辑删除但在失败日志里仍有历史记录的任务
        List<PushFailLog> loggedTasks = getBaseMapper().selectList(Wrappers.lambdaQuery(PushFailLog.class)
                .select(PushFailLog::getTaskId, PushFailLog::getTaskName, PushFailLog::getBotId, PushFailLog::getCreateUserId)
                .isNotNull(PushFailLog::getTaskId)
                .eq(!admin, PushFailLog::getCreateUserId, currentUserId)
                .groupBy(PushFailLog::getTaskId, PushFailLog::getTaskName, PushFailLog::getBotId, PushFailLog::getCreateUserId));
        for (PushFailLog row : loggedTasks) {
            if (row.getTaskId() != null && seenIds.add(row.getTaskId())) {
                String fallbackName = StringUtils.hasText(row.getTaskName())
                        ? row.getTaskName()
                        : "#" + row.getTaskId();
                options.add(new PushFailLogOptionsVO.TaskOption(
                        row.getTaskId(), fallbackName, row.getBotId(), row.getCreateUserId(), true));
            }
        }
        return options;
    }

    private Map<Integer, User> loadUsers(List<Integer> userIds) {
        if (userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return userMapper.selectList(Wrappers.lambdaQuery(User.class)
                        .select(User::getId, User::getAccount, User::getName)
                        .in(User::getId, userIds))
                .stream()
                .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));
    }

    private Map<Integer, String> loadBotNames(List<Integer> botIds) {
        if (botIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return botConfigMapper.selectList(Wrappers.lambdaQuery(BotConfig.class)
                        .select(BotConfig::getId, BotConfig::getName)
                        .in(BotConfig::getId, botIds))
                .stream()
                .filter(b -> StringUtils.hasText(b.getName()))
                .collect(Collectors.toMap(BotConfig::getId, BotConfig::getName, (a, b) -> a));
    }

    private Map<Integer, String> loadTaskNames(List<Integer> taskIds) {
        if (taskIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return taskMapper.selectList(Wrappers.lambdaQuery(Task.class)
                        .select(Task::getId, Task::getName)
                        .in(Task::getId, taskIds))
                .stream()
                .filter(t -> StringUtils.hasText(t.getName()))
                .collect(Collectors.toMap(Task::getId, Task::getName, (a, b) -> a));
    }

    private Map<String, String> loadMissingGroupNames(List<PushFailLog> records) {
        Set<Integer> botIds = new HashSet<>();
        Set<String> groupOpenids = new HashSet<>();
        for (PushFailLog row : records) {
            if (!StringUtils.hasText(row.getGroupName())
                    && row.getBotId() != null
                    && StringUtils.hasText(row.getGroupOpenid())) {
                botIds.add(row.getBotId());
                groupOpenids.add(row.getGroupOpenid());
            }
        }
        if (botIds.isEmpty() || groupOpenids.isEmpty()) {
            return Collections.emptyMap();
        }
        List<BotGroup> groups = botGroupMapper.selectList(Wrappers.lambdaQuery(BotGroup.class)
                .select(BotGroup::getBotId, BotGroup::getGroupOpenid, BotGroup::getGroupName)
                .in(BotGroup::getBotId, botIds)
                .in(BotGroup::getGroupOpenid, groupOpenids));
        Map<String, String> map = new HashMap<>();
        for (BotGroup g : groups) {
            if (StringUtils.hasText(g.getGroupName())) {
                map.putIfAbsent(g.getBotId() + ":" + g.getGroupOpenid(), g.getGroupName());
            }
        }
        return map;
    }

    private String resolveGroupNameSnapshot(Integer botId, String groupOpenid, String targetGroupName) {
        if (StringUtils.hasText(targetGroupName)) {
            return targetGroupName.trim();
        }
        if (botId == null || !StringUtils.hasText(groupOpenid)) {
            return null;
        }
        BotGroup botGroup = botGroupMapper.selectOne(Wrappers.lambdaQuery(BotGroup.class)
                .select(BotGroup::getGroupName)
                .eq(BotGroup::getBotId, botId)
                .eq(BotGroup::getGroupOpenid, groupOpenid)
                .last("LIMIT 1"));
        return botGroup != null && StringUtils.hasText(botGroup.getGroupName())
                ? botGroup.getGroupName().trim()
                : null;
    }

    private static String normalizeErrorMsg(String errorMsg) {
        if (!StringUtils.hasText(errorMsg)) {
            return "推送失败（未返回详细错误信息）";
        }
        return trimAndCap(errorMsg, ERROR_MSG_MAX);
    }

    private static String trimAndCap(String value, int maxLen) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }

    /**
     * 每天凌晨 3 点自动清理超过 30 天的历史推送失败日志，防止表无限增长
     */
    @Scheduled(cron = "0 0 3 * * ?")
    public void cleanupExpiredLogs() {
        try {
            LocalDateTime cutoff = LocalDateTime.now().minusDays(30);
            int deleted = baseMapper.delete(Wrappers.lambdaQuery(PushFailLog.class)
                    .lt(PushFailLog::getCreateTime, cutoff));
            if (deleted > 0) {
                log.info("已自动清理 {} 条超过 30 天的推送失败日志", deleted);
            }
        } catch (RuntimeException e) {
            log.warn("自动清理推送失败日志异常: {}", e.getMessage());
        }
    }
}
