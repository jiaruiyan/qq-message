package cn.qiufengluoyue.controller;

import cn.dev33.satoken.stp.StpUtil;
import cn.qiufengluoyue.common.Result;
import cn.qiufengluoyue.common.RoleConstant;
import cn.qiufengluoyue.dto.BotConfigRequest;
import cn.qiufengluoyue.service.BotConfigService;
import cn.qiufengluoyue.vo.BotConfigVO;
import cn.qiufengluoyue.vo.BotInstanceVO;
import cn.qiufengluoyue.vo.PageResult;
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
 * 机器人配置管理接口
 * <p>
 * 登录即可访问（SaInterceptor 覆盖），数据范围在服务层收口：
 * 管理员看全部并能改删任意记录，普通用户只看得到、也只改得动自己创建的；
 * 越权改删返回响应体 code 403。整组接口都不回显 AppSecret。
 * </p>
 * <p>
 * 末尾两个是运行期实例的：一个只读进程内注册表看状态，一个重建实例并重取凭证。
 * </p>
 *
 * @author YJR
 */
@RestController
@RequestMapping("/bot-config")
@RequiredArgsConstructor
public class BotConfigController {

    private final BotConfigService botConfigService;

    /**
     * 分页列表，支持按 id 精确、name 模糊查询；非管理员只返回自己创建的记录
     */
    @GetMapping("/page")
    public Result<PageResult<BotConfigVO>> page(@RequestParam(required = false) Integer id,
                                                @RequestParam(required = false) String name,
                                                @RequestParam(defaultValue = "1") long current,
                                                @RequestParam(defaultValue = "10") long size) {
        return Result.ok(botConfigService.pageQuery(id, name, current, size, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 新增，创建人取当前登录用户
     */
    @PostMapping
    public Result<BotConfigVO> create(@RequestBody BotConfigRequest request) {
        return Result.ok(botConfigService.create(request, StpUtil.getLoginIdAsInt()));
    }

    /**
     * 按 id 修改；AppSecret 留空表示沿用原值
     */
    @PutMapping
    public Result<BotConfigVO> update(@RequestBody BotConfigRequest request) {
        return Result.ok(botConfigService.update(request, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 按 id 逻辑删除
     */
    @DeleteMapping("/{id}")
    public Result<Void> remove(@PathVariable Integer id) {
        botConfigService.remove(id, StpUtil.getLoginIdAsInt(), isAdmin());
        return Result.ok();
    }

    /**
     * 机器人实例状态列表：只读进程内的注册表，不查库之外的东西，也不碰 QQ
     */
    @GetMapping("/instances")
    public Result<List<BotInstanceVO>> instances() {
        return Result.ok(botConfigService.instanceStates(StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 重建实例并立刻取一次凭证，把状态刷回"就绪"；凭证本身有问题就返回未就绪和原因
     */
    @PostMapping("/{id}/instance/reload")
    public Result<BotInstanceVO> reloadInstance(@PathVariable Integer id) {
        return Result.ok(botConfigService.reloadInstance(id, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 角色以 Sa-Token 的会话数据为准，和 StpInterfaceImpl 里给 admin 角色加的码一致
     */
    private boolean isAdmin() {
        return StpUtil.hasRole(RoleConstant.ADMIN);
    }
}
