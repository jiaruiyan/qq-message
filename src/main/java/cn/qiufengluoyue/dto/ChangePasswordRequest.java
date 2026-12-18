package cn.qiufengluoyue.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * 修改密码请求参数
 *
 * @author YJR
 */
@Getter
@Setter
@ToString
public class ChangePasswordRequest {

    /**
     * 原密码，不参与 toString（避免落进日志）
     */
    @ToString.Exclude
    private String oldPassword;

    /**
     * 新密码，不参与 toString（避免落进日志）
     */
    @ToString.Exclude
    private String newPassword;
}
