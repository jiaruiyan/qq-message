package cn.qiufengluoyue.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.dto.CreateUserRequest;
import cn.qiufengluoyue.mapper.UserMapper;
import cn.qiufengluoyue.po.User;
import cn.qiufengluoyue.service.UserService;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.UserVO;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * <p>
 * 用户 服务实现类
 * </p>
 *
 * @author 秋风落月
 * @since 2026-10-12
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements UserService {

    private static final long MAX_PAGE_SIZE = 100L;
    private static final long DEFAULT_PAGE_SIZE = 10L;
    private static final int MIN_PASSWORD_LENGTH = 8;

    private final PasswordEncoder passwordEncoder;

    @Override
    public PageResult<UserVO> pageQuery(String keyword, long current, long size) {
        long pageCurrent = Math.max(current, 1L);
        long pageSize = size < 1L ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        String text = keyword == null ? "" : keyword.trim();
        boolean hasKeyword = StringUtils.hasText(text);

        Page<User> page = lambdaQuery()
                .and(hasKeyword, wrapper -> wrapper
                        .like(User::getAccount, text)
                        .or()
                        .like(User::getName, text))
                .orderByDesc(User::getId)
                .page(new Page<>(pageCurrent, pageSize));

        return PageResult.of(page.convert(UserVO::new));
    }

    @Override
    public UserVO createUser(CreateUserRequest request) {
        if (request == null || !StringUtils.hasText(request.getAccount())) {
            throw new BizException("登录账号不能为空");
        }
        String account = request.getAccount().trim();
        if (account.length() > 64) {
            throw new BizException("登录账号不能超过 64 个字符");
        }
        String password = request.getPassword();
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new BizException("初始密码长度不能少于 " + MIN_PASSWORD_LENGTH + " 位");
        }
        boolean duplicated = lambdaQuery().eq(User::getAccount, account).count() > 0;
        if (duplicated) {
            throw new BizException("账号「" + account + "」已存在");
        }

        User user = new User()
                .setAccount(account)
                .setPassword(passwordEncoder.encode(password))
                .setName(trimToNull(request.getName()))
                .setQq(trimToNull(request.getQq()))
                .setPhone(trimToNull(request.getPhone()))
                .setIsAdmin(Boolean.TRUE.equals(request.getIsAdmin()))
                .setEnabled(true)
                .setCreateTime(LocalDateTime.now());
        save(user);

        log.info("管理员新建用户成功, userId={}, account={}, isAdmin={}",
                user.getId(), user.getAccount(), user.getIsAdmin());
        return new UserVO(user);
    }

    @Override
    public void updateStatus(Integer userId, boolean enabled, Integer operatorId) {
        User user = requireUser(userId);
        if (!enabled && user.getId().equals(operatorId)) {
            throw new BizException("不能禁用当前登录账号");
        }
        lambdaUpdate()
                .set(User::getEnabled, enabled)
                .eq(User::getId, userId)
                .update();
        if (!enabled) {
            StpUtil.logout(userId);
        }
        log.info("管理员调整用户状态, operatorId={}, targetUserId={}, enabled={}", operatorId, userId, enabled);
    }

    @Override
    public void updateRole(Integer userId, boolean admin, Integer operatorId) {
        User user = requireUser(userId);
        if (!admin && user.getId().equals(operatorId)) {
            throw new BizException("不能取消当前登录账号的管理员权限");
        }
        lambdaUpdate()
                .set(User::getIsAdmin, admin)
                .eq(User::getId, userId)
                .update();
        log.info("管理员调整用户角色, operatorId={}, targetUserId={}, admin={}", operatorId, userId, admin);
    }

    @Override
    public void resetPassword(Integer userId, String newPassword) {
        requireUser(userId);
        if (!StringUtils.hasText(newPassword) || newPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new BizException("新密码长度不能少于 " + MIN_PASSWORD_LENGTH + " 位");
        }
        lambdaUpdate()
                .set(User::getPassword, passwordEncoder.encode(newPassword))
                .eq(User::getId, userId)
                .update();
        StpUtil.logout(userId);
        log.info("管理员重置用户密码成功, targetUserId={}", userId);
    }

    private User requireUser(Integer userId) {
        if (userId == null) {
            throw new BizException("缺少用户 id");
        }
        User user = getById(userId);
        if (user == null) {
            throw new BizException("用户不存在");
        }
        return user;
    }

    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
