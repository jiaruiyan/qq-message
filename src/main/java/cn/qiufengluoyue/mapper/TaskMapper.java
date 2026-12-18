package cn.qiufengluoyue.mapper;

import cn.qiufengluoyue.po.Task;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * <p>
 * 定时任务表 Mapper 接口
 * </p>
 *
 * @author 秋风落月
 * @since 2026-10-12
 */
@Mapper
public interface TaskMapper extends BaseMapper<Task> {

}
