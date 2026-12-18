package cn.qiufengluoyue.vo;

import cn.qiufengluoyue.bot.QqBotRuntime;
import cn.qiufengluoyue.bot.QqBotRuntimeManager;
import lombok.Getter;
import lombok.ToString;

import java.util.List;

/**
 * QQ 网关 WebSocket 接入的整体状态出参
 * <p>
 * 前端靠它回答两类问题："这台机器人的长连接到底连上没有"（connections），
 * 以及"这次连接订阅了哪些事件"（intents / intentNames，收不到事件时先看这里）。
 * </p>
 *
 * @author YJR
 */
@Getter
@ToString
public class QqGatewayStateVO {

    /**
     * {@code qq.bot.ws.enabled} 的值；false 时一条连接都不会建，群事件也不会有
     */
    private final boolean enabled;

    /**
     * 本次连接订阅的事件位标记
     */
    private final long intents;

    /**
     * intents 翻成官方事件类型名，便于对着文档核对
     */
    private final List<String> intentNames;

    /**
     * 当前进程里已建立的连接数
     */
    private final int connectionCount;

    private final List<BotWsStateVO> connections;

    public QqGatewayStateVO(QqBotRuntimeManager manager) {
        this.enabled = manager.isWsEnabled();
        this.intents = manager.getIntents();
        this.intentNames = manager.intentNames();
        List<QqBotRuntime> snapshot = manager.snapshot().stream()
                // 状态列表按机器人 id 排一下，前端刷新前后行不会乱跳
                .sorted((first, second) -> Integer.compare(first.getBotId(), second.getBotId()))
                .toList();
        this.connectionCount = snapshot.size();
        this.connections = snapshot.stream().map(BotWsStateVO::new).toList();
    }
}
