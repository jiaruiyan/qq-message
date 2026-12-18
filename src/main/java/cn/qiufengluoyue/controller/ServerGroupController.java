package cn.qiufengluoyue.controller;

import cn.dev33.satoken.stp.StpUtil;
import cn.qiufengluoyue.common.Result;
import cn.qiufengluoyue.common.RoleConstant;
import cn.qiufengluoyue.dto.ServerGroupRequest;
import cn.qiufengluoyue.service.ServerGroupService;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.ServerGroupVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 服务器组配置管理接口
 *
 * @author 索尔
 */
@RestController
@RequestMapping("/server-group")
@RequiredArgsConstructor
public class ServerGroupController {

    private final ServerGroupService serverGroupService;

    @GetMapping("/page")
    public Result<PageResult<ServerGroupVO>> page(@RequestParam(required = false) String keyword,
                                                  @RequestParam(defaultValue = "1") long current,
                                                  @RequestParam(defaultValue = "10") long size) {
        return Result.ok(serverGroupService.pageQuery(
                keyword, current, size, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    @GetMapping("/options")
    public Result<List<ServerGroupVO>> options() {
        return Result.ok(serverGroupService.options(StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    @PostMapping
    public Result<ServerGroupVO> create(@RequestBody ServerGroupRequest request) {
        return Result.ok(serverGroupService.create(request, StpUtil.getLoginIdAsInt()));
    }

    @PutMapping
    public Result<ServerGroupVO> update(@RequestBody ServerGroupRequest request) {
        return Result.ok(serverGroupService.update(request, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Integer id) {
        serverGroupService.remove(id, StpUtil.getLoginIdAsInt(), isAdmin());
        return Result.ok();
    }

    private boolean isAdmin() {
        return StpUtil.hasRole(RoleConstant.ADMIN);
    }
}
