package cn.qiufengluoyue.controller;

import cn.dev33.satoken.stp.StpUtil;
import cn.qiufengluoyue.bot.QqBotRuntimeManager;
import cn.qiufengluoyue.common.Result;
import cn.qiufengluoyue.common.RoleConstant;
import cn.qiufengluoyue.service.BotGroupService;
import cn.qiufengluoyue.vo.BotGroupVO;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.QqGatewayStateVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 机器人所在群查询与维护接口
 * <p>
 * 这张表由 QQ 网关下行的群事件写入（见 {@code bot/QqBotRuntime} 与 {@code bot/QqBotEventBinder}），
 * 所以这里<b>没有新增和删除接口</b>：群是机器人被拉进/移出的，人工增删只会和事件打架。
 * 页面上能做的只有两件事 —— 看群列表，以及对某一行重新打一次群信息接口补群名。
 * </p>
 * <p>
 * 数据范围和 bot-config/task 一致：管理员看全部，普通用户只看得到自己创建的机器人的群。
 * 末尾的 {@code /gateway-states} 是运行期状态，只读进程内的连接注册表。
 * </p>
 *
 * @author YJR
 */
@RestController
@RequestMapping("/bot-group")
@RequiredArgsConstructor
public class BotGroupController {

    private final BotGroupService botGroupService;

    private final QqBotRuntimeManager runtimeManager;

    /**
     * 分页查询机器人所在群，条件：{@code botId}（精确）/ {@code keyword}（群名模糊）/ {@code status}（true 在群、false 已退群）
     */
    @GetMapping("/page")
    public Result<PageResult<BotGroupVO>> page(@RequestParam(required = false) Integer botId,
                                               @RequestParam(required = false) String keyword,
                                               @RequestParam(required = false) Boolean status,
                                               @RequestParam(defaultValue = "1") long current,
                                               @RequestParam(defaultValue = "10") long size) {
        return Result.ok(botGroupService.pageQuery(botId, keyword, status, current, size,
                StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 这台机器人当前在的群，给「选择通知群」的下拉当候选；不查 QQ，只读库
     */
    @GetMapping("/list")
    public Result<List<BotGroupVO>> list(@RequestParam Integer botId) {
        return Result.ok(botGroupService.listActive(botId, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 对一行群记录重新拉一次群信息（群名、成员数），把事件到达时的空快照补上
     */
    @PostMapping("/{id}/refresh")
    public Result<BotGroupVO> refresh(@PathVariable Integer id) {
        return Result.ok(botGroupService.refresh(id, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 网关长连接状态：连了没有、订阅了哪些事件、最后一次收到什么事件、断过的原因
     */
    @GetMapping("/gateway-states")
    public Result<QqGatewayStateVO> gatewayStates() {
        return Result.ok(new QqGatewayStateVO(runtimeManager));
    }

    private boolean isAdmin() {
        return StpUtil.hasRole(RoleConstant.ADMIN);
    }
}
