package cn.qiufengluoyue.controller;

import cn.dev33.satoken.stp.StpUtil;
import cn.qiufengluoyue.common.Result;
import cn.qiufengluoyue.common.RoleConstant;
import cn.qiufengluoyue.dto.NotificationTestRequest;
import cn.qiufengluoyue.dto.TaskRequest;
import cn.qiufengluoyue.service.TaskService;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.QqGroupVO;
import cn.qiufengluoyue.vo.QqMemberVO;
import cn.qiufengluoyue.vo.QqPushResultVO;
import cn.qiufengluoyue.vo.TaskVO;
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
 * 定时任务管理接口
 * <p>
 * 与机器人配置同一套约定：登录即可访问（SaInterceptor 覆盖），数据范围在服务层收口 ——
 * 管理员看全部并能改删任意任务，普通用户只看得到、也只改得动自己创建的，
 * 越权改删或绑定别人的机器人都返回响应体 code 403。
 * 这里只负责任务记录的增删改查和通知配置的辅助查询，corn 表达式只做合法性校验，不含真正的调度执行。
 * </p>
 * <p>
 * groups / group/check / group/members / notification/test 四个接口是配置通知时用的：
 * 它们不落库，只是拿着所选机器人的凭证去问 QQ 开放平台，归属校验和改任务时一致。
 * </p>
 *
 * @author YJR
 */
@RestController
@RequestMapping("/task")
@RequiredArgsConstructor
public class TaskController {

    private final TaskService taskService;

    /**
     * 分页列表，支持按 id 精确、name 模糊查询；非管理员只返回自己创建的任务
     */
    @GetMapping("/page")
    public Result<PageResult<TaskVO>> page(@RequestParam(required = false) Integer id,
                                           @RequestParam(required = false) String name,
                                           @RequestParam(defaultValue = "1") long current,
                                           @RequestParam(defaultValue = "10") long size) {
        return Result.ok(taskService.pageQuery(id, name, current, size, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 新增，创建人取当前登录用户
     */
    @PostMapping
    public Result<TaskVO> create(@RequestBody TaskRequest request) {
        return Result.ok(taskService.create(request, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 按 id 修改；创建人和创建时间不会被改动
     */
    @PutMapping
    public Result<TaskVO> update(@RequestBody TaskRequest request) {
        return Result.ok(taskService.update(request, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 按 id 逻辑删除
     */
    @DeleteMapping("/{id}")
    public Result<Void> remove(@PathVariable Integer id) {
        taskService.remove(id, StpUtil.getLoginIdAsInt(), isAdmin());
        return Result.ok();
    }

    /**
     * 该机器人可选的通知群（来源是它名下已保存任务里配过的群，QQ 没有"机器人在哪些群"的接口）
     */
    @GetMapping("/groups")
    public Result<List<QqGroupVO>> groups(@RequestParam Integer botId) {
        return Result.ok(taskService.selectableGroups(botId, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 校验一个 group_openid 对这个机器人是否可用，并把群名带回去
     */
    @GetMapping("/group/check")
    public Result<QqGroupVO> checkGroup(@RequestParam Integer botId, @RequestParam String groupOpenid) {
        return Result.ok(taskService.checkGroup(botId, groupOpenid, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 群成员列表，作为 @ 人员的候选项；机器人自身会被过滤掉
     */
    @GetMapping("/group/members")
    public Result<List<QqMemberVO>> groupMembers(@RequestParam Integer botId,
                                                 @RequestParam String groupOpenid,
                                                 @RequestParam(required = false) Integer limit,
                                                 @RequestParam(defaultValue = "false") boolean refresh) {
        return Result.ok(taskService.groupMembers(
                botId, groupOpenid, limit, refresh, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 测试推送：按传入的通知目标逐群发一条带 @ 的文本消息，每个群的成功/失败逐条返回
     */
    @PostMapping("/notification/test")
    public Result<List<QqPushResultVO>> testNotification(@RequestBody NotificationTestRequest request) {
        return Result.ok(taskService.testPush(request, StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 角色以 Sa-Token 的会话数据为准，和 StpInterfaceImpl 里给 admin 角色加的码一致
     */
    private boolean isAdmin() {
        return StpUtil.hasRole(RoleConstant.ADMIN);
    }
}

