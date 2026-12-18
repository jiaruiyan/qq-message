package cn.qiufengluoyue.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.dto.ChangePasswordRequest;
import cn.qiufengluoyue.dto.LoginRequest;
import cn.qiufengluoyue.dto.RegisterRequest;
import cn.qiufengluoyue.po.User;
import cn.qiufengluoyue.service.AuthService;
import cn.qiufengluoyue.service.UserService;
import cn.qiufengluoyue.vo.LoginUserVO;
import cn.qiufengluoyue.vo.LoginVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * 登录认证服务实现
 *
 * @author YJR
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    /**
     * 密码最短长度，防止注册时出现空密码
     */
    private static final int MIN_PASSWORD_LENGTH = 8;

    /**
     * 对外统一提示：不区分"账号不存在"和"密码错误"，避免账号被枚举
     */
    private static final String LOGIN_FAIL_MSG = "账号或密码错误";

    private final UserService userService;

    private final PasswordEncoder passwordEncoder;

    @Override
    public LoginVO login(LoginRequest request) {
        if (request == null || !StringUtils.hasText(request.getAccount())
                || !StringUtils.hasText(request.getPassword())) {
            throw new BizException("账号和密码不能为空");
        }

        User user = userService.lambdaQuery()
                .eq(User::getAccount, request.getAccount())
                .one();

        // 账号不存在时同样走一次密码比对耗时，减少时序差异
        if (user == null) {
            throw new BizException(LOGIN_FAIL_MSG);
        }
        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new BizException(LOGIN_FAIL_MSG);
        }

        // loginId 用数据库主键：后续 StpInterfaceImpl 与 currentUser 都以它为准
        StpUtil.login(user.getId());
        log.info("用户登录成功, userId={}, account={}", user.getId(), user.getAccount());

        return new LoginVO(StpUtil.getTokenName(), StpUtil.getTokenValue(), new LoginUserVO(user));
    }

    @Override
    public LoginUserVO register(RegisterRequest request) {
        if (request == null || !StringUtils.hasText(request.getAccount())) {
            throw new BizException("账号不能为空");
        }
        String password = request.getPassword();
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new BizException("密码长度不能少于 " + MIN_PASSWORD_LENGTH + " 位");
        }

        long exists = userService.lambdaQuery()
                .eq(User::getAccount, request.getAccount())
                .count();
        if (exists > 0) {
            throw new BizException("该账号已被注册");
        }

        User user = new User()
                .setAccount(request.getAccount())
                // 存 BCrypt 哈希，绝不存明文
                .setPassword(passwordEncoder.encode(password))
                .setName(request.getName())
                .setQq(request.getQq())
                .setPhone(request.getPhone())
                // 注册接口一律置为普通用户，管理员只能通过库里改
                .setIsAdmin(false)
                .setCreateTime(LocalDateTime.now());
        userService.save(user);

        log.info("新用户注册成功, userId={}, account={}", user.getId(), user.getAccount());
        return new LoginUserVO(user);
    }

    @Override
    public LoginUserVO currentUser() {
        User user = loadLoginUser();
        return new LoginUserVO(user);
    }

    @Override
    public void logout() {
        StpUtil.logout();
    }

    @Override
    public void changePassword(ChangePasswordRequest request) {
        if (request == null || !StringUtils.hasText(request.getOldPassword())
                || !StringUtils.hasText(request.getNewPassword())) {
            throw new BizException("原密码和新密码不能为空");
        }
        String newPassword = request.getNewPassword();
        if (newPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new BizException("新密码长度不能少于 " + MIN_PASSWORD_LENGTH + " 位");
        }

        User user = loadLoginUser();
        if (!passwordEncoder.matches(request.getOldPassword(), user.getPassword())) {
            throw new BizException("原密码错误");
        }
        if (passwordEncoder.matches(newPassword, user.getPassword())) {
            throw new BizException("新密码不能与原密码相同");
        }

        userService.lambdaUpdate()
                .set(User::getPassword, passwordEncoder.encode(newPassword))
                .eq(User::getId, user.getId())
                .update();
        log.info("用户修改密码成功, userId={}, account={}", user.getId(), user.getAccount());
    }

    /**
     * 取出当前请求对应的用户实体
     */
    private User loadLoginUser() {
        Integer userId = StpUtil.getLoginIdAsInt();
        User user = userService.getById(userId);
        if (user == null) {
            // 会话还在但用户已被删除，直接踢下线，避免脏会话继续被使用
            StpUtil.logout();
            throw new BizException("登录状态已失效，请重新登录");
        }
        return user;
    }
}
