package cn.qiufengluoyue.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * 地图信息新增 / 修改入参
 * <p>
 * 新增时 {@code id} 留空，修改时必带 id；图片先走上传签名接口传到 COS，
 * 再把返回的对象 key 放进 {@code imageKey} 一起提交。
 * </p>
 *
 * @author 索尔
 */
@Getter
@Setter
@ToString
public class MapInfoRequest {

    /**
     * 主键，仅修改时使用
     */
    private Integer id;

    /**
     * 地图名称（展示名），必填
     */
    private String name;

    /**
     * 地图英文名称，同一游戏内唯一，必填
     */
    private String englishName;

    /**
     * 地图图片 COS 对象 key，必填
     */
    private String imageKey;

    /**
     * 所属游戏，取值与 task.game_type 一致，必填
     */
    private Integer gameType;
}
