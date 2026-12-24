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
 * 用户
 * </p>
 *
 * @author 秋风落月
 * @since 2026-10-12
 */
@Getter
@Setter
@ToString
@TableName("user")
@Accessors(chain = true)
public class User implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 账号
     */
    @TableField("account")
    private String account;

    /**
     * 密码
     */
    @TableField("password")
    private String password;

    /**
     * 是否为管理员
     */
    @TableField("is_admin")
    private Boolean isAdmin;

    /**
     * 是否启用：1-启用 0-禁用
     */
    @TableField("enabled")
    private Boolean enabled;

    /**
     * 昵称
     */
    @TableField("name")
    private String name;

    /**
     * qq号码
     */
    @TableField("qq")
    private String qq;

    /**
     * 电话号码
     */
    @TableField("phone")
    private String phone;

    /**
     * 创建时间
     */
    @TableField("create_time")
    private LocalDateTime createTime;
}
