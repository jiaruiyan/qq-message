package cn.qiufengluoyue.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 密码编码器配置
 * <p>
 * 只用 spring-security-crypto 里的 BCrypt，没有引入 spring-boot-starter-security，
 * 因此不会带来 Security 的过滤器链和默认登录页，鉴权仍然完全交给 Sa-Token。
 * </p>
 *
 * @author YJR
 */
@Configuration
public class PasswordConfig {

    /**
     * BCrypt 自带随机盐并写入哈希串，所以库里只需要 password 一列；
     * 哈希固定 60 字符，建表时该列长度至少 60。
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
