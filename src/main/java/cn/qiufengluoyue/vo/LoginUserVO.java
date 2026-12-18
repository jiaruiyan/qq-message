package cn.qiufengluoyue.vo;

import cn.qiufengluoyue.po.User;
import lombok.Getter;
import lombok.ToString;

/**
 * 对外暴露的登录用户信息：不含 password，避免哈希值被带出接口
 *
 * @author YJR
 */
@Getter
@ToString
public class LoginUserVO {

    /**
     * 用户主键，即 sa-token 的 loginId
     */
    private final Integer id;

    /**
     * 登录账号
     */
    private final String account;

    /**
     * 昵称
     */
    private final String name;

    /**
     * 是否管理员
     */
    private final Boolean admin;

    public LoginUserVO(User user) {
        this.id = user.getId();
        this.account = user.getAccount();
        this.name = user.getName();
        this.admin = Boolean.TRUE.equals(user.getIsAdmin());
    }
}
