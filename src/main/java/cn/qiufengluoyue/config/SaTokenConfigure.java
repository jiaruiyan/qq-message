package cn.qiufengluoyue.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sa-Token 拦截器配置：替代原来手写的 LoginHandlerInterceptor
 * <p>
 * 说明：这里用官方推荐的 SaInterceptor + SaRouter 声明式鉴权，
 * 不需要自己写 Filter 判断 token。isAnnotation=true（默认）时
 * Controller 上的 @SaCheckRole / @SaCheckLogin 等注解也会一并生效。
 * </p>
 *
 * @author YJR
 */
@Configuration
public class SaTokenConfigure implements WebMvcConfigurer {

    /**
     * 放行路径：登录、注册等无需登录态的接口
     */
    private static final String[] API_WHITE_LIST = {
            "/api/auth/login",
            "/api/auth/register",
            "/api/auth/status"
    };

    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        // 所有 @RestController 统一挂载在 /api 下，避免与前端 Vue Router SPA 页面路由重名冲突
        configurer.addPathPrefix("/api", HandlerTypePredicate.forAnnotation(RestController.class));
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 仅对 /api/** 接口强制校验登录态；SPA 页面路由与静态资源直接放行
        registry.addInterceptor(new SaInterceptor(handle -> SaRouter.match("/api/**")
                        .notMatch(API_WHITE_LIST)
                        .check(r -> StpUtil.checkLogin())))
                .addPathPatterns("/api/**");
    }
}
