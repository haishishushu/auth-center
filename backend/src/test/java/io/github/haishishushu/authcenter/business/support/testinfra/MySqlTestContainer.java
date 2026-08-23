package io.github.haishishushu.authcenter.business.support.testinfra;

import java.nio.file.Path;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * MySQL 8 + Redis 7 集成测试基座：单例容器 + ServiceConnection，
 * 所有需要真实数据库与缓存的测试继承本类共享同一组容器实例；
 * Secret 文件统一指向 target，避免污染工程目录。
 */
@SpringBootTest
public abstract class MySqlTestContainer {

    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("auth_center")
            .withUsername("auth_center")
            .withPassword("integration-test-only")
            .withUrlParam("connectionTimeZone", "UTC")
            // 集成测试始终从唯一的最新结构脚本创建临时空库。
            .withInitScript("db/migration/schema.sql");

    /** 与生产部署一致的 Redis 7 独占实例语义；无持久化需求。 */
    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = new GenericContainer<>(
            DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    static {
        MYSQL.start();
        REDIS.start();
    }

    /**
     * 测试专用 Secret 路径：与生产逻辑相同，但落盘位置在 target 下，
     * mvn clean 时随构建产物一并清理。
     */
    @DynamicPropertySource
    static void secretPaths(DynamicPropertyRegistry registry) {
        Path dir = Path.of("target", "test-secrets");
        registry.add("auth-center.secrets.jwt-key-dir", () -> dir.resolve("jwt").toString());
        registry.add("auth-center.secrets.jwt-key-password-file", () -> dir.resolve("jwt-key-password").toString());
        registry.add("auth-center.secrets.admin-api-key-file", () -> dir.resolve("admin-api-key").toString());
        registry.add("auth-center.secrets.pii-keyring-file", () -> dir.resolve("pii-keyring").toString());
        registry.add("auth-center.secrets.captcha-hmac-key-file",
                () -> dir.resolve("captcha-hmac-key").toString());
    }
}
