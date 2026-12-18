package cn.qiufengluoyue.vo;

import cn.qiufengluoyue.bot.QqBotRunState;
import cn.qiufengluoyue.bot.QqBotRuntime;
import cn.qiufengluoyue.po.BotConfig;
import lombok.Getter;
import lombok.ToString;

import java.time.LocalDateTime;

/**
 * 机器人实例状态出参
 * <p>
 * 名字、AppId 一律取库里最新的那条，运行对象只贡献运行期状态；
 * 和 {@link BotConfigVO} 一样，<b>这里没有 AppSecret</b>，也没有 token。
 * access_token 由 simbot 自己维护，所以 tokenExpireTime / lastRefreshTime 固定为 null，
 * 字段保留只为不破坏前端的既有结构。
 * </p>
 *
 * @author YJR
 */
@Getter
@ToString
public class BotInstanceVO {

    /**
     * 机器人 id
     */
    private final Integer botId;

    private final String name;

    private final String appId;

    /**
     * READY / NOT_READY / NOT_RUNNING，前端按这个上颜色
     */
    private final String status;

    /**
     * 中文说法，前端直接显示
     */
    private final String statusText;

    /**
     * 最近一次失败原因；就绪时为 null
     */
    private final String lastError;

    /**
     * 手上这个 token 的过期时间；simbot 托管 token，固定为 null
     */
    private final LocalDateTime tokenExpireTime;

    /**
     * 最近一次取凭证的时间；simbot 托管 token，固定为 null
     */
    private final LocalDateTime lastRefreshTime;

    /**
     * 运行对象注册进进程的时间
     */
    private final LocalDateTime registeredTime;

    public BotInstanceVO(BotConfig bot, QqBotRuntime runtime) {
        this.botId = bot.getId();
        this.name = bot.getName();
        this.appId = bot.getAppId();
        this.tokenExpireTime = null;
        this.lastRefreshTime = null;
        if (runtime == null) {
            this.status = QqBotRunState.NOT_RUNNING.getCode();
            this.statusText = QqBotRunState.NOT_RUNNING.getText();
            this.lastError = null;
            this.registeredTime = null;
            return;
        }
        this.status = runtime.getState().getCode();
        this.statusText = runtime.getState().getText();
        this.lastError = runtime.getLastError();
        this.registeredTime = runtime.getRegisteredAt();
    }
}
