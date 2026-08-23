package io.github.haishishushu.authcenter.business.support.startup;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ansi.AnsiColor;
import org.springframework.boot.ansi.AnsiOutput;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * 启动环境检测：在业务初始化前验证关键基础设施是否可用。
 * 失败时主动输出中文日志，避免启动异常只剩第三方英文堆栈。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnProperty(prefix = "auth-center.startup-check", name = "enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class StartupEnvironmentChecker implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StartupEnvironmentChecker.class);

    /** JDBC 连接有效性检测超时，保持短等待，避免启动时长时间卡住。 */
    private static final int MYSQL_VALIDATION_TIMEOUT_SECONDS = 2;

    private final DataSource dataSource;

    private final RedisConnectionFactory redisConnectionFactory;

    @Value("${spring.datasource.url}")
    private String datasourceUrl;

    @Value("${spring.data.redis.host}")
    private String redisHost;

    @Value("${spring.data.redis.port}")
    private int redisPort;

    @Override
    public void run(ApplicationArguments args) {
        checkMysql();
        checkRedis();
    }

    /** 验证 MySQL 可以建立真实连接，确保后续权限、会话、审计表都能访问。 */
    private void checkMysql() {
        long start = System.nanoTime();
        String address = simplifyJdbcUrl(datasourceUrl);
        try (Connection connection = dataSource.getConnection()) {
            if (!connection.isValid(MYSQL_VALIDATION_TIMEOUT_SECONDS)) {
                throw new IllegalStateException("连接已建立，但 MySQL 有效性校验未通过");
            }
            address = simplifyJdbcUrl(connection.getMetaData().getURL());
            logStartupCheckPassed("MySQL", address, elapsedMillis(start));
        } catch (SQLException | RuntimeException exception) {
            log.error("启动环境检测 | 组件=MySQL 状态=失败 地址={} 建议=请确认 Docker Desktop 中 auth-center-mysql 已启动，"
                            + "并且 3307 端口未被其他 MySQL 占用 原因={}",
                    address, safeMessage(exception));
            throw new IllegalStateException("启动环境检测失败：MySQL 无法连接", exception);
        }
    }

    /** 验证 Redis PING 可以得到响应，确保验证码、CSRF、会话缓存等功能可用。 */
    private void checkRedis() {
        long start = System.nanoTime();
        String address = redisAddress();
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            String pong = connection.ping();
            if (!"PONG".equalsIgnoreCase(pong)) {
                throw new IllegalStateException("Redis PING 响应异常：" + pong);
            }
            logStartupCheckPassed("Redis", address, elapsedMillis(start));
        } catch (RuntimeException exception) {
            log.error("启动环境检测 | 组件=Redis 状态=失败 地址={} 建议=请确认 Docker Desktop 中 auth-center-redis 已启动，"
                            + "并且 6379 端口未被其他 Redis 占用 原因={}",
                    address, safeMessage(exception));
            throw new IllegalStateException("启动环境检测失败：Redis 无法连接", exception);
        }
    }

    /** 在控制台中以绿色突出显示通过的启动依赖检测结果。 */
    private static void logStartupCheckPassed(String component, String address, long elapsedMillis) {
        String message = "启动环境检测 | 组件=" + component
                + " 状态=通过 地址=" + address
                + " 耗时=" + elapsedMillis + "ms";
        log.info("{}", AnsiOutput.toString(AnsiColor.BRIGHT_GREEN, message, AnsiColor.DEFAULT));
    }

    private String redisAddress() {
        if (redisConnectionFactory instanceof LettuceConnectionFactory lettuceConnectionFactory) {
            return lettuceConnectionFactory.getHostName() + ":" + lettuceConnectionFactory.getPort();
        }
        return redisHost + ":" + redisPort;
    }

    private static long elapsedMillis(long startNanos) {
        return Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
    }

    private static String simplifyJdbcUrl(String jdbcUrl) {
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            return "未配置";
        }
        int queryIndex = jdbcUrl.indexOf('?');
        return queryIndex >= 0 ? jdbcUrl.substring(0, queryIndex) : jdbcUrl;
    }

    private static String safeMessage(Throwable throwable) {
        String message = throwable.getMessage();
        return message == null || message.isBlank()
                ? throwable.getClass().getSimpleName()
                : message.replaceAll("\\s+", " ");
    }
}
