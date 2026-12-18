package cn.qiufengluoyue.mapper;

import cn.qiufengluoyue.po.TaskPushState;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * <p>
 * 任务推送去重状态 Mapper 接口
 * </p>
 *
 * @author 索尔
 */
@Mapper
public interface TaskPushStateMapper extends BaseMapper<TaskPushState> {
}
