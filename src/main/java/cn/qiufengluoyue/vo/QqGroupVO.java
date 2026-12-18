package cn.qiufengluoyue.vo;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.ToString;

/**
 * 群基本信息（来自 QQ 开放平台 GET /v2/groups/{group_openid}/info）
 * <p>
 * 页面用它来确认「这个 group_openid 是真实存在、且这个机器人能看到的群」，顺便把群名带回去做回显。
 * </p>
 *
 * @author YJR
 */
@Getter
@AllArgsConstructor
@ToString
public class QqGroupVO {

    /**
     * 群 openid，也就是 task.notification_list 里存的 notificationGroup
     */
    private final String groupOpenid;

    /**
     * 群名，接口未授权时可能为空
     */
    private final String groupName;

    /**
     * 群成员数，拿不到时为 null
     */
    private final Integer memberCount;
}
