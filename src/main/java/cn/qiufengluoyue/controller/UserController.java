package cn.qiufengluoyue.controller;

import cn.dev33.satoken.stp.StpUtil;
import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.common.Result;
import cn.qiufengluoyue.common.ResultCode;
import cn.qiufengluoyue.common.RoleConstant;
import cn.qiufengluoyue.dto.CreateUserRequest;
import cn.qiufengluoyue.service.UserService;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.UserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 用户管理接口（仅管理员可用）
 *
 * @author YJR
 */
@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    /**
     * 分页查询用户列表
     */
    @GetMapping("/page")
    public Result<PageResult<UserVO>> page(@RequestParam(required = false) String keyword,
                                           @RequestParam(defaultValue = "1") long current,
                                           @RequestParam(defaultValue = "10") long size) {
        requireAdmin();
        return Result.ok(userService.pageQuery(keyword, current, size));
    }

    /**
     * 管理员新建用户
     */
    @PostMapping
    public Result<UserVO> create(@RequestBody CreateUserRequest request) {
        requireAdmin();
        return Result.ok(userService.createUser(request));
    }

    /**
     * 启用或禁用用户
     */
    @PutMapping("/{id}/status")
    public Result<Void> updateStatus(@PathVariable Integer id, @RequestParam boolean enabled) {
        requireAdmin();
        userService.updateStatus(id, enabled, StpUtil.getLoginIdAsInt());
        return Result.ok();
    }

    /**
     * 调整用户管理员权限
     */
    @PutMapping("/{id}/role")
    public Result<Void> updateRole(@PathVariable Integer id, @RequestParam boolean admin) {
        requireAdmin();
        userService.updateRole(id, admin, StpUtil.getLoginIdAsInt());
        return Result.ok();
    }

    /**
     * 管理员重置用户密码
     */
    @PutMapping("/{id}/password")
    public Result<Void> resetPassword(@PathVariable Integer id, @RequestBody Map<String, String> body) {
        requireAdmin();
        userService.resetPassword(id, body == null ? null : body.get("newPassword"));
        return Result.ok();
    }

    private void requireAdmin() {
        if (!StpUtil.hasRole(RoleConstant.ADMIN)) {
            throw new BizException(ResultCode.FORBIDDEN, "只有管理员可以管理用户");
        }
    }
}
