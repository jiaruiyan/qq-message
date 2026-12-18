package cn.qiufengluoyue.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * 登录请求参数
 *
 * @author YJR
 */
@Getter
@Setter
@ToString
public class LoginRequest {

    /**
     * 登录账号
     */
    private String account;

    /**
     * 明文密码，仅用于校验，不参与 toString（避免落进日志）
     */
    @ToString.Exclude
    private String password;
}
