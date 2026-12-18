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
 * 机器人所在群成员缓存表
 * </p>
 *
 * @author 索尔
 */
@Getter
@Setter
@ToString
@Accessors(chain = true)
@TableName("bot_group_member")
public class BotGroupMember implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    @TableField("bot_id")
    private Integer botId;

    @TableField("group_openid")
    private String groupOpenid;

    @TableField("member_openid")
    private String memberOpenid;

    @TableField("username")
    private String username;

    @TableField("member_role")
    private String memberRole;

    @TableField("is_bot")
    private Boolean isBot;

    @TableField("source")
    private String source;

    @TableField("sync_time")
    private LocalDateTime syncTime;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;
}
