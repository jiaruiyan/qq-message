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
 * 服务器组配置表
 * </p>
 *
 * @author 索尔
 */
@Getter
@Setter
@ToString
@Accessors(chain = true)
@TableName("server_group")
public class ServerGroup implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 服务器组名称
     */
    @TableField("name")
    private String name;

    /**
     * 组内服务器 IP 列表，JSON 数组字符串
     */
    @TableField("server_ip_list")
    private String serverIpList;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;

    /**
     * 创建用户 id
     */
    @TableField("create_user_id")
    private Integer createUserId;

    /**
     * 创建时间
     */
    @TableField("create_time")
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    @TableField("update_time")
    private LocalDateTime updateTime;
}
