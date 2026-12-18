package cn.qiufengluoyue;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * @author YJR
 * @className 主入口
 * @description
 * @createTime 2026/1/26 16:45
 */
@EnableScheduling
@SpringBootApplication
// mapper 扫描
@MapperScan("cn.qiufengluoyue.mapper")
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }

}
