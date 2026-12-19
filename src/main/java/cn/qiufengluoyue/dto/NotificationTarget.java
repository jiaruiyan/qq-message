package cn.qiufengluoyue.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.util.List;

/**
 * 一条通知配置：一个群 + 这个群里要 @ 的人
 * <p>
 * 对应 task.notification_list 这个 JSON 数组里的元素，库里注释的写法是
 * {@code {notificationGroup: "", notification: 1, notificationUser: []}}，
 * 这里在它基础上多带两个纯展示字段（{@code groupName} / {@code notificationUserName}），
 * 因为 openid 人眼读不出来，保存时把当时的群名和成员昵称一起存下来，
 * 下次打开弹窗即使 QQ 接口不通（成员列表在内邀阶段）也能显示配的是哪个群、@ 了谁。
 * </p>
 *
 * @author YJR
 */
@Getter
@Setter
@ToString
public class NotificationTarget {

    /**
     * 群标识，填 QQ 开放平台的 group_openid；发送消息时 URL 用的就是它
     */
    private String notificationGroup;

    /**
     * 群名快照，选填，仅用于列表和弹窗回显
     */
    private String groupName;

    /**
     * 是否通知群内全部成员：1-是 0-否；库里注释就是这个字段名，别改
     */
    private Integer notification;

    /**
     * 要 @ 的群成员，元素是 member_openid
     */
    private List<String> notificationUser;

    /**
     * 与 {@code notificationUser} 一一对应的昵称快照，选填，仅用于回显
     */
    private List<String> notificationUserName;

    /**
     * 仅生成 @ 标签前缀（不含尾部换行或正文），用于自定义多行消息卡片
     */
    public String buildAtPrefix() {
        String users = buildAtUsersOnlyPrefix();
        if (!Integer.valueOf(1).equals(notification)) {
            return users;
        }
        return users.isEmpty() ? "<qqbot-at-everyone />" : "<qqbot-at-everyone /> " + users;
    }

    /**
     * 仅生成 @ 指定成员的标签前缀（不包含 @全体成员）
     */
    public String buildAtUsersOnlyPrefix() {
        if (notificationUser == null || notificationUser.isEmpty()) {
            return "";
        }
        StringBuilder at = new StringBuilder();
        for (String user : notificationUser) {
            at.append("<qqbot-at-user id=\"").append(user).append("\" /> ");
        }
        return at.toString().trim();
    }

    /**
     * 拼装带 @ 标签的群消息正文（测试推送共用）
     */
    public String buildContent(String text) {
        String prefix = buildAtPrefix();
        return prefix.isEmpty() ? text : prefix + " " + text;
    }

    /**
     * 拼装去掉 @全体成员、仅保留 @ 指定成员的群消息正文（用于无 @全体成员 权限或次数超限时的降级推送）
     */
    public String buildUsersOnlyContent(String text) {
        String prefix = buildAtUsersOnlyPrefix();
        return prefix.isEmpty() ? text : prefix + " " + text;
    }
}
