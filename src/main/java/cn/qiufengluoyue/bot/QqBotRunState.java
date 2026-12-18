package cn.qiufengluoyue.bot;

import lombok.Getter;

/**
 * 一台机器人运行期的状态
 * <p>
 * {@code code} 是给前端判色用的旧口径（READY / NOT_READY / NOT_RUNNING），
 * 页面只对 READY 和 NOT_READY 上颜色，其余走 info；{@code text} 是直接显示的中文。
 * 进程里没有这台机器人的运行对象时用 {@link #NOT_RUNNING}。
 * </p>
 *
 * @author YJR
 */
@Getter
public enum QqBotRunState {

    /**
     * 已注册，正在连网关、等 READY
     */
    STARTING("STARTING", "启动中"),

    /**
     * 网关已就绪（或只开 REST 时 API 客户端已起），可以正常用
     */
    RUNNING("READY", "就绪"),

    /**
     * 启动或运行中出错，原因在 lastError
     */
    FAILED("NOT_READY", "未就绪"),

    /**
     * 配置被删、凭证被换，运行对象已主动停掉
     */
    STOPPED("STOPPED", "已停止"),

    /**
     * 库里有配置，进程内还没有运行对象
     */
    NOT_RUNNING("NOT_RUNNING", "未启动");

    private final String code;

    private final String text;

    QqBotRunState(String code, String text) {
        this.code = code;
        this.text = text;
    }
}
