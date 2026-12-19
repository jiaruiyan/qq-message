package cn.qiufengluoyue.bot;

import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.util.JsonUtil;
import cn.qiufengluoyue.vo.QqGroupVO;
import cn.qiufengluoyue.vo.QqMemberVO;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import io.ktor.http.URLBuilder;
import kotlin.jvm.internal.StringCompanionObject;
import kotlinx.serialization.DeserializationStrategy;
import kotlinx.serialization.builtins.BuiltinSerializersKt;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import love.forte.simbot.application.Applications;
import love.forte.simbot.common.id.StringID;
import love.forte.simbot.component.qguild.QQGuildBotManagerUsageKt;
import love.forte.simbot.component.qguild.QQGuildComponent;
import love.forte.simbot.component.qguild.bot.QQGuildBotManager;
import love.forte.simbot.component.qguild.bot.QGBot;
import love.forte.simbot.component.qguild.message.QGMedia;
import love.forte.simbot.core.application.Simple;
import love.forte.simbot.core.application.SimpleApplication;
import love.forte.simbot.qguild.ErrInfo;
import love.forte.simbot.qguild.QQGuildApiException;
import love.forte.simbot.qguild.api.GetQQGuildApi;
import love.forte.simbot.qguild.api.message.GroupAndC2CSendBody;
import love.forte.simbot.qguild.api.message.group.GroupMessageSendApi;
import love.forte.simbot.qguild.api.message.group.GroupMessageSendResult;
import love.forte.simbot.qguild.event.Shard;
import love.forte.simbot.qguild.model.Message;
import love.forte.simbot.qguild.model.group.GroupInfo;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 一台机器人对应的运行对象
 * <p>
 * simbot 的 {@link QQGuildBotManager} 没有「注销」能力，同一个 manager 里重复注册同一个 AppId
 * 会留下互相打架的旧 bot，所以这里<b>一台机器人起一个 {@link SimpleApplication}</b>：
 * 删除配置、换凭证时直接把整个 Application 取消，运行期状态也就跟着没了。
 * </p>
 * <p>
 * QQ 的 access_token 由 simbot 自己维护，页面不再展示过期时间；
 * 群信息、群成员、发消息都从这里转一手，上层只认机器人 id。
 * </p>
 *
 * @author YJR
 */
@Slf4j
public class QqBotRuntime {

    /**
     * 群成员接口单页最多 30 条，翻页上限防 next_cursor 异常时死循环
     */
    private static final int MEMBER_MAX_PAGES = 20;

    private static final Pattern ERR_CODE_PATTERN = Pattern.compile("code=(\\d+)");

    @Getter
    private final Integer botId;

    @Getter
    private final String appId;

    /**
     * AppSecret 只在这里的内存里留一份，不出现在任何出参和日志里
     */
    private final String appSecret;

    @Getter
    private volatile String botName;

    @Getter
    private volatile QqBotRunState state = QqBotRunState.STARTING;

    @Getter
    private volatile String lastError;

    /**
     * 运行对象的创建时间，页面上显示成"实例建于"
     */
    @Getter
    private final LocalDateTime registeredAt = LocalDateTime.now();

    @Getter
    private volatile LocalDateTime connectedAt;

    @Getter
    private volatile LocalDateTime lastEventAt;

    @Getter
    private volatile String lastEventType;

    private final AtomicLong receivedEvents = new AtomicLong();

    private volatile SimpleApplication application;

    private volatile QGBot bot;

    private volatile boolean stopping;

    /**
     * 启动结果信号：进入 READY、失败、被停止时完成；等待方用它替代轮询
     */
    private final CompletableFuture<Void> settled = new CompletableFuture<>();

    public QqBotRuntime(Integer botId, String botName, String appId, String appSecret) {
        this.botId = botId;
        this.botName = botName;
        this.appId = appId;
        this.appSecret = appSecret;
    }

    /**
     * 凭证是否和库里最新的一致；一致时只改名字，不重建 Application
     */
    public boolean sameCredential(String appId, String appSecret) {
        return Objects.equals(this.appId, appId) && Objects.equals(this.appSecret, appSecret);
    }

    /**
     * 只改了名字/备注时跟上最新名字，运行对象和连接都不动
     */
    public void updateName(String botName) {
        if (botName != null) {
            this.botName = botName;
        }
    }

    /**
     * 建 Application、注册 bot、挂事件监听，然后异步启动
     * <p>
     * 启动（连网关、取 token）放在后台跑：QQ 不通时不能把保存配置的请求卡住。
     * 启动结果靠 {@link love.forte.simbot.event.BotStartedEvent} 回填，失败则由 startAsync 的回调记录原因。
     * </p>
     */
    public void start(QqBotEventBinder eventBinder, boolean wsEnabled, int intents, long timeoutMs) {
        SimpleApplication app = Applications.launchApplicationBlocking(Simple.INSTANCE, configurer -> {
            configurer.install(QQGuildComponent.Factory);
            configurer.install(QQGuildBotManager.Factory);
        });
        // 先记下来：后面注册 bot 失败时管理器也能把 Application 关掉，不留后台协程
        this.application = app;
        QQGuildBotManager manager = QQGuildBotManagerUsageKt.firstQQGuildBotManager(app.getBotManagers());
        QGBot registered = manager.register(appId, appSecret, "", configurer -> configurer.botConfig(botConfig -> {
            botConfig.setIntentsValue(intents);
            botConfig.setShard(Shard.FULL);
            botConfig.setDisableWs(!wsEnabled);
            botConfig.setApiHttpRequestTimeoutMillis(timeoutMs);
        }));
        this.bot = registered;
        eventBinder.bind(app, this);
        registered.startAsync().whenComplete((result, error) -> {
            if (error != null) {
                fail(error);
            }
        });
        log.info("机器人 [{}] {} 运行对象已创建，intents={}, ws={}", botId, botName, intents, wsEnabled);
    }

    /**
     * 网关鉴权成功（收到 READY/RESUMED）
     */
    public void markStarted() {
        if (stopping) {
            return;
        }
        this.state = QqBotRunState.RUNNING;
        this.lastError = null;
        if (this.connectedAt == null) {
            this.connectedAt = LocalDateTime.now();
        }
        settled.complete(null);
        log.info("机器人 [{}] {} 的网关会话已建立", botId, botName);
    }

    /**
     * 记一条已派发的事件，网关状态页用
     */
    public void markEvent(String eventType) {
        this.lastEventAt = LocalDateTime.now();
        this.lastEventType = eventType;
        this.receivedEvents.incrementAndGet();
    }

    public long getReceivedEvents() {
        return receivedEvents.get();
    }

    /**
     * 等启动结果落定：页面点「刷新凭证」时请求可以等一会儿，拿到就绪/失败再返回；
     * 启动扫描和保存配置不等待，连接慢不该卡住业务请求。
     * <p>
     * 由 {@link #markStarted()}、{@link #fail(Throwable)}、{@link #stop()} 完成信号，
     * 等待线程不再 sleep 轮询；到点没结果就当仍在启动中，直接返回。
     * </p>
     */
    public void awaitSettled(long timeoutMillis) {
        try {
            settled.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            // 连接慢，保持 STARTING，让页面继续显示"启动中"
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            // 信号只表示"已落定"，失败原因看 lastError
        }
    }

    public void fail(Throwable error) {
        if (stopping) {
            return;
        }
        this.state = QqBotRunState.FAILED;
        this.lastError = describe(error, "机器人运行");
        closeQuietly();
        settled.complete(null);
        log.warn("机器人 [{}] {} 运行失败：{}", botId, botName, lastError);
    }

    /**
     * 主动停掉：先停 bot，再关 Application，不让它再重连
     */
    public void stop() {
        this.stopping = true;
        this.state = QqBotRunState.STOPPED;
        closeQuietly();
        settled.complete(null);
        log.info("机器人 [{}] {} 运行对象已停止", botId, botName);
    }

    /**
     * 关掉 bot 和 Application，忽略已经结束时的异常
     */
    private void closeQuietly() {
        QGBot currentBot = this.bot;
        if (currentBot != null) {
            try {
                currentBot.cancel();
            } catch (RuntimeException e) {
                log.debug("机器人 [{}] 取消 bot 时忽略异常：{}", botId, e.getMessage());
            }
        }
        SimpleApplication currentApp = this.application;
        if (currentApp != null) {
            try {
                currentApp.cancel();
            } catch (RuntimeException e) {
                log.debug("机器人 [{}] 取消 Application 时忽略异常：{}", botId, e.getMessage());
            }
        }
    }

    /**
     * 群信息：拿群名和成员数，群不存在/没权限都会翻译成业务提示
     */
    public QqGroupVO groupInfo(String groupOpenid) {
        QGBot currentBot = requireBot();
        try {
            GroupInfo info = currentBot.getGroupRelation().groupInfoBlocking(StringID.valueOf(groupOpenid));
            String name = info.getGroupName();
            int memberCount = info.getGroupMemberNum();
            return new QqGroupVO(groupOpenid,
                    StringUtils.hasText(name) ? name : null,
                    memberCount > 0 ? memberCount : null);
        } catch (RuntimeException e) {
            throw new BizException(describe(e, "读取群信息"));
        }
    }

    /**
     * 群成员列表：simbot 这一版没有成员列表 API，自己拼一个 GET /v2/groups/{openid}/members
     * 走 simbot 的请求通道（鉴权、错误码翻译都由它做），报文里只有 openid/昵称/角色，用 fastjson2 读。
     */
    public List<QqMemberVO> groupMembers(String groupOpenid, int limit) {
        QGBot currentBot = requireBot();
        List<QqMemberVO> members = new ArrayList<>();
        String cursor = "";
        try {
            for (int page = 0; members.size() < limit && page < MEMBER_MAX_PAGES; page++) {
                String raw = currentBot.executeTextBlocking(new GetGroupMembersApi(groupOpenid, cursor));
                log.info("拉取群成员接口响应, botId={}, groupOpenid={}, page={}, raw={}",
                        botId, groupOpenid, page, raw);
                if (!StringUtils.hasText(raw)) {
                    break;
                }
                JSONObject body = JsonUtil.readObject(raw);
                JSONArray items = body.getJSONArray("members");
                if (items != null) {
                    for (int i = 0; i < items.size(); i++) {
                        JSONObject item = items.getJSONObject(i);
                        if (item == null) {
                            continue;
                        }
                        String openid = item.getString("member_openid");
                        if (!StringUtils.hasText(openid)) {
                            continue;
                        }
                        members.add(new QqMemberVO(
                                openid,
                                item.getString("username"),
                                item.getString("member_role"),
                                item.getBooleanValue("bot")));
                        if (members.size() >= limit) {
                            break;
                        }
                    }
                }
                String next = body.getString("next_cursor");
                // 官方靠 next_cursor 是否为空表示还有下一页；游标不前进也当成结束，避免重复拉同一页
                if (!StringUtils.hasText(next) || next.equals(cursor)) {
                    break;
                }
                cursor = next;
            }
            return members;
        } catch (RuntimeException e) {
            String reason = describe(e, "读取群成员");
            log.warn("拉取群成员失败, botId={}, groupOpenid={}, reason={}", botId, groupOpenid, reason);
            throw new BizException(reason);
        }
    }

    /**
     * 往群里发一条纯文本消息（POST /v2/groups/{group_openid}/messages），返回 QQ 侧消息 id
     */
    public String sendText(String groupOpenid, String content) {
        if (!StringUtils.hasText(content)) {
            throw new BizException("发送内容不能为空");
        }
        QGBot currentBot = requireBot();
        try {
            // QGBot.sendToBlocking(ID, ...) 走的是频道子频道接口，群消息必须显式走 GroupMessageSendApi
            GroupMessageSendResult result = currentBot.executeDataBlocking(
                    GroupMessageSendApi.createText(groupOpenid, content));
            String messageId = result == null ? null : result.getId();
            log.info("机器人 [{}] 向群 {} 发送消息成功, msgId={}", botId, groupOpenid, messageId);
            return messageId;
        } catch (RuntimeException e) {
            throw new BizException(describe(e, "发送群消息"), e);
        }
    }

    /**
     * 往群里发一条图文消息（先上传图片拿到 file_info，再用 msg_type=7 随正文一并发送）；
     * 无图片地址或仅图片上传自身失败时自动降级为纯文本发送；
     * 若无群内主动发消息权限或群不可达，直接失败不发起二次推送。
     */
    public String sendGroupMedia(String groupOpenid, String content, String imageUrl) {
        if (!StringUtils.hasText(imageUrl)) {
            return sendText(groupOpenid, content);
        }
        QGBot currentBot = requireBot();
        QGMedia media;
        try {
            // fileType=1 表示图片
            media = currentBot.uploadGroupMediaBlocking(StringID.valueOf(groupOpenid), imageUrl.trim(), 1);
        } catch (RuntimeException e) {
            String desc = describe(e, "上传群图片");
            if (shouldSkipFormatFallback(e, desc)) {
                throw new BizException(desc, e);
            }
            log.warn("机器人 [{}] 上传群图片失败，降级为纯文本推送, group={}, reason={}",
                    botId, groupOpenid, desc);
            return sendText(groupOpenid, content);
        }

        try {
            GroupAndC2CSendBody body = GroupAndC2CSendBody.create(content, GroupAndC2CSendBody.MSG_TYPE_MEDIA);
            body.setMedia(media.getMedia());
            GroupMessageSendResult result = currentBot.executeDataBlocking(
                    GroupMessageSendApi.create(groupOpenid, body));
            String messageId = result == null ? null : result.getId();
            log.info("机器人 [{}] 向群 {} 发送图文消息成功, msgId={}", botId, groupOpenid, messageId);
            return messageId;
        } catch (RuntimeException e) {
            throw new BizException(describe(e, "发送群图文消息"), e);
        }
    }

    /**
     * 往群里发一条原生 Markdown 消息（msg_type=2）；
     * <ul>
     *     <li>若因无 @全体成员 权限或次数超限失败：直接抛给上层去掉 @全体成员 后降级重推；</li>
     *     <li>若因无群内主动发消息权限或机器人不在群内失败：直接抛出异常，不降级做二次推送；</li>
     *     <li>若仅因平台拒绝 Markdown 模板或图片域名未报备：自动降级为 msg_type=7 图文消息。</li>
     * </ul>
     */
    public String sendGroupMarkdown(String groupOpenid, String markdownContent,
                                    String fallbackPlainContent, String imageUrl) {
        if (!StringUtils.hasText(markdownContent)) {
            throw new BizException("发送内容不能为空");
        }
        QGBot currentBot = requireBot();
        try {
            // simbot 的 createMarkdown(groupId, str) 会把 str 填进外层 content 而非 markdown.content，
            // 必须手工构造 GroupAndC2CSendBody 并设置 body.setMarkdown(Message.Markdown.createByContent(...))
            GroupAndC2CSendBody body = new GroupAndC2CSendBody("", GroupAndC2CSendBody.MSG_TYPE_MARKDOWN);
            body.setMarkdown(Message.Markdown.createByContent(markdownContent));
            GroupMessageSendResult result = currentBot.executeDataBlocking(
                    GroupMessageSendApi.create(groupOpenid, body));
            String messageId = result == null ? null : result.getId();
            log.info("机器人 [{}] 向群 {} 发送 Markdown 消息成功, msgId={}", botId, groupOpenid, messageId);
            return messageId;
        } catch (RuntimeException e) {
            String desc = describe(e, "发送群 Markdown 消息");
            if (shouldSkipFormatFallback(e, desc)) {
                throw new BizException(desc, e);
            }
            log.warn("机器人 [{}] 发送群 Markdown 失败，降级为富媒体推送, group={}, reason={}, markdown={}",
                    botId, groupOpenid, desc, markdownContent);
            return sendGroupMedia(groupOpenid, fallbackPlainContent, imageUrl);
        }
    }

    private QGBot requireBot() {
        QGBot currentBot = this.bot;
        if (currentBot == null) {
            throw new BizException("机器人尚未启动完成，请稍后再试");
        }
        return currentBot;
    }

    /**
     * 把 QQ 的错误码翻成人话；未收录的码保留官方 description，便于排查
     */
    public static String describe(Throwable error, String scene) {
        Throwable cause = unwrap(error);
        if (cause instanceof BizException bizException) {
            return bizException.getMessage();
        }
        if (cause instanceof QQGuildApiException apiException) {
            ErrInfo info = apiException.getInfo();
            int errCode = (info != null && info.getCode() != 0) ? info.getCode() : apiException.getValue();
            String errMsg = (info != null && StringUtils.hasText(info.getMessage()))
                    ? info.getMessage()
                    : apiException.getDescription();
            return describeCode(scene, errCode, errMsg);
        }
        String message = cause.getMessage();
        return StringUtils.hasText(message) ? scene + "失败：" + message : scene + "失败：" + cause.getClass().getSimpleName();
    }

    private static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while ((current instanceof CompletionException || current instanceof ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    /**
     * 从异常链或已格式化文案中提取 QQ 开放平台错误码，提取不到返回 null
     */
    public static Integer extractErrCode(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof QQGuildApiException apiException) {
                ErrInfo info = apiException.getInfo();
                int code = (info != null && info.getCode() != 0) ? info.getCode() : apiException.getValue();
                if (code != 0) {
                    return code;
                }
            }
            current = current.getCause();
        }
        if (error != null && StringUtils.hasText(error.getMessage())) {
            Matcher matcher = ERR_CODE_PATTERN.matcher(error.getMessage());
            if (matcher.find()) {
                try {
                    return Integer.parseInt(matcher.group(1));
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    /**
     * 判断是否为「没有 @全体成员 权限或 @全体成员 次数超限」错误（可去掉 @全体成员 后降级重推）
     * <ul>
     *     <li>40034142：@全体成员 次数超限</li>
     *     <li>40034143：@全体成员 需要群管理员权限（机器人在群内无 @全体成员 权限）</li>
     *     <li>40034144：开发者未授权 @全体成员 权限</li>
     * </ul>
     */
    public static boolean isAtEveryoneError(Throwable error) {
        Integer code = extractErrCode(error);
        if (code != null && (code == 40034142 || code == 40034143 || code == 40034144)) {
            return true;
        }
        String text = collectMessages(error).toLowerCase(Locale.ROOT);
        return text.contains("@全体成员")
                || text.contains("全体成员")
                || text.contains("@全体")
                || text.contains("at_everyone")
                || text.contains("at everyone")
                || text.contains("at-everyone");
    }

    /**
     * 判断是否为「没有群内主动发消息的权限」（包含群主动发言开关关闭、主动消息无权限或主动消息配额耗尽）：
     * 遇到此类错误时不应做二次推送（既不降级重发，也不在同一地图周期内重复重试），直接落入推送失败日志表。
     * <ul>
     *     <li>40034105：群聊主动消息开关未开 / 主动消息发送失败，无权限</li>
     *     <li>40034102：群聊或用户已关闭主动消息推送</li>
     *     <li>40034145 / 40034146 / 304049：主动消息达到上限或被限制</li>
     * </ul>
     */
    public static boolean isNoProactiveMsgPermission(Throwable error) {
        Integer code = extractErrCode(error);
        if (code != null && (code == 40034105 || code == 40034102
                || code == 40034145 || code == 40034146 || code == 304049)) {
            return true;
        }
        String text = collectMessages(error).toLowerCase(Locale.ROOT);
        // 排除 Markdown 模板权限报错（如 304036 "无 markdown 模板权限"），仅匹配群主动消息/主动发言权限报错
        if (text.contains("markdown") && !text.contains("主动")) {
            return false;
        }
        return text.contains("主动消息")
                || text.contains("主动发言")
                || text.contains("主动发消息")
                || text.contains("群聊主动");
    }

    /**
     * 判断在 Markdown -> 富媒体 -> 纯文本链路中是否应跳过格式降级（避免无效的二次推送）
     */
    private static boolean shouldSkipFormatFallback(Throwable error, String formattedDesc) {
        if (isAtEveryoneError(error) || isNoProactiveMsgPermission(error)) {
            return true;
        }
        Integer code = extractErrCode(error);
        if (code != null && (code == 40034101 || code == 40011201 || code == 10004 || code == 100007)) {
            return true;
        }
        if (StringUtils.hasText(formattedDesc)) {
            BizException wrapped = new BizException(formattedDesc, error);
            return isAtEveryoneError(wrapped) || isNoProactiveMsgPermission(wrapped);
        }
        return false;
    }

    private static String collectMessages(Throwable error) {
        if (error == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        Throwable current = error;
        while (current != null) {
            if (StringUtils.hasText(current.getMessage())) {
                sb.append(current.getMessage()).append(' ');
            }
            if (current instanceof QQGuildApiException apiEx) {
                ErrInfo info = apiEx.getInfo();
                if (info != null && StringUtils.hasText(info.getMessage())) {
                    sb.append(info.getMessage()).append(' ');
                }
                if (StringUtils.hasText(apiEx.getDescription())) {
                    sb.append(apiEx.getDescription()).append(' ');
                }
            }
            current = current.getCause();
        }
        return sb.toString();
    }

    private static String describeCode(String scene, int errCode, String message) {
        String hint = switch (errCode) {
            case 10004 -> "AppId 对应的机器人不存在，请核对机器人配置里的 AppId";
            case 100007 -> "AppId 不合法（不是纯数字或为空），请核对机器人配置里的 AppId";
            case 11253 -> "应用无该接口访问权限（群信息/群成员等能力为白名单或内邀），需向平台运营申请";
            case 40034101 -> "机器人不在该群内，或群 openid 不属于这个机器人";
            case 40034102 -> "群聊或用户已关闭机器人主动消息接收权限";
            case 40034105 -> "没有群内主动发消息的权限，请由群主或管理员在群机器人资料卡中开启「机器人主动在群聊内发言」";
            case 40034142 -> "群内 @全体成员 次数已达上限，请关闭「通知全员」或明日再试";
            case 40034143 -> "没有 @全体成员 权限（需群主将机器人设为群管理员）";
            case 40034144 -> "应用未授权 @全体成员 权限（需在 QQ 开放平台开通权限）";
            case 40034145, 40034146 -> "群内主动消息条数已达每日上限";
            case 40034005 -> "msg_id 已过期，被动回复只有 5 分钟窗口";
            case 40054007 -> "消息内容超出长度限制";
            case 40054010 -> "消息内容包含平台禁止的链接";
            case 40011201 -> "群 openid 不合法，请确认填的是 group_openid 而不是群号";
            default -> null;
        };
        if (hint != null) {
            return StringUtils.hasText(message)
                    ? scene + "失败：" + hint + "（code=" + errCode + "，" + message + "）"
                    : scene + "失败：" + hint + "（code=" + errCode + "）";
        }
        return StringUtils.hasText(message)
                ? scene + "失败：" + message + "（code=" + errCode + "）"
                : scene + "失败（code=" + errCode + "）";
    }

    /**
     * 群成员列表接口：GET /v2/groups/{group_openid}/members?cursor=...
     * <p>
     * 只为了拿原始 JSON，所以结果类型用 String，正文交给 fastjson2 解析。
     * </p>
     */
    private static final class GetGroupMembersApi extends GetQQGuildApi<String> {

        private final String[] path;

        private final String cursor;

        private GetGroupMembersApi(String groupOpenid, String cursor) {
            this.path = new String[]{"v2", "groups", groupOpenid, "members"};
            this.cursor = cursor;
        }

        @Override
        protected String[] getPath() {
            return path;
        }

        @Override
        protected void buildUrl(URLBuilder builder) {
            super.buildUrl(builder);
            if (StringUtils.hasText(cursor)) {
                builder.getParameters().append("cursor", cursor);
            }
        }

        @Override
        public DeserializationStrategy<String> getResultDeserializationStrategy() {
            return BuiltinSerializersKt.serializer(StringCompanionObject.INSTANCE);
        }
    }
}
