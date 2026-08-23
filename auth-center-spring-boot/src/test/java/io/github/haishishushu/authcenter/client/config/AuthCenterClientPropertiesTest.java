package io.github.haishishushu.authcenter.client.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import io.github.haishishushu.authcenter.client.service.AccessControlAuthorizer;
import io.github.haishishushu.authcenter.client.service.AuthCenterAuthorizationClient;

/** Starter 配置前缀与字段绑定测试。 */
class AuthCenterClientPropertiesTest {

    // 自动装配以 Servlet Web 应用为条件，需使用模拟 Servlet 环境的 runner。
    private final WebApplicationContextRunner contextRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AuthCenterAutoConfiguration.class));

    /** 新配置结构必须能够完成属性绑定并启用自动装配。 */
    @Test
    void bindsAuthCenterServiceProperties() {
        contextRunner.withPropertyValues(
                        "auth-center-service.server-url=http://auth-center:8080",
                        "auth-center-service.api-key=test-permission-sync-key")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    AuthCenterClientProperties properties = context.getBean(AuthCenterClientProperties.class);
                    assertThat(properties.getServerUrl()).isEqualTo("http://auth-center:8080");
                    assertThat(properties.getApiKey()).isEqualTo("test-permission-sync-key");
                    assertThat(properties.getConnectTimeout()).isEqualTo(Duration.ofSeconds(2));
                    assertThat(properties.getReadTimeout()).isEqualTo(Duration.ofSeconds(3));
                    assertThat(context).hasSingleBean(AccessControlAuthorizer.class);
                    assertThat(context.getBean(AccessControlAuthorizer.class))
                            .isInstanceOf(AuthCenterAuthorizationClient.class);
                });
    }

    @Test
    void bindsCustomHttpTimeouts() {
        contextRunner.withPropertyValues(
                        "auth-center-service.server-url=http://auth-center:8080",
                        "auth-center-service.api-key=test-key",
                        "auth-center-service.connect-timeout=750ms",
                        "auth-center-service.read-timeout=1250ms")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    AuthCenterClientProperties properties = context.getBean(AuthCenterClientProperties.class);
                    assertThat(properties.getConnectTimeout()).isEqualTo(Duration.ofMillis(750));
                    assertThat(properties.getReadTimeout()).isEqualTo(Duration.ofMillis(1250));
                });
    }
}
