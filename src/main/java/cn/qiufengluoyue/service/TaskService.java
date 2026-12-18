package cn.qiufengluoyue.service;

import cn.qiufengluoyue.dto.NotificationTestRequest;
import cn.qiufengluoyue.dto.TaskRequest;
import cn.qiufengluoyue.po.Task;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.QqGroupVO;
import cn.qiufengluoyue.vo.QqMemberVO;
import cn.qiufengluoyue.vo.QqPushResultVO;
import cn.qiufengluoyue.vo.TaskVO;
import com.baomidou.mybatisplus.spring.service.IService;

import java.util.List;

/**
 * <p>
 * 定时任务 服务类
 * </p>
 *
 * @author YJR
 */
public interface TaskService extends IService<Task> {

    /**
     * 分页查询
     * <p>
     * 数据范围按登录人收口：管理员看全部，普通用户只看自己创建的（{@code create_user_id}）。
     * </p>
     *
     * @param id            任务 id，精确匹配，null 表示不限
     * @param name          任务名字，模糊匹配，空串表示不限
     * @param current       页码，从 1 开始
     * @param size          每页条数
     * @param currentUserId 当前登录用户 id，普通用户用它做归属过滤
     * @param admin         是否管理员
     */
    PageResult<TaskVO> pageQuery(Integer id, String name, long current, long size, Integer currentUserId, boolean admin);

    /**
     * 新增任务，创建人取当前登录用户
     *
     * @param currentUserId 当前登录用户 id
     * @param admin         是否管理员，决定能不能绑定别人创建的机器人
     */
    TaskVO create(TaskRequest request, Integer currentUserId, boolean admin);

    /**
     * 按 id 修改；非管理员只能改自己创建的
     *
     * @param currentUserId 当前登录用户 id
     * @param admin         是否管理员
     */
    TaskVO update(TaskRequest request, Integer currentUserId, boolean admin);

    /**
     * 按 id 逻辑删除；非管理员只能删自己创建的
     *
     * @param currentUserId 当前登录用户 id
     * @param admin         是否管理员
     */
    void remove(Integer id, Integer currentUserId, boolean admin);

    /**
     * 这个机器人「可选的群」列表
     * <p>
     * QQ 开放平台没有「获取机器人所在群列表」的接口（群相关的接口都要先知道 group_openid），
     * 所以这里的来源是：该机器人已经保存的任务里出现过的群，逐个再调一次群信息接口补群名。
     * 页面上第一次配置时列表是空的，需要手填 group_openid 并用 {@link #checkGroup} 校验。
     * </p>
     */
    List<QqGroupVO> selectableGroups(Integer botId, Integer currentUserId, boolean admin);

    /**
     * 校验一个 group_openid 对这个机器人是否可用，顺带把群名带回来给页面显示
     */
    QqGroupVO checkGroup(Integer botId, String groupOpenid, Integer currentUserId, boolean admin);

    /**
     * 取群成员，作为 @ 人员的候选项；默认优先读本地缓存，refresh=true 时强制回源 QQ 同步并落库
     *
     * @param limit   最多取多少条，接口单页 30 条，服务层会翻页凑
     * @param refresh 是否强制从 QQ 开放平台重新拉取
     */
    List<QqMemberVO> groupMembers(Integer botId, String groupOpenid, Integer limit, boolean refresh,
                                  Integer currentUserId, boolean admin);

    /**
     * 测试推送：按传入的通知目标逐个群发一条文本消息（带 @），把每个群的成功/失败原样返回
     */
    List<QqPushResultVO> testPush(NotificationTestRequest request, Integer currentUserId, boolean admin);
}
