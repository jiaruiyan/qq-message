package cn.qiufengluoyue.service.impl;

import cn.qiufengluoyue.mapper.TaskPushStateMapper;
import cn.qiufengluoyue.po.TaskPushState;
import cn.qiufengluoyue.service.TaskPushStateService;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Locale;

/**
 * <p>
 * 任务推送去重状态 服务实现类
 * </p>
 *
 * @author 索尔
 */
@Service
public class TaskPushStateServiceImpl extends ServiceImpl<TaskPushStateMapper, TaskPushState>
        implements TaskPushStateService {

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean shouldPush(Integer taskId, String serverAddr, String groupOpenid,
                              String currentMap, Collection<String> targetMaps) {
        if (taskId == null || !StringUtils.hasText(serverAddr)
                || !StringUtils.hasText(groupOpenid) || !StringUtils.hasText(currentMap)) {
            return false;
        }
        String normalizedAddr = serverAddr.trim();
        String normalizedGroup = groupOpenid.trim();
        String normalizedMap = currentMap.trim();

        TaskPushState state = findState(taskId, normalizedAddr, normalizedGroup);
        if (state != null && normalizedMap.equalsIgnoreCase(state.getLastMap())) {
            return false;
        }

        if (matchesTarget(normalizedMap, targetMaps)) {
            // 命中目标图且发生了切图：先返回 true，等该群实际推送成功后再由 recordPushed 写库
            return true;
        }

        // 未命中目标图：记录服务器已切到其他地图（last_map），确保切回目标图时能再次触发推送
        upsertLastMap(state, taskId, normalizedAddr, normalizedGroup, normalizedMap, false);
        return false;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void recordPushed(Integer taskId, String serverAddr, String groupOpenid, String pushedMap) {
        if (taskId == null || !StringUtils.hasText(serverAddr)
                || !StringUtils.hasText(groupOpenid) || !StringUtils.hasText(pushedMap)) {
            return;
        }
        String normalizedAddr = serverAddr.trim();
        String normalizedGroup = groupOpenid.trim();
        String normalizedMap = pushedMap.trim();
        TaskPushState state = findState(taskId, normalizedAddr, normalizedGroup);
        upsertLastMap(state, taskId, normalizedAddr, normalizedGroup, normalizedMap, true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void recordSkipOnCurrentMap(Integer taskId, String serverAddr, String groupOpenid, String currentMap) {
        if (taskId == null || !StringUtils.hasText(serverAddr)
                || !StringUtils.hasText(groupOpenid) || !StringUtils.hasText(currentMap)) {
            return;
        }
        String normalizedAddr = serverAddr.trim();
        String normalizedGroup = groupOpenid.trim();
        String normalizedMap = currentMap.trim();
        TaskPushState state = findState(taskId, normalizedAddr, normalizedGroup);
        upsertLastMap(state, taskId, normalizedAddr, normalizedGroup, normalizedMap, false);
    }

    @Override
    public void clearByTaskId(Integer taskId) {
        if (taskId == null) {
            return;
        }
        lambdaUpdate()
                .eq(TaskPushState::getTaskId, taskId)
                .remove();
    }

    private TaskPushState findState(Integer taskId, String normalizedAddr, String normalizedGroup) {
        return lambdaQuery()
                .eq(TaskPushState::getTaskId, taskId)
                .eq(TaskPushState::getServerAddr, normalizedAddr)
                .eq(TaskPushState::getGroupOpenid, normalizedGroup)
                .one();
    }

    private void upsertLastMap(TaskPushState existing, Integer taskId, String normalizedAddr,
                               String normalizedGroup, String normalizedMap, boolean pushed) {
        LocalDateTime now = LocalDateTime.now();
        if (existing == null) {
            TaskPushState created = new TaskPushState()
                    .setTaskId(taskId)
                    .setServerAddr(normalizedAddr)
                    .setGroupOpenid(normalizedGroup)
                    .setLastMap(normalizedMap)
                    .setLastPushMap(pushed ? normalizedMap : null)
                    .setLastPushTime(pushed ? now : null)
                    .setUpdateTime(now);
            save(created);
            return;
        }

        lambdaUpdate()
                .set(TaskPushState::getLastMap, normalizedMap)
                .set(pushed, TaskPushState::getLastPushMap, normalizedMap)
                .set(pushed, TaskPushState::getLastPushTime, now)
                .set(TaskPushState::getUpdateTime, now)
                .eq(TaskPushState::getId, existing.getId())
                .update();
    }

    private boolean matchesTarget(String currentMap, Collection<String> targetMaps) {
        if (targetMaps == null || targetMaps.isEmpty()) {
            return false;
        }
        String lower = currentMap.toLowerCase(Locale.ROOT);
        for (String target : targetMaps) {
            if (StringUtils.hasText(target) && target.trim().toLowerCase(Locale.ROOT).equals(lower)) {
                return true;
            }
        }
        return false;
    }
}
