package io.github.haishishushu.authcenter.business.support.startup;

import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationFailedEvent;
import org.springframework.context.ApplicationListener;

/**
 * 启动失败中文诊断日志。
 * 该监听器由启动入口手动注册，因此即使 Spring 容器尚未完整刷新也能输出提示。
 */
public class StartupFailureLogListener implements ApplicationListener<ApplicationFailedEvent> {

    private static final Logger log = LoggerFactory.getLogger(StartupFailureLogListener.class);

    @Override
    public void onApplicationEvent(ApplicationFailedEvent event) {
        Throwable rootCause = rootCause(event.getException());
        String reason = safeMessage(rootCause);
        String searchableText = exceptionText(event.getException());

        if (containsMysqlFailure(searchableText)) {
            log.error("启动环境检测 | 组件=MySQL 状态=失败 建议=请确认 Docker Desktop 中 auth-center-mysql 已启动，"
                    + "并且 3307 端口未被其他 MySQL 占用 原因={}", reason);
        }
        if (containsRedisFailure(searchableText)) {
            log.error("启动环境检测 | 组件=Redis 状态=失败 建议=请确认 Docker Desktop 中 auth-center-redis 已启动，"
                    + "并且 6379 端口未被其他 Redis 占用 原因={}", reason);
        }
        if (containsPortBindingFailure(searchableText)) {
            int port = resolveServerPort(event);
            log.error("启动环境检测 | 组件=Web端口 状态=失败 地址=127.0.0.1:{} "
                    + "建议=请停止占用该端口的旧后端进程，或临时通过 SERVER_PORT 修改端口 原因={}", port, reason);
        }

        log.error("服务启动失败 | 服务=鉴权中台服务 原因={}", reason);
    }

    private static boolean containsMysqlFailure(String text) {
        return text.contains("mysql")
                || text.contains("jdbc")
                || text.contains("hikari")
                || text.contains("script statement failed")
                || text.contains("bad sql grammar")
                || text.contains("communications link failure");
    }

    private static boolean containsRedisFailure(String text) {
        return text.contains("redis") || text.contains("lettuce");
    }

    private static boolean containsPortBindingFailure(String text) {
        return text.contains("address already in use")
                || text.contains("port 8080 was already in use")
                || text.contains("failed to start bean 'webserverstartstop'");
    }

    private static int resolveServerPort(ApplicationFailedEvent event) {
        if (event.getApplicationContext() == null) {
            return 8080;
        }
        return event.getApplicationContext().getEnvironment()
                .getProperty("server.port", Integer.class, 8080);
    }

    private static String exceptionText(Throwable throwable) {
        StringBuilder text = new StringBuilder();
        Throwable current = throwable;
        while (current != null) {
            text.append(current.getClass().getName()).append(' ');
            if (current.getMessage() != null) {
                text.append(current.getMessage()).append(' ');
            }
            current = current.getCause();
        }
        return text.toString().toLowerCase(Locale.ROOT);
    }

    private static Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static String safeMessage(Throwable throwable) {
        String message = throwable.getMessage();
        return message == null || message.isBlank()
                ? throwable.getClass().getSimpleName()
                : message.replaceAll("\\s+", " ");
    }
}
