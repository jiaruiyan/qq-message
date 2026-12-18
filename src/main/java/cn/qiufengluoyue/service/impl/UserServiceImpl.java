package cn.qiufengluoyue.service.impl;

import cn.qiufengluoyue.po.User;
import cn.qiufengluoyue.mapper.UserMapper;
import cn.qiufengluoyue.service.UserService;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

/**
 * <p>
 * 用户 服务实现类
 * </p>
 *
 * @author 秋风落月
 * @since 2026-10-12
 */
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements UserService {

}
