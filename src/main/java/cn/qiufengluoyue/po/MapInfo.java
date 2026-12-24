package cn.qiufengluoyue.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 地图信息表
 * </p>
 * <p>
 * 全局共享的字典数据：所有登录用户都能查看和选用，只有管理员维护。
 * 不设逻辑删除列，删掉即物理删行；任务里已经保存的地图名是字符串快照，不受影响。
 * </p>
 *
 * @author 索尔
 * @since 2026-12-09
 */
@Getter
@Setter
@ToString
@Accessors(chain = true)
@TableName("map_info")
public class MapInfo implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键 id
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 地图名称（展示名，如 沙漠 2）
     */
    @TableField("name")
    private String name;

    /**
     * 地图英文名称（如 de_dust2），同一游戏内唯一，任务里存的就是这个名字
     */
    @TableField("english_name")
    private String englishName;

    /**
     * 地图图片 COS 对象 key（不存完整 URL，访问地址按上传者的最新 COS_BASE_URL 动态拼接）
     */
    @TableField("image_key")
    private String imageKey;

    /**
     * 上传图片的用户 id，对应 user.id
     */
    @TableField("upload_user_id")
    private Integer uploadUserId;

    /**
     * 所属游戏，取值与 task.game_type 一致（cs2:1）
     */
    @TableField("game_type")
    private Integer gameType;

    /**
     * 创建时间，由数据库默认值填充
     */
    @TableField("create_time")
    private LocalDateTime createTime;

    /**
     * 更新时间，由数据库 ON UPDATE 维护
     */
    @TableField("update_time")
    private LocalDateTime updateTime;
}
