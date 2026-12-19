package cn.qiufengluoyue.controller;

import cn.dev33.satoken.stp.StpUtil;
import cn.qiufengluoyue.common.Result;
import cn.qiufengluoyue.common.RoleConstant;
import cn.qiufengluoyue.service.PushFailLogService;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.PushFailLogOptionsVO;
import cn.qiufengluoyue.vo.PushFailLogVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 推送失败日志管理接口
 * <p>
 * 登录即可访问；数据范围在服务层收口：
 * 管理员可查看所有人员的失败日志并按人员筛选，普通用户只可查看和清理自己名下的日志。
 * </p>
 *
 * @author YJR
 */
@RestController
@RequestMapping("/push-fail-log")
@RequiredArgsConstructor
public class PushFailLogController {

    private final PushFailLogService pushFailLogService;

    /**
     * 分页查询推送失败日志
     */
    @GetMapping("/page")
    public Result<PageResult<PushFailLogVO>> page(@RequestParam(required = false) Integer userId,
                                                  @RequestParam(required = false) Integer botId,
                                                  @RequestParam(required = false) Integer taskId,
                                                  @RequestParam(required = false) String pushType,
                                                  @RequestParam(required = false) String keyword,
                                                  @RequestParam(defaultValue = "1") long current,
                                                  @RequestParam(defaultValue = "10") long size) {
        return Result.ok(pushFailLogService.pageQuery(
                userId, botId, taskId, pushType, keyword, current, size,
                StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 获取筛选项候选（人员列表仅管理员可见，机器人与任务列表按登录人收口）
     */
    @GetMapping("/options")
    public Result<PushFailLogOptionsVO> options() {
        return Result.ok(pushFailLogService.filterOptions(StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    /**
     * 删除单条失败日志
     */
    @DeleteMapping("/{id}")
    public Result<Void> remove(@PathVariable Long id) {
        pushFailLogService.remove(id, StpUtil.getLoginIdAsInt(), isAdmin());
        return Result.ok();
    }

    /**
     * 按当前筛选条件批量清理日志（普通用户仅清理本人名下匹配的记录）
     */
    @DeleteMapping("/clear")
    public Result<Integer> clear(@RequestParam(required = false) Integer userId,
                                 @RequestParam(required = false) Integer botId,
                                 @RequestParam(required = false) Integer taskId,
                                 @RequestParam(required = false) String pushType,
                                 @RequestParam(required = false) String keyword) {
        return Result.ok(pushFailLogService.clear(
                userId, botId, taskId, pushType, keyword,
                StpUtil.getLoginIdAsInt(), isAdmin()));
    }

    private boolean isAdmin() {
        return StpUtil.hasRole(RoleConstant.ADMIN);
    }
}
