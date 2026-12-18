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
 * 任务推送去重状态表
 * </p>
 * <p>
 * 按 {@code (task_id, server_addr)} 唯一记录每个推送任务在每台服务器上最近一次观测到的地图，
 * 避免同一服务器停留在同一张图时重复推送；当服务器切到其他地图后再切回目标地图时，
 * {@code lastMap} 发生变化，会再次触发推送。
 * </p>
 *
 * @author 索尔
 */
@Getter
@Setter
@ToString
@Accessors(chain = true)
@TableName("task_push_state")
public class TaskPushState implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 定时任务 id
     */
    @TableField("task_id")
    private Integer taskId;

    /**
     * 服务器地址（ip:port）
     */
    @TableField("server_addr")
    private String serverAddr;

    /**
     * 推送群 openid
     */
    @TableField("group_openid")
    private String groupOpenid;

    /**
     * 最近一次轮询观测到的地图名（包括非目标地图，用于检测切图后再切回）
     */
    @TableField("last_map")
    private String lastMap;

    /**
     * 最近一次实际触发推送的地图名
     */
    @TableField("last_push_map")
    private String lastPushMap;

    /**
     * 最近一次实际触发推送的时间
     */
    @TableField("last_push_time")
    private LocalDateTime lastPushTime;

    /**
     * 更新时间
     */
    @TableField("update_time")
    private LocalDateTime updateTime;
}
