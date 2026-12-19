package cn.qiufengluoyue.vo;

import cn.qiufengluoyue.po.PushFailLog;
import lombok.Getter;
import lombok.ToString;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * 推送失败日志出参
 *
 * @author YJR
 */
@Getter
@ToString
public class PushFailLogVO {

    private final Long id;
    private final Integer createUserId;
    private final String userAccount;
    private final String userName;
    private final Integer botId;
    private final String botName;
    private final Integer taskId;
    private final String taskName;
    private final String pushType;
    private final String groupOpenid;
    private final String groupName;
    private final String serverAddr;
    private final String serverName;
    private final String mapName;
    private final String errorMsg;
    private final LocalDateTime createTime;

    public PushFailLogVO(PushFailLog log,
                         String userAccount,
                         String userName,
                         String latestBotName,
                         String latestTaskName,
                         String latestGroupName) {
        this.id = log.getId();
        this.createUserId = log.getCreateUserId();
        this.userAccount = userAccount;
        this.userName = userName;
        this.botId = log.getBotId();
        this.botName = StringUtils.hasText(latestBotName) ? latestBotName : log.getBotName();
        this.taskId = log.getTaskId();
        this.taskName = StringUtils.hasText(latestTaskName) ? latestTaskName : log.getTaskName();
        this.pushType = log.getPushType();
        this.groupOpenid = log.getGroupOpenid();
        this.groupName = StringUtils.hasText(log.getGroupName()) ? log.getGroupName() : latestGroupName;
        this.serverAddr = log.getServerAddr();
        this.serverName = log.getServerName();
        this.mapName = log.getMapName();
        this.errorMsg = log.getErrorMsg();
        this.createTime = log.getCreateTime();
    }
}
