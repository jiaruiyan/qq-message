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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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

    private void requireAdmin() {
        if (!StpUtil.hasRole(RoleConstant.ADMIN)) {
            throw new BizException(ResultCode.FORBIDDEN, "只有管理员可以管理用户");
        }
    }
}
