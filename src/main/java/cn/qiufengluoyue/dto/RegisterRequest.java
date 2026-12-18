package cn.qiufengluoyue.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * 注册请求参数
 * <p>
 * 注意：这里刻意不接收 isAdmin/角色字段。注册接口是公开的，
 * 若允许调用方自报管理员，任何人都能给自己提权；管理员只能在库里置位。
 * </p>
 *
 * @author YJR
 */
@Getter
@Setter
@ToString
public class RegisterRequest {

    /**
     * 登录账号，全表唯一
     */
    private String account;

    /**
     * 明文密码，入库前用 BCrypt 加密，不参与 toString
     */
    @ToString.Exclude
    private String password;

    /**
     * 昵称
     */
    private String name;

    /**
     * QQ 号码，可选
     */
    private String qq;

    /**
     * 手机号，可选
     */
    private String phone;
}
