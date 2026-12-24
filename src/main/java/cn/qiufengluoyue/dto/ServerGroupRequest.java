package cn.qiufengluoyue.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.util.List;

/**
 * 服务器组新增 / 修改入参
 *
 * @author 索尔
 */
@Getter
@Setter
@ToString
public class ServerGroupRequest {

    /**
     * 主键，仅修改时使用
     */
    private Integer id;

    /**
     * 服务器组名称，必填
     */
    private String name;

    /**
     * 组内服务器地址及查询策略列表，必填且至少一条
     */
    private List<ServerTarget> serverIpList;

    /**
     * 备注，选填
     */
    private String remark;
}
