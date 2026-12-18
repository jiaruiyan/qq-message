package cn.qiufengluoyue.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 机器人配置表
 * </p>
 *
 * @author 秋风落月
 * @since 2026-10-12
 */
@Getter
@Setter
@ToString
@Accessors(chain = true)
@TableName("bot_config")
public class BotConfig implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 机器人id
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 机器人名字
     */
    @TableField("name")
    private String name;

    /**
     * 是否删除：全局逻辑删除字段名配的是 is_delete，这张表叫 del，
     * 所以必须显式标注 @TableLogic 才会走逻辑删除（查询自动追加 del = 0）
     */
    @TableLogic
    @TableField("del")
    private Boolean del;

    /**
     * AppId
     */
    @TableField("app_id")
    private String appId;

    /**
     * AppSecret
     */
    @TableField("app_secret")
    private String appSecret;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;

    /**
     * 创建人员id
     */
    @TableField("create_user_id")
    private Integer createUserId;

    /**
     * 创建时间
     */
    @TableField("create_time")
    private LocalDateTime createTime;
}
