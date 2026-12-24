package cn.qiufengluoyue.service;

import cn.qiufengluoyue.dto.CreateUserRequest;
import cn.qiufengluoyue.po.User;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.UserVO;
import com.baomidou.mybatisplus.spring.service.IService;

/**
 * <p>
 * 用户 服务类
 * </p>
 *
 * @author 秋风落月
 * @since 2026-10-12
 */
public interface UserService extends IService<User> {

    /**
     * 分页查询用户列表
     */
    PageResult<UserVO> pageQuery(String keyword, long current, long size);

    /**
     * 管理员新建用户
     */
    UserVO createUser(CreateUserRequest request);

    /**
     * 启用或禁用用户
     */
    void updateStatus(Integer userId, boolean enabled, Integer operatorId);

    /**
     * 调整用户管理员角色
     */
    void updateRole(Integer userId, boolean admin, Integer operatorId);

    /**
     * 管理员重置用户密码
     */
    void resetPassword(Integer userId, String newPassword);
}
