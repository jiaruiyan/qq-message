package cn.qiufengluoyue.service;

import cn.qiufengluoyue.po.BotGroupMember;
import cn.qiufengluoyue.vo.QqMemberVO;
import com.baomidou.mybatisplus.spring.service.IService;

import java.util.List;

/**
 * <p>
 * 机器人所在群成员缓存 服务类
 * </p>
 *
 * @author 索尔
 */
public interface BotGroupMemberService extends IService<BotGroupMember> {

    /**
     * 读取本地缓存的非机器人群成员列表
     */
    List<QqMemberVO> listCached(Integer botId, String groupOpenid, int limit);

    /**
     * 将从 QQ 拉取到的最新群成员列表同步落库（增量更新已有成员，清理已退群的 SYNC 记录）
     */
    void syncMembers(Integer botId, String groupOpenid, List<QqMemberVO> remoteMembers);

    /**
     * 从群 @ 机器人消息中自动记录发送者 member_openid（若已存在则不覆盖 SYNC 的昵称/角色信息）
     */
    void recordFromMessage(Integer botId, String groupOpenid, String memberOpenid);
}
