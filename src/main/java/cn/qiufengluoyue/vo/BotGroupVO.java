package cn.qiufengluoyue.vo;

import cn.qiufengluoyue.po.BotGroup;
import lombok.Getter;
import lombok.ToString;

import java.time.LocalDateTime;

/**
 * 机器人所在群出参
 * <p>
 * 群名和成员数是回查 QQ 群信息接口得到的<b>快照</b>，接口没有权限时是 null，前端显示"群名未同步"；
 * {@code infoSyncTime} 用来判断这个快照多久没更新了。
 * </p>
 *
 * @author YJR
 */
@Getter
@ToString
public class BotGroupVO {

    private final Integer id;

    private final Integer botId;

    /**
     * 机器人名字，服务层按 botId 批量反查 bot_config 得到；机器人被删掉后为 null
     */
    private final String botName;

    private final String groupOpenid;

    private final String groupName;

    private final Integer memberCount;

    /**
     * true-在群 false-已退群
     */
    private final Boolean status;

    /**
     * 中文说法，前端直接显示
     */
    private final String statusText;

    private final LocalDateTime joinTime;

    private final LocalDateTime quitTime;

    private final String opMemberOpenid;

    /**
     * 群消息接收开关：true-开启 false-关闭 null-未知
     */
    private final Boolean msgReceive;

    /**
     * 这行怎么来的：EVENT / MESSAGE / REFRESH
     */
    private final String source;

    private final LocalDateTime infoSyncTime;

    private final String lastEventType;

    private final LocalDateTime createTime;

    private final LocalDateTime updateTime;

    public BotGroupVO(BotGroup group, String botName) {
        this.id = group.getId();
        this.botId = group.getBotId();
        this.botName = botName;
        this.groupOpenid = group.getGroupOpenid();
        this.groupName = group.getGroupName();
        this.memberCount = group.getMemberCount();
        this.status = group.getStatus();
        this.statusText = Boolean.TRUE.equals(group.getStatus()) ? "在群" : "已退群";
        this.joinTime = group.getJoinTime();
        this.quitTime = group.getQuitTime();
        this.opMemberOpenid = group.getOpMemberOpenid();
        this.msgReceive = group.getMsgReceive();
        this.source = group.getSource();
        this.infoSyncTime = group.getInfoSyncTime();
        this.lastEventType = group.getLastEventType();
        this.createTime = group.getCreateTime();
        this.updateTime = group.getUpdateTime();
    }
}
