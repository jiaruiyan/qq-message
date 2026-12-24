package cn.qiufengluoyue.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.util.List;

/**
 * 定时任务新增 / 修改入参
 * <p>
 * 新增时 {@code id} 留空，修改时必带 id。创建人、创建时间、逻辑删除标记都不在这里，
 * 一律由服务层按登录态写入，避免前端自报归属。
 * </p>
 * <p>
 * 三个列表（IP、地图、通知配置）入参都是结构化对象，服务层序列化后才落库，
 * 页面不再往文本框里拼分隔符。
 * </p>
 *
 * @author YJR
 */
@Getter
@Setter
@ToString
public class TaskRequest {

    /**
     * 主键，仅修改时使用
     */
    private Integer id;

    /**
     * 任务名字，必填
     */
    private String name;

    /**
     * 是否启用，必填（库里这列是 NOT NULL）
     */
    private Boolean enable;

    /**
     * 定时执行表达式，必填；列名沿用库里的 corn（建表时就拼成了 corn）
     */
    private String corn;

    /**
     * 所属游戏，必填，cs2 对应 1
     */
    private Integer gameType;

    /**
     * 需要查询的服务器地址及查询策略列表，与 serverGroupIdList 至少填一项；入库时是 JSON 数组
     */
    private List<ServerTarget> serverIpList;

    /**
     * 绑定的服务器组 id 列表，与 serverIpList 并行存在，执行时取并集
     */
    private List<Integer> serverGroupIdList;

    /**
     * 需要查询的地图名列表，必填且至少一条，同上
     */
    private List<String> mapNameList;

    /**
     * 通知配置，按群一条一项；绑定了机器人就必填且至少一个群，@ 人员选填
     */
    private List<NotificationTarget> notificationList;

    /**
     * 绑定的机器人 id，必填且要在 bot_config 里存在；
     * 非管理员只能绑自己创建的机器人
     */
    private Integer botId;
}
