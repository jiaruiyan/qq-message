package cn.qiufengluoyue.vo;

import cn.qiufengluoyue.po.BotConfig;
import lombok.Getter;
import lombok.ToString;

import java.time.LocalDateTime;

/**
 * 机器人配置出参：不把逻辑删除标记等内部字段带出接口
 * <p>
 * 注意这里<b>没有 appSecret</b>：密钥只写不读，列表和详情都不回显，
 * 编辑时要换 secret 由用户重新填写，留空表示沿用原值。
 * </p>
 *
 * @author YJR
 */
@Getter
@ToString
public class BotConfigVO {

    /**
     * 机器人 id
     */
    private final Integer id;

    /**
     * 机器人名字
     */
    private final String name;

    /**
     * AppId
     */
    private final String appId;

    /**
     * 备注
     */
    private final String remark;

    /**
     * 创建人员 id
     */
    private final Integer createUserId;

    /**
     * 创建时间
     */
    private final LocalDateTime createTime;

    public BotConfigVO(BotConfig botConfig) {
        this.id = botConfig.getId();
        this.name = botConfig.getName();
        this.appId = botConfig.getAppId();
        this.remark = botConfig.getRemark();
        this.createUserId = botConfig.getCreateUserId();
        this.createTime = botConfig.getCreateTime();
    }
}
