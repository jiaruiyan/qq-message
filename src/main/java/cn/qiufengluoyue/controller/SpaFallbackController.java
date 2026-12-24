package cn.qiufengluoyue.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 前端 Vue Router History 模式兜底转发：
 * 当前端静态资源打进 resources/static 后，浏览器直接访问或刷新页面路由时转发到 index.html。
 *
 * @author 索尔
 */
@Controller
public class SpaFallbackController {

    @GetMapping({
            "/",
            "/login",
            "/bot-config",
            "/map",
            "/server-group",
            "/task",
            "/push-fail-log",
            "/user-config",
            "/user"
    })
    public String index() {
        return "forward:/index.html";
    }
}
