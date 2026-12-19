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
 * 推送失败日志表
 *
 * @author YJR
 */
@Getter
@Setter
@ToString
@TableName("push_fail_log")
@Accessors(chain = true)
public class PushFailLog implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final String TYPE_TASK = "TASK";
    public static final String TYPE_TEST = "TEST";

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("create_user_id")
    private Integer createUserId;

    @TableField("bot_id")
    private Integer botId;

    @TableField("bot_name")
    private String botName;

    @TableField("task_id")
    private Integer taskId;

    @TableField("task_name")
    private String taskName;

    @TableField("push_type")
    private String pushType;

    @TableField("group_openid")
    private String groupOpenid;

    @TableField("group_name")
    private String groupName;

    @TableField("server_addr")
    private String serverAddr;

    @TableField("server_name")
    private String serverName;

    @TableField("map_name")
    private String mapName;

    @TableField("error_msg")
    private String errorMsg;

    @TableField("create_time")
    private LocalDateTime createTime;
}
