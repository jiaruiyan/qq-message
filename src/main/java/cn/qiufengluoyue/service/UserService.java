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
}
