package cn.qiufengluoyue.controller;

import cn.qiufengluoyue.common.Result;
import cn.qiufengluoyue.dto.UserConfigRequest;
import cn.qiufengluoyue.service.UserConfigService;
import cn.qiufengluoyue.vo.UserConfigVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户个人配置接口（每位登录用户仅能查看与修改自己的 COS / Steam 配置）
 *
 * @author YJR
 */
@RestController
@RequestMapping("/user-config")
@RequiredArgsConstructor
public class UserConfigController {

    private final UserConfigService userConfigService;

    /**
     * 获取当前登录用户的配置（密钥仅返回是否已设置标记）
     */
    @GetMapping
    public Result<UserConfigVO> current() {
        return Result.ok(userConfigService.getCurrentUserConfig());
    }

    /**
     * 保存当前登录用户的配置
     */
    @PutMapping
    public Result<UserConfigVO> save(@RequestBody UserConfigRequest request) {
        return Result.ok(userConfigService.saveCurrentUserConfig(request));
    }
}
