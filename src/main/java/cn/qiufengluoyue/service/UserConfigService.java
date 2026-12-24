package cn.qiufengluoyue.service;

import cn.qiufengluoyue.dto.UserConfigRequest;
import cn.qiufengluoyue.po.UserConfig;
import cn.qiufengluoyue.vo.UserConfigVO;
import com.baomidou.mybatisplus.spring.service.IService;

/**
 * 用户个人配置服务接口
 *
 * @author YJR
 */
public interface UserConfigService extends IService<UserConfig> {

    /**
     * 读取当前登录用户的配置（密钥仅返回是否已设置标记）
     */
    UserConfigVO getCurrentUserConfig();

    /**
     * 保存当前登录用户的配置（密钥留空则保留原值）
     */
    UserConfigVO saveCurrentUserConfig(UserConfigRequest request);

    /**
     * 按用户 id 查询配置，不存在时返回 null
     */
    UserConfig findByUserId(Integer userId);

    /**
     * 按用户 id 查询配置并解密敏感字段，不存在时返回 null
     */
    UserConfig findDecryptedByUserId(Integer userId);

    /**
     * 取任意一个已配置 cos_base_url 的配置，用于地图公共展示兜底
     */
    String findAnyCosBaseUrl();
}
