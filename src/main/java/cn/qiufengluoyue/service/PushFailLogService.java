package cn.qiufengluoyue.service;

import cn.qiufengluoyue.dto.NotificationTarget;
import cn.qiufengluoyue.po.BotConfig;
import cn.qiufengluoyue.po.PushFailLog;
import cn.qiufengluoyue.po.Task;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.PushFailLogOptionsVO;
import cn.qiufengluoyue.vo.PushFailLogVO;
import com.baomidou.mybatisplus.spring.service.IService;

/**
 * 推送失败日志 服务接口
 *
 * @author YJR
 */
public interface PushFailLogService extends IService<PushFailLog> {

    /**
     * 记录定时任务推送失败（内部吞掉写库异常，不影响主调度线程）
     */
    void recordTaskFail(Task task,
                        String botName,
                        NotificationTarget target,
                        String serverAddr,
                        String serverName,
                        String mapName,
                        String errorMsg);

    /**
     * 记录测试推送失败（内部吞掉写库异常，不影响测试结果返回）
     */
    void recordTestFail(Integer createUserId,
                        BotConfig bot,
                        Task task,
                        NotificationTarget target,
                        String errorMsg);

    /**
     * 分页查询推送失败日志；管理员可查看全部并按 userId 筛选，普通用户固定只查本人记录
     */
    PageResult<PushFailLogVO> pageQuery(Integer userId,
                                        Integer botId,
                                        Integer taskId,
                                        String pushType,
                                        String keyword,
                                        long current,
                                        long size,
                                        Integer currentUserId,
                                        boolean admin);

    /**
     * 获取当前登录人可见的筛选下拉选项（管理员额外包含人员列表）
     */
    PushFailLogOptionsVO filterOptions(Integer currentUserId, boolean admin);

    /**
     * 按 id 删除单条日志；非管理员只能删除自己名下的记录
     */
    void remove(Long id, Integer currentUserId, boolean admin);

    /**
     * 按当前筛选条件清理日志（普通用户仅清理本人范围内匹配的记录）
     *
     * @return 实际清理条数
     */
    int clear(Integer userId,
              Integer botId,
              Integer taskId,
              String pushType,
              String keyword,
              Integer currentUserId,
              boolean admin);
}
