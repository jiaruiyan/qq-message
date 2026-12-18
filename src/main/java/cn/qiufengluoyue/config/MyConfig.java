package cn.qiufengluoyue.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * @author YJR
 * @className MyConfig
 * @description
 * @createTime 2026/1/26 19:09
 */
@Configuration
public class MyConfig implements WebMvcConfigurer {
    // 登录态拦截已改由 Sa-Token 负责，见 SaTokenConfigure（SaInterceptor + SaRouter 白名单），
    // 这里不再手写 LoginHandlerInterceptor。

    /**
     * 允许的跨域来源，逗号分隔，在 application.yml 中通过 app.cors.allowed-origins 配置。
     * 默认 "*" 表示全部放行（仅适合开发期模板）；生产环境务必改成具体的前端域名列表。
     */
    @Value("${app.cors.allowed-origins:*}")
    private String allowedOrigins;

    /**
     * 全局跨域配置
     * @param registry CorsRegistry参数
     */
    @Override
    public void addCorsMappings(CorsRegistry registry){
        registry
                // 项目中所有接口都支持跨域
                .addMapping("/**")
                // 前端哪些域名可以跨域（通过配置注入，支持 * 通配）
                .allowedOriginPatterns(allowedOrigins.split(","))
                // 允许所有请求方式
                .allowedMethods("GET", "HEAD", "POST", "PUT", "DELETE", "OPTIONS")
                // 自己的的项目需要带cookie凭证
                .allowCredentials(true)
                //跨域允许时间
                .maxAge(3600)
                // 允许的请求头
                .allowedHeaders("*");
    }
}
