package cn.qiufengluoyue.service;

import cn.qiufengluoyue.po.BotGroup;
import cn.qiufengluoyue.vo.BotGroupVO;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.QqGroupVO;
import com.baomidou.mybatisplus.spring.service.IService;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 机器人所在群 服务类
 * <p>
 * 这张表的数据不是人工录的，是 QQ WebSocket 网关下行的群事件写进来的
 * （{@code bot/QqBotEventBinder} 收到 GROUP_ADD_ROBOT 之类的事件后调用这里的 record* 方法），
 * 所以这里只暴露「按事件改状态」和「给人看的查询」两类口子，没有新增/删除接口。
 * </p>
 *
 * @author YJR
 */
public interface BotGroupService extends IService<BotGroup> {

    /**
     * 分页查询机器人在的群
     *
     * @param botId    只看这台机器人的群，null 表示不限（管理员）
     * @param keyword  群名模糊查询，空串表示不限
     * @param status   true-只看在群 false-只看已退群 null-不限
     * @param currentUserId / admin 数据范围：普通用户只能看到自己创建的机器人的群
     */
    PageResult<BotGroupVO> pageQuery(Integer botId, String keyword, Boolean status, long current, long size,
                                     Integer currentUserId, boolean admin);

    /**
     * 这台机器人当前在的群，给「选择通知群」的下拉用；不看分页，按入群时间倒序
     */
    List<BotGroupVO> listActive(Integer botId, Integer currentUserId, boolean admin);

    /**
     * 按 (botId, groupOpenid) 找一行，不存在返回 null
     */
    BotGroup findByBotAndOpenid(Integer botId, String groupOpenid);

    /**
     * 机器人被拉进群：没有这行就插一行，有就把状态改回在群并刷新入群时间
     *
     * @param eventTime GROUP_ADD_ROBOT 事件体里的 timestamp（已换成本地时间）
     */
    BotGroup recordJoin(Integer botId, String groupOpenid, String opMemberOpenid, LocalDateTime eventTime,
                        String eventType, String eventId);

    /**
     * 机器人被移出群：置 status=0、记退群时间，不删行（历史关系要留着，重新被拉进群时复用同一行）
     */
    BotGroup recordQuit(Integer botId, String groupOpenid, String opMemberOpenid, LocalDateTime eventTime,
                        String eventType, String eventId);

    /**
     * 从群消息事件里顺带发现一个群：机器人可能在事件接入之前就已经在群里了，
     * 这时补一行只知道 openid 的记录，等回查群信息再补名字
     *
     * @param source 记到 source 列的来源标记，正常是 MESSAGE
     */
    BotGroup recordSeen(Integer botId, String groupOpenid, String source, String eventType, String eventId);

    /**
     * 群管理员开/关「接收群消息」（GROUP_MSG_RECEIVE / GROUP_MSG_REJECT）
     */
    BotGroup markMsgReceive(Integer botId, String groupOpenid, boolean receive, String opMemberOpenid,
                            String eventType, String eventId);

    /**
     * 把回查到的群信息快照写回去：群名、成员数、同步时间
     * <p>
     * QQ 的群信息接口是白名单能力，可能只回个空体，那时各列保持原值，只把 info_sync_time 推进，
     * 页面据此显示"群名未同步"而不是"没查过"。
     * </p>
     */
    void syncGroupInfo(Integer botId, String groupOpenid, QqGroupVO info);

    /**
     * 页面上手动「重新拉群信息」：打一次 {@code GET /v2/groups/{group_openid}/info} 并落库
     *
     * @throws cn.qiufengluoyue.common.BizException 记录不存在、越权、或 QQ 那边报错
     */
    BotGroupVO refresh(Integer id, Integer currentUserId, boolean admin);
}
