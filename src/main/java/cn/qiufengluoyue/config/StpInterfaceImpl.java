package cn.qiufengluoyue.config;

import cn.dev33.satoken.stp.StpInterface;
import cn.qiufengluoyue.common.RoleConstant;
import cn.qiufengluoyue.po.User;
import cn.qiufengluoyue.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Sa-Token 权限/角色数据源
 * <p>
 * Sa-Token 本身不查库，它在校验 @SaCheckRole / @SaCheckPermission 时
 * 回调这个接口取"某个 loginId 拥有哪些角色/权限"。
 * loginId 是 StpUtil.login(user.getId()) 时传进去的主键。
 * </p>
 *
 * @author YJR
 */
@Component
@RequiredArgsConstructor
public class StpInterfaceImpl implements StpInterface {

    private final UserService userService;

    /**
     * 角色列表：user.is_admin = 1 才有 admin 角色
     *
     * @param loginId   登录 id，这里是 user 表主键
     * @param loginType 账号类别，单账号体系下为 "login"
     */
    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        User user = findUser(loginId);
        if (user == null) {
            return Collections.emptyList();
        }
        List<String> roles = new ArrayList<>(2);
        // 所有登录用户都具备基础角色
        roles.add(RoleConstant.USER);
        if (Boolean.TRUE.equals(user.getIsAdmin())) {
            roles.add(RoleConstant.ADMIN);
        }
        return roles;
    }

    /**
     * 权限码列表：本项目暂未引入权限表，先返回空列表。
     * 后续若要用 @SaCheckPermission，在这里按角色/权限表查出权限码即可。
     */
    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        return Collections.emptyList();
    }

    /**
     * loginId 可能是 Integer/String，统一转成主键查库
     */
    private User findUser(Object loginId) {
        if (loginId == null) {
            return null;
        }
        try {
            return userService.getById(Integer.parseInt(loginId.toString()));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
