package cn.qiufengluoyue.vo;

import cn.qiufengluoyue.dto.ServerTarget;
import cn.qiufengluoyue.po.ServerGroup;
import cn.qiufengluoyue.util.JsonUtil;
import lombok.Getter;
import lombok.ToString;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 服务器组出参
 *
 * @author 索尔
 */
@Getter
@ToString
public class ServerGroupVO {

    private final Integer id;

    private final String name;

    private final List<ServerTarget> serverIpList;

    private final String remark;

    private final Integer createUserId;

    private final LocalDateTime createTime;

    private final LocalDateTime updateTime;

    public ServerGroupVO(ServerGroup group) {
        this.id = group.getId();
        this.name = group.getName();
        this.serverIpList = JsonUtil.readServerTargets(group.getServerIpList());
        this.remark = group.getRemark();
        this.createUserId = group.getCreateUserId();
        this.createTime = group.getCreateTime();
        this.updateTime = group.getUpdateTime();
    }
}
