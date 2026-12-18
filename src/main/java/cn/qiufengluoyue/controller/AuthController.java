package cn.qiufengluoyue.controller;

import cn.dev33.satoken.stp.StpUtil;
import cn.qiufengluoyue.common.Result;
import cn.qiufengluoyue.dto.ChangePasswordRequest;
import cn.qiufengluoyue.dto.LoginRequest;
import cn.qiufengluoyue.dto.RegisterRequest;
import cn.qiufengluoyue.service.AuthService;
import cn.qiufengluoyue.vo.LoginUserVO;
import cn.qiufengluoyue.vo.LoginVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 登录认证接口
 * <p>
 * /auth/login 与 /auth/register 已在 SaTokenConfigure 白名单中放行，
 * 其余接口（含 /auth/me、/auth/logout）都要求携带有效 token。
 * </p>
 *
 * @author YJR
 */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    /**
     * 登录：返回 token，前端后续放在请求头里（头名见返回的 tokenName）
     */
    @PostMapping("/login")
    public Result<LoginVO> login(@RequestBody LoginRequest request) {
        return Result.ok(authService.login(request));
    }

    /**
     * 注册普通用户（不需要登录态）
     */
//    @PostMapping("/register")
//    public Result<LoginUserVO> register(@RequestBody RegisterRequest request) {
//        return Result.ok(authService.register(request));
//    }

    /**
     * 当前登录用户信息
     */
    @GetMapping("/me")
    public Result<LoginUserVO> me() {
        return Result.ok(authService.currentUser());
    }

    /**
     * 修改当前登录用户密码
     */
    @PostMapping("/change-password")
    public Result<Void> changePassword(@RequestBody ChangePasswordRequest request) {
        authService.changePassword(request);
        return Result.ok();
    }

    /**
     * 退出登录：删除当前 token 的会话
     */
    @PostMapping("/logout")
    public Result<Void> logout() {
        authService.logout();
        return Result.ok();
    }

    /**
     * 会话状态自查：前端可用于判断本地 token 是否还有效
     */
    @GetMapping("/status")
    public Result<Boolean> status() {
        return Result.ok(StpUtil.isLogin());
    }
}
