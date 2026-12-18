package cn.qiufengluoyue.common;

/**
 * 角色常量：sa-token 的角色码，与 StpInterfaceImpl 中返回的列表保持一致
 *
 * @author YJR
 */
public final class RoleConstant {

    /**
     * 普通用户，注册接口默认角色
     */
    public static final String USER = "user";

    /**
     * 管理员，对应 user.is_admin = 1
     */
    public static final String ADMIN = "admin";

    private RoleConstant() {
        // 常量类不允许实例化
    }
}
