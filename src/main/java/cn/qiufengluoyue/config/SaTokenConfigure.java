package cn.qiufengluoyue.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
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
     * 放行路径：登录、注册等无需登录态的入口
     */
    private static final String[] WHITE_LIST = {
            "/auth/login",
            "/auth/register",
            // 全局异常处理入口，避免未登录时异常页也被拦
            "/error",
            // 随后端打包的前端静态资源与 SPA 页面路由
            "/",
            "/index.html",
            "/favicon.ico",
            "/assets/**",
            "/login",
            "/bot-config",
            "/map",
            "/server-group",
            "/task",
            "/push-fail-log"
    };

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 注册 Sa-Token 拦截器：除白名单外，所有路径都要求已登录
        registry.addInterceptor(new SaInterceptor(handle -> SaRouter.match("/**")
                        .notMatch(WHITE_LIST)
                        .check(r -> StpUtil.checkLogin())))
                .addPathPatterns("/**");
    }
}
