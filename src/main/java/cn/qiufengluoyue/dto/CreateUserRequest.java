package cn.qiufengluoyue.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * 管理员新建用户请求参数
 *
 * @author YJR
 */
@Getter
@Setter
@ToString
public class CreateUserRequest {

    private String account;

    @ToString.Exclude
    private String password;

    private String name;

    private String qq;

    private String phone;

    private Boolean isAdmin;
}
