package cn.qiufengluoyue.po;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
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
 * 机器人所在群（群现状）表：一台机器人在一个群里只有一行
 * </p>
 * <p>
 * 这一行的内容全部来自 QQ WebSocket 网关下行的事件（{@code bot/QqBotRuntime}），
 * 事件体只有 openid，群名和成员数是事后打 {@code GET /v2/groups/{group_openid}/info} 补进来的快照。
 * 建表脚本 {@code docs/sql/bot_group_mysql.sql}。
 * </p>
 * <p>
 * 这张表<b>没有逻辑删除列</b>：机器人与群的关系由事件维护（退群置 {@code status=0}，
 * 重新被拉进群又把同一行置回 1），加一列 del 反而会让 {@code (bot_id, group_openid)} 唯一索引挡住重加。
 * </p>
 *
 * @author YJR
 */
@Getter
@Setter
@ToString
@Accessors(chain = true)
@TableName("bot_group")
public class BotGroup implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键 id
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 机器人 id，对应 bot_config.id
     */
    @TableField("bot_id")
    private Integer botId;

    /**
     * 群 openid，不是群号
     */
    @TableField("group_openid")
    private String groupOpenid;

    /**
     * 群名快照，回查群信息接口没有权限时为 null
     */
    @TableField("group_name")
    private String groupName;

    /**
     * 群成员数快照，拿不到时为 null（不用 0 冒充"这个群没人"）
     */
    @TableField("member_count")
    private Integer memberCount;

    /**
     * 机器人与群的关系：true-在群 false-已退群
     */
    @TableField("status")
    private Boolean status;

    /**
     * 入群时间，取 GROUP_ADD_ROBOT 事件的 timestamp
     */
    @TableField("join_time")
    private LocalDateTime joinTime;

    /**
     * 退群时间，取 GROUP_DEL_ROBOT 事件的 timestamp
     */
    @TableField("quit_time")
    private LocalDateTime quitTime;

    /**
     * 最近一次把机器人加入或移出群的那个群成员 openid
     */
    @TableField("op_member_openid")
    private String opMemberOpenid;

    /**
     * 群消息接收开关：true-开启 false-关闭 null-没收到过这两个事件，状态未知
     */
    @TableField("msg_receive")
    private Boolean msgReceive;

    /**
     * 这行怎么来的：EVENT-群事件 MESSAGE-群消息事件顺带记录 REFRESH-页面手动补录
     */
    @TableField("source")
    private String source;

    /**
     * 最后一次成功回查到群信息的时间
     */
    @TableField("info_sync_time")
    private LocalDateTime infoSyncTime;

    /**
     * 最后一次触发这条记录的事件名，排查用
     */
    @TableField("last_event_type")
    private String lastEventType;

    /**
     * 最后一次触发这条记录的事件 id（payload 的 id），排查 QQ 重复推送用
     */
    @TableField("last_event_id")
    private String lastEventId;

    /**
     * 首次记录到该群的时间；这列交给库的 DEFAULT CURRENT_TIMESTAMP，程序不写
     */
    @TableField(value = "create_time", insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createTime;

    /**
     * 最后一次状态变化的时间；这列是 ON UPDATE CURRENT_TIMESTAMP，所以同样不由程序写
     */
    @TableField(value = "update_time", insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updateTime;
}
