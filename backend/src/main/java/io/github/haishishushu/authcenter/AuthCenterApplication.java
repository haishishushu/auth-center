package io.github.haishishushu.authcenter;

import io.github.haishishushu.authcenter.business.support.startup.StartupFailureLogListener;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 鉴权中台后端服务启动入口。
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class AuthCenterApplication {

    /**
     * 启动 Spring Boot 应用并初始化 Web 容器。
     *
     * @param args 命令行启动参数
     */
    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(AuthCenterApplication.class);
        application.addListeners(new StartupFailureLogListener());
        application.run(args);
    }
}
