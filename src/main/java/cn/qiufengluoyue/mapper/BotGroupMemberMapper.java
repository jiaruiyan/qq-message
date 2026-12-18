package cn.qiufengluoyue.mapper;

import cn.qiufengluoyue.po.BotGroupMember;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * <p>
 * 机器人所在群成员缓存 Mapper 接口
 * </p>
 *
 * @author 索尔
 */
@Mapper
public interface BotGroupMemberMapper extends BaseMapper<BotGroupMember> {
}
