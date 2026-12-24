package cn.qiufengluoyue.vo;

import cn.qiufengluoyue.po.User;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 用户列表视图（不包含密码字段）
 *
 * @author YJR
 */
@Getter
@Setter
@NoArgsConstructor
public class UserVO {

    private Integer id;

    private String account;

    private String name;

    private String qq;

    private String phone;

    private boolean admin;

    private boolean enabled;

    private LocalDateTime createTime;

    public UserVO(User user) {
        this.id = user.getId();
        this.account = user.getAccount();
        this.name = user.getName();
        this.qq = user.getQq();
        this.phone = user.getPhone();
        this.admin = Boolean.TRUE.equals(user.getIsAdmin());
        this.enabled = !Boolean.FALSE.equals(user.getEnabled());
        this.createTime = user.getCreateTime();
    }
}
