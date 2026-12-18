package cn.qiufengluoyue.vo;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.ToString;

/**
 * 群成员（来自 QQ 开放平台 GET /v2/groups/{group_openid}/members）
 * <p>
 * {@code memberOpenid} 就是发消息时 @ 人要用的 id，{@code username} 只用来在页面上认人。
 * </p>
 *
 * @author YJR
 */
@Getter
@AllArgsConstructor
@ToString
public class QqMemberVO {

    /**
     * 群成员在本群的 openid（同一机器人在不同群里给同一个人发的 openid 也不同）
     */
    private final String memberOpenid;

    /**
     * 昵称
     */
    private final String username;

    /**
     * 群内角色：owner-群主 admin-管理员 member-普通成员
     */
    private final String memberRole;

    /**
     * 是否是机器人自己，页面上把它过滤掉，@ 机器人没有意义
     */
    private final Boolean bot;
}
