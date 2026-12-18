package cn.qiufengluoyue.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * 机器人配置新增 / 修改入参
 * <p>
 * 新增时 {@code id} 留空，修改时必带 id。
 * </p>
 *
 * @author YJR
 */
@Getter
@Setter
@ToString
public class BotConfigRequest {

    /**
     * 主键，仅修改时使用
     */
    private Integer id;

    /**
     * 机器人名字，必填
     */
    private String name;

    /**
     * AppId，必填且在未删除的记录内唯一
     */
    private String appId;

    /**
     * AppSecret：新增必填；修改时留空表示沿用库里的原值（出参不再回显这列）
     */
    private String appSecret;

    /**
     * 备注
     */
    private String remark;
}
