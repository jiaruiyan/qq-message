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
 * 定时任务表
 * </p>
 *
 * @author 秋风落月
 * @since 2026-10-12
 */
@Getter
@Setter
@ToString
@TableName("task")
@Accessors(chain = true)
public class Task implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 任务id
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 任务名字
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
     * 是否启用
     */
    @TableField("enable")
    private Boolean enable;

    /**
     * 定时任务执行时间表达式
     */
    @TableField("corn")
    private String corn;

    /**
     * 创建用户id
     */
    @TableField("create_user_id")
    private Integer createUserId;

    /**
     * 所属游戏
cs2:1
     */
    @TableField("game_type")
    private Integer gameType;

    /**
     * 需要查询的ip列表，库里存 JSON 数组字符串，如 ["1.2.3.4:27015"]
     */
    @TableField("server_ip_list")
    private String serverIpList;

    /**
     * 绑定的服务器组 id 列表，JSON 数组字符串，如 [1, 2]；与 serverIpList 并行存在，执行时取并集
     */
    @TableField("server_group_id_list")
    private String serverGroupIdList;

    /**
     * 需要查询游戏对应的地图名字，同样存 JSON 数组字符串
     */
    @TableField("map_name_list")
    private String mapNameList;

    /**
     * 绑定机器人id
     */
    @TableField("bot_id")
    private Integer botId;

    /**
     * 通知配置，JSON 数组，元素形如
     * {notificationGroup:"群openid", notification:1, notificationUser:["成员openid"]}
     * 列是 longtext not null，没有配置时存空数组 "[]"
     */
    @TableField("notification_list")
    private String notificationList;

    /**
     * 最近一次执行时间
     */
    @TableField("last_run_time")
    private LocalDateTime lastRunTime;

    /**
     * 最近一次执行状态：SUCCESS / WARN / ERROR
     */
    @TableField("last_run_status")
    private String lastRunStatus;

    /**
     * 最近一次执行结果说明
     */
    @TableField("last_run_msg")
    private String lastRunMsg;

    /**
     * 创建时间
     */
    @TableField("create_time")
    private LocalDateTime createTime;
}
