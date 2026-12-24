package cn.qiufengluoyue.vo;

import cn.qiufengluoyue.dto.NotificationTarget;
import cn.qiufengluoyue.dto.ServerTarget;
import cn.qiufengluoyue.po.Task;
import cn.qiufengluoyue.util.JsonUtil;
import lombok.Getter;
import lombok.ToString;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/**
 * 定时任务出参：不带逻辑删除标记等内部字段
 * <p>
 * {@code botName} 不在 task 表里，是服务层按 {@code botId} 反查 bot_config 补上的，
 * 只取名字这一列（AppSecret 依旧不外泄）；机器人被删掉时这里是 null，前端显示占位符。
 * </p>
 * <p>
 * 三个列表列在库里是 JSON 字符串，出参统一还原成结构化对象，页面拿到就能直接渲染。
 * </p>
 *
 * @author YJR
 */
@Getter
@ToString
public class TaskVO {

    /**
     * 任务 id
     */
    private final Integer id;

    /**
     * 任务名字
     */
    private final String name;

    /**
     * 是否启用
     */
    private final Boolean enable;

    /**
     * 定时执行表达式
     */
    private final String corn;

    /**
     * 所属游戏，cs2 对应 1
     */
    private final Integer gameType;

    /**
     * 需要查询的服务器地址及查询策略列表
     */
    private final List<ServerTarget> serverIpList;

    /**
     * 绑定的服务器组 id 列表
     */
    private final List<Integer> serverGroupIdList;

    /**
     * 绑定的服务器组名称列表（仅用于列表展示）
     */
    private final List<String> serverGroupNameList;

    /**
     * 需要查询的地图名列表
     */
    private final List<String> mapNameList;

    /**
     * 通知配置，一个群一项
     */
    private final List<NotificationTarget> notificationList;

    /**
     * 绑定的机器人 id
     */
    private final Integer botId;

    /**
     * 绑定的机器人名字，机器人已删除时为 null
     */
    private final String botName;

    /**
     * 创建人员 id
     */
    private final Integer createUserId;

    /**
     * 创建时间
     */
    private final LocalDateTime createTime;

    private final LocalDateTime lastRunTime;

    private final String lastRunStatus;

    private final String lastRunMsg;

    public TaskVO(Task task, String botName) {
        this(task, botName, Collections.emptyList());
    }

    public TaskVO(Task task, String botName, List<String> serverGroupNameList) {
        this.id = task.getId();
        this.name = task.getName();
        this.enable = task.getEnable();
        this.corn = task.getCorn();
        this.gameType = task.getGameType();
        this.serverIpList = JsonUtil.readServerTargets(task.getServerIpList());
        this.serverGroupIdList = JsonUtil.readIntList(task.getServerGroupIdList());
        this.serverGroupNameList = serverGroupNameList == null ? Collections.emptyList() : serverGroupNameList;
        this.mapNameList = JsonUtil.readStringList(task.getMapNameList());
        this.notificationList = JsonUtil.readTargets(task.getNotificationList());
        this.botId = task.getBotId();
        this.botName = botName;
        this.createUserId = task.getCreateUserId();
        this.createTime = task.getCreateTime();
        this.lastRunTime = task.getLastRunTime();
        this.lastRunStatus = task.getLastRunStatus();
        this.lastRunMsg = task.getLastRunMsg();
    }
}
