package cn.qiufengluoyue.vo;

import cn.qiufengluoyue.bot.QqBotRuntime;
import lombok.Getter;
import lombok.ToString;

import java.time.LocalDateTime;

/**
 * 一台机器人的 QQ 网关连接状态出参
 * <p>
 * 只读进程内的运行对象，不查库也不碰 QQ；<b>没有 token、没有 session_id、没有任何事件正文</b>。
 * </p>
 *
 * @author YJR
 */
@Getter
@ToString
public class BotWsStateVO {

    private final Integer botId;

    private final String botName;

    /**
     * STARTING / RUNNING / FAILED / STOPPED
     */
    private final String status;

    /**
     * 中文说法，前端直接显示
     */
    private final String statusText;

    /**
     * 最近一次断开或连接失败的原因；正常连接时为 null
     */
    private final String lastError;

    /**
     * 本次会话建立（收到 READY/RESUMED）的时间
     */
    private final LocalDateTime connectedAt;

    /**
     * 最后一次收到业务事件的时间
     */
    private final LocalDateTime lastEventAt;

    /**
     * 最后一次收到的事件名
     */
    private final String lastEventType;

    /**
     * 本条连接累计收到的事件条数
     */
    private final long receivedEvents;

    public BotWsStateVO(QqBotRuntime runtime) {
        this.botId = runtime.getBotId();
        this.botName = runtime.getBotName();
        this.status = runtime.getState().name();
        this.statusText = runtime.getState().getText();
        this.lastError = runtime.getLastError();
        this.connectedAt = runtime.getConnectedAt();
        this.lastEventAt = runtime.getLastEventAt();
        this.lastEventType = runtime.getLastEventType();
        this.receivedEvents = runtime.getReceivedEvents();
    }
}
