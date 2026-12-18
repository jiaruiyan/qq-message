package cn.qiufengluoyue.service;

import cn.qiufengluoyue.dto.ChangePasswordRequest;
import cn.qiufengluoyue.dto.LoginRequest;
import cn.qiufengluoyue.dto.RegisterRequest;
import cn.qiufengluoyue.vo.LoginUserVO;
import cn.qiufengluoyue.vo.LoginVO;

/**
 * 登录认证服务
 *
 * @author YJR
 */
public interface AuthService {

    /**
     * 账号密码登录，成功后由 Sa-Token 生成并保存会话
     *
     * @param request 登录参数
     * @return token 与用户信息
     */
    LoginVO login(LoginRequest request);

    /**
     * 注册普通用户，密码用 BCrypt 加密后落库
     *
     * @param request 注册参数
     * @return 新用户信息
     */
    LoginUserVO register(RegisterRequest request);

    /**
     * 当前登录用户信息
     *
     * @return 用户信息
     */
    LoginUserVO currentUser();

    /**
     * 退出当前设备的登录态
     */
    void logout();

    /**
     * 修改当前登录用户密码
     *
     * @param request 原密码与新密码
     */
    void changePassword(ChangePasswordRequest request);
}
