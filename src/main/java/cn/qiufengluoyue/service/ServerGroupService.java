package cn.qiufengluoyue.service;

import cn.qiufengluoyue.dto.ServerGroupRequest;
import cn.qiufengluoyue.po.ServerGroup;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.ServerGroupVO;
import com.baomidou.mybatisplus.spring.service.IService;

import java.util.List;

/**
 * <p>
 * 服务器组配置 服务类
 * </p>
 *
 * @author 索尔
 */
public interface ServerGroupService extends IService<ServerGroup> {

    /**
     * 分页查询服务器组；非管理员只看自己创建的
     */
    PageResult<ServerGroupVO> pageQuery(String keyword, long current, long size,
                                        Integer currentUserId, boolean admin);

    /**
     * 任务配置下拉选用的服务器组列表；非管理员只看自己创建的
     */
    List<ServerGroupVO> options(Integer currentUserId, boolean admin);

    ServerGroupVO create(ServerGroupRequest request, Integer currentUserId);

    ServerGroupVO update(ServerGroupRequest request, Integer currentUserId, boolean admin);

    void remove(Integer id, Integer currentUserId, boolean admin);
}
