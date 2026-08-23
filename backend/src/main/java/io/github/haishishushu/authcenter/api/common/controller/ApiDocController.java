package io.github.haishishushu.authcenter.api.common.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 接口文档入口适配。
 * Knife4j 默认入口是 /doc.html；项目对外统一展示 /docs.html，便于和启动日志保持一致。
 */
@Controller
public class ApiDocController {

    /**
     * 访问 /docs.html 时转发到 Knife4j 页面，浏览器入口保持项目统一约定。
     *
     * @return Knife4j 默认文档页面转发地址
     */
    @GetMapping("/docs.html")
    public String docs() {
        return "forward:/doc.html";
    }

    /**
     * 浏览器会自动请求网站图标；当前服务没有定制图标时返回空响应，避免静态资源缺失刷异常堆栈。
     *
     * @return 空响应
     */
    @GetMapping("/favicon.ico")
    public ResponseEntity<Void> favicon() {
        return ResponseEntity.noContent().build();
    }
}
