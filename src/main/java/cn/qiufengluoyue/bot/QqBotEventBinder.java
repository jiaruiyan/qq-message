package cn.qiufengluoyue.bot;

import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.po.BotGroup;
import cn.qiufengluoyue.service.BotGroupMemberService;
import cn.qiufengluoyue.service.BotGroupService;
import cn.qiufengluoyue.vo.QqGroupVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import love.forte.simbot.component.qguild.event.QGGroupAddRobotEvent;
import love.forte.simbot.component.qguild.event.QGGroupAtMessageCreateEvent;
import love.forte.simbot.component.qguild.event.QGGroupDelRobotEvent;
import love.forte.simbot.component.qguild.event.QGGroupMemberAddEvent;
import love.forte.simbot.component.qguild.event.QGGroupMemberRemoveEvent;
import love.forte.simbot.component.qguild.event.QGGroupMsgReceiveEvent;
import love.forte.simbot.component.qguild.event.QGGroupMsgRejectEvent;
import love.forte.simbot.core.application.SimpleApplication;
import love.forte.simbot.event.BotStartedEvent;
import love.forte.simbot.event.EventListeners;
import love.forte.simbot.event.EventResult;
import love.forte.simbot.qguild.event.GroupAtMessageCreate;
import love.forte.simbot.qguild.event.GroupMemberManagementData;
import love.forte.simbot.qguild.event.GroupRobotManagementData;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 把 simbot 的 QQ 群事件接到现有的 bot_group 维护逻辑上
 * <p>
 * 每台机器人一个 Application，绑定监听时直接把 {@link QqBotRuntime} 一起带进来，
 * 所以不需要再按机器人 id 分发。事件处理里抛出的异常一律吃掉：
 * 这条事件丢了就是丢了，不能让异常打断网关的收帧循环。
 * </p>
 * <p>
 * 对应关系（2026-10 官方 api-v2 群聊事件）：
 * 入群/退群/消息开关 带 group_openid、op_member_openid、timestamp（Unix 秒）；
 * @ 机器人事件带 group_openid；成员进出事件带 group_openid，只用来触发成员数回查。
 * </p>
 *
 * @author YJR
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QqBotEventBinder {

    private static final String GROUP_ADD_ROBOT = "GROUP_ADD_ROBOT";

    private static final String GROUP_DEL_ROBOT = "GROUP_DEL_ROBOT";

    private static final String GROUP_MSG_RECEIVE = "GROUP_MSG_RECEIVE";

    private static final String GROUP_MSG_REJECT = "GROUP_MSG_REJECT";

    private static final String GROUP_AT_MESSAGE_CREATE = "GROUP_AT_MESSAGE_CREATE";

    private static final String GROUP_MEMBER_ADD = "GROUP_MEMBER_ADD";

    private static final String GROUP_MEMBER_REMOVE = "GROUP_MEMBER_REMOVE";

    /**
     * 群消息记录里出现过的群，source 列写这个值
     */
    private static final String SOURCE_MESSAGE = "MESSAGE";

    /**
     * 群名还在、并且最近同步过，就允许跳过回查
     */
    private static final long INFO_FRESH_MINUTES = 10L;

    private final BotGroupService botGroupService;

    private final BotGroupMemberService botGroupMemberService;

    /**
     * 给一个刚建好的 Application 挂上这台机器人的所有监听
     */
    public void bind(SimpleApplication application, QqBotRuntime runtime) {
        var dispatcher = application.getEventDispatcher();
        dispatcher.register(EventListeners.block(BotStartedEvent.class, (context, event) -> {
            runtime.markStarted();
            return EventResult.empty();
        }));
        dispatcher.register(EventListeners.block(QGGroupAddRobotEvent.class, (context, event) -> {
            onJoin(runtime, event);
            return EventResult.empty();
        }));
        dispatcher.register(EventListeners.block(QGGroupDelRobotEvent.class, (context, event) -> {
            onQuit(runtime, event);
            return EventResult.empty();
        }));
        dispatcher.register(EventListeners.block(QGGroupMsgReceiveEvent.class, (context, event) -> {
            onMsgSwitch(runtime, event, true);
            return EventResult.empty();
        }));
        dispatcher.register(EventListeners.block(QGGroupMsgRejectEvent.class, (context, event) -> {
            onMsgSwitch(runtime, event, false);
            return EventResult.empty();
        }));
        dispatcher.register(EventListeners.block(QGGroupAtMessageCreateEvent.class, (context, event) -> {
            onMessageSeen(runtime, event);
            return EventResult.empty();
        }));
        dispatcher.register(EventListeners.block(QGGroupMemberAddEvent.class, (context, event) -> {
            onMemberChanged(runtime, event.getSourceEventEntity(), GROUP_MEMBER_ADD, event.getId().toString());
            return EventResult.empty();
        }));
        dispatcher.register(EventListeners.block(QGGroupMemberRemoveEvent.class, (context, event) -> {
            onMemberChanged(runtime, event.getSourceEventEntity(), GROUP_MEMBER_REMOVE, event.getId().toString());
            return EventResult.empty();
        }));
    }

    private void onJoin(QqBotRuntime runtime, QGGroupAddRobotEvent event) {
        GroupRobotManagementData data = event.getSourceEventEntity();
        String groupOpenid = normalize(data.getGroupOpenid());
        String eventId = event.getId().toString();
        runtime.markEvent(GROUP_ADD_ROBOT);
        if (!StringUtils.hasText(groupOpenid)) {
            log.warn("入群事件里没有 group_openid，已丢弃。botId={}, 事件 id={}", runtime.getBotId(), eventId);
            return;
        }
        try {
            BotGroup row = botGroupService.recordJoin(runtime.getBotId(), groupOpenid,
                    normalize(data.getOpMemberOpenid()), eventTime(data.getTimestamp()), GROUP_ADD_ROBOT, eventId);
            log.info("机器人 [{}] 已入群, groupOpenid={}, 操作人={}, 事件时间={}, 事件 id={}",
                    runtime.getBotId(), groupOpenid, row == null ? null : row.getOpMemberOpenid(),
                    row == null ? null : row.getJoinTime(), eventId);
            // 事件体里只有 openid，群名得另外打一次接口拿
            syncGroupInfo(runtime, row, true);
        } catch (RuntimeException e) {
            logEventFailure(runtime, GROUP_ADD_ROBOT, groupOpenid, e);
        }
    }

    private void onQuit(QqBotRuntime runtime, QGGroupDelRobotEvent event) {
        GroupRobotManagementData data = event.getSourceEventEntity();
        String groupOpenid = normalize(data.getGroupOpenid());
        String eventId = event.getId().toString();
        runtime.markEvent(GROUP_DEL_ROBOT);
        if (!StringUtils.hasText(groupOpenid)) {
            log.warn("退群事件里没有 group_openid，已丢弃。botId={}, 事件 id={}", runtime.getBotId(), eventId);
            return;
        }
        try {
            BotGroup row = botGroupService.recordQuit(runtime.getBotId(), groupOpenid,
                    normalize(data.getOpMemberOpenid()), eventTime(data.getTimestamp()), GROUP_DEL_ROBOT, eventId);
            log.info("机器人 [{}] 已退群, groupOpenid={}, 事件时间={}", runtime.getBotId(), groupOpenid,
                    row == null ? null : row.getQuitTime());
        } catch (RuntimeException e) {
            logEventFailure(runtime, GROUP_DEL_ROBOT, groupOpenid, e);
        }
    }

    private void onMsgSwitch(QqBotRuntime runtime, QGGroupMsgReceiveEvent event, boolean receive) {
        handleMsgSwitch(runtime, event.getSourceEventEntity(), GROUP_MSG_RECEIVE, receive, event.getId().toString());
    }

    private void onMsgSwitch(QqBotRuntime runtime, QGGroupMsgRejectEvent event, boolean receive) {
        handleMsgSwitch(runtime, event.getSourceEventEntity(), GROUP_MSG_REJECT, receive, event.getId().toString());
    }

    private void handleMsgSwitch(QqBotRuntime runtime, GroupRobotManagementData data, String eventType,
                                 boolean receive, String eventId) {
        String groupOpenid = normalize(data.getGroupOpenid());
        runtime.markEvent(eventType);
        if (!StringUtils.hasText(groupOpenid)) {
            log.warn("群消息开关事件里没有 group_openid，已丢弃。botId={}, type={}", runtime.getBotId(), eventType);
            return;
        }
        try {
            BotGroup row = botGroupService.markMsgReceive(runtime.getBotId(), groupOpenid, receive,
                    normalize(data.getOpMemberOpenid()), eventType, eventId);
            log.info("机器人 [{}] 群消息接收已{}, groupOpenid={}", runtime.getBotId(), receive ? "开启" : "关闭", groupOpenid);
            // 这一类事件可能早于入群事件到达（机器人在事件接入前就在群里），所以顺带把群名补上
            syncGroupInfo(runtime, row, false);
        } catch (RuntimeException e) {
            logEventFailure(runtime, eventType, groupOpenid, e);
        }
    }

    private void onMessageSeen(QqBotRuntime runtime, QGGroupAtMessageCreateEvent event) {
        GroupAtMessageCreate source = event.getSourceEventEntity();
        GroupAtMessageCreate.Data data = source == null ? null : source.getData();
        String groupOpenid = data == null ? null : normalize(data.getGroupOpenid());
        GroupAtMessageCreate.Author author = data == null ? null : data.getAuthor();
        String memberOpenid = (author == null || author.getBot()) ? null : normalize(author.getMemberOpenid());
        String eventId = event.getId().toString();
        runtime.markEvent(GROUP_AT_MESSAGE_CREATE);
        if (!StringUtils.hasText(groupOpenid)) {
            return;
        }
        try {
            BotGroup row = botGroupService.recordSeen(runtime.getBotId(), groupOpenid, SOURCE_MESSAGE,
                    GROUP_AT_MESSAGE_CREATE, eventId);
            if (StringUtils.hasText(memberOpenid)) {
                botGroupMemberService.recordFromMessage(runtime.getBotId(), groupOpenid, memberOpenid);
            }
            if (row != null && !StringUtils.hasText(row.getGroupName())) {
                syncGroupInfo(runtime, row, false);
            }
        } catch (RuntimeException e) {
            logEventFailure(runtime, GROUP_AT_MESSAGE_CREATE, groupOpenid, e);
        }
    }

    /**
     * 群成员变动只影响成员数这一列，所以只安排一次回查，不去本地加减数字
     */
    private void onMemberChanged(QqBotRuntime runtime, GroupMemberManagementData data,
                                 String eventType, String eventId) {
        String groupOpenid = data == null ? null : normalize(data.getGroupOpenid());
        runtime.markEvent(eventType);
        if (!StringUtils.hasText(groupOpenid)) {
            return;
        }
        try {
            BotGroup row = botGroupService.findByBotAndOpenid(runtime.getBotId(), groupOpenid);
            if (row == null) {
                // 没订成员事件时收不到这里；收到了但库里没这行，说明是历史群，别用成员事件凭空建行
                log.debug("成员事件对应的群没有记录，忽略。botId={}, groupOpenid={}", runtime.getBotId(), groupOpenid);
                return;
            }
            syncGroupInfo(runtime, row, false);
        } catch (RuntimeException e) {
            logEventFailure(runtime, eventType, groupOpenid, e);
        }
    }

    /**
     * 回查群信息并把失败当成"这台机器人没这个接口权限"，只打日志
     */
    private void syncGroupInfo(QqBotRuntime runtime, BotGroup row, boolean force) {
        if (row == null) {
            return;
        }
        if (!force && infoStillFresh(row)) {
            log.debug("群信息 {} 在 {} 分钟内同步过，跳过回查", row.getGroupOpenid(), INFO_FRESH_MINUTES);
            return;
        }
        try {
            QqGroupVO info = runtime.groupInfo(row.getGroupOpenid());
            botGroupService.syncGroupInfo(row.getBotId(), row.getGroupOpenid(), info);
            log.info("群信息已回查, botId={}, groupOpenid={}, 群名={}, 成员数={}",
                    row.getBotId(), row.getGroupOpenid(), info.getGroupName(), info.getMemberCount());
        } catch (BizException e) {
            log.warn("群信息回查失败（群名先留空），botId={}, groupOpenid={}, 原因={}",
                    row.getBotId(), row.getGroupOpenid(), e.getMessage());
        }
    }

    private boolean infoStillFresh(BotGroup row) {
        if (!StringUtils.hasText(row.getGroupName()) || row.getInfoSyncTime() == null) {
            return false;
        }
        return row.getInfoSyncTime().isAfter(LocalDateTime.now().minusMinutes(INFO_FRESH_MINUTES));
    }

    private void logEventFailure(QqBotRuntime runtime, String eventType, String groupOpenid, RuntimeException e) {
        if (e instanceof BizException) {
            log.warn("群事件处理失败, botId={}, type={}, groupOpenid={}, 原因={}",
                    runtime.getBotId(), eventType, groupOpenid, e.getMessage());
            return;
        }
        log.warn("群事件处理异常, botId={}, type={}, groupOpenid={}, 异常={}",
                runtime.getBotId(), eventType, groupOpenid, e.getClass().getSimpleName(), e);
    }

    /**
     * 事件体里的 timestamp 是 Unix 秒，换成库里的 DATETIME（按系统时区，和 MySQL 侧 serverTimezone 一致）
     */
    private LocalDateTime eventTime(String timestamp) {
        if (!StringUtils.hasText(timestamp)) {
            return null;
        }
        try {
            return LocalDateTime.ofInstant(Instant.ofEpochSecond(Long.parseLong(timestamp.trim())), ZoneId.systemDefault());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String normalize(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
