package cn.qiufengluoyue.service;

import cn.qiufengluoyue.dto.MapInfoRequest;
import cn.qiufengluoyue.po.MapInfo;
import cn.qiufengluoyue.vo.MapInfoVO;
import cn.qiufengluoyue.vo.PageResult;
import com.baomidou.mybatisplus.spring.service.IService;

import java.util.List;

/**
 * <p>
 * 地图信息 服务类
 * </p>
 * <p>
 * 数据全局共享：查询对所有登录用户开放，增删改由控制器做管理员校验。
 * </p>
 *
 * @author 索尔
 */
public interface MapInfoService extends IService<MapInfo> {

    /**
     * 分页查询
     *
     * @param keyword  关键词，同时模糊匹配地图名称和英文名，空串表示不限
     * @param gameType 所属游戏，null 表示不限
     * @param current  页码，从 1 开始
     * @param size     每页条数
     */
    PageResult<MapInfoVO> pageQuery(String keyword, Integer gameType, long current, long size);

    /**
     * 下拉选项：按游戏过滤，按名称排序；任务表单据此限制只能选已配置的地图
     *
     * @param gameType 所属游戏，null 表示全部
     */
    List<MapInfoVO> options(Integer gameType);

    /**
     * 新增地图；同一游戏下英文名不能重复
     */
    MapInfoVO create(MapInfoRequest request);

    /**
     * 按 id 修改地图；同一游戏下英文名不能和其它记录重复
     */
    MapInfoVO update(MapInfoRequest request);

    /**
     * 按 id 物理删除。任务里保存的是地图名字符串快照，不受影响
     */
    void remove(Integer id);
}
