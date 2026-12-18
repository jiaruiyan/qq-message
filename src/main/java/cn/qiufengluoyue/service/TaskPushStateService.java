package cn.qiufengluoyue.service;

import cn.qiufengluoyue.po.TaskPushState;
import com.baomidou.mybatisplus.spring.service.IService;

import java.util.Collection;

/**
 * <p>
 * 任务推送去重状态 服务类
 * </p>
 *
 * @author 索尔
 */
public interface TaskPushStateService extends IService<TaskPushState> {

    /**
     * 判断本次轮询对指定群是否需要执行推送（按 {@code (task_id, server_addr, group_openid)} 查询 {@code last_map}）。
     * <p>
     * 规则：
     * 1. 若 {@code currentMap} 与 {@code last_map} 相同，返回 {@code false}（不重复推送）；
     * 2. 若 {@code currentMap} 不在 {@code targetMaps} 中，仅更新 {@code last_map}（标记服务器已切走，
     * 以便后续切回目标图时能再次推送）并返回 {@code false}；
     * 3. 若命中 {@code targetMaps} 且与 {@code last_map} 不同，返回 {@code true}，
     * <b>此时不写库</b>，等该群实际推送成功后再调用 {@link #recordPushed} 落库。
     * </p>
     */
    boolean shouldPush(Integer taskId, String serverAddr, String groupOpenid,
                       String currentMap, Collection<String> targetMaps);

    /**
     * 某群推送成功后记录本次已推送的地图与时间（该群推送失败时不要调用，以便下次轮询仅重试失败的群）
     */
    void recordPushed(Integer taskId, String serverAddr, String groupOpenid, String pushedMap);

    /**
     * 清理指定任务的推送状态（如任务被删除时）
     */
    void clearByTaskId(Integer taskId);
}
