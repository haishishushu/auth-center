package io.github.haishishushu.authcenter.client.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Auth Center 远程鉴权客户端配置。 */
@Validated
@ConfigurationProperties(prefix = "auth-center-service")
public class AuthCenterClientProperties {

    /** 是否启用注解鉴权。 */
    private boolean enabled = true;

    /** 认证中心服务地址，例如 http://127.0.0.1:8080。 */
    @NotBlank(message = "auth-center-service.server-url 不能为空")
    private String serverUrl;

    /** 当前业务应用自己的 API Key，建议通过环境变量注入。 */
    @NotBlank(message = "auth-center-service.api-key 不能为空")
    private String apiKey;

    /** 与认证中心建立 HTTP 连接的超时时间，默认 2 秒，避免鉴权热路径无限阻塞业务线程。 */
    @NotNull
    private Duration connectTimeout = Duration.ofSeconds(2);

    /** 等待认证中心响应的读取超时时间，默认 3 秒，超时后按服务不可用处理。 */
    @NotNull
    private Duration readTimeout = Duration.ofSeconds(3);

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getServerUrl() {
        return serverUrl;
    }

    public void setServerUrl(String serverUrl) {
        this.serverUrl = serverUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public void setConnectTimeout(Duration connectTimeout) {
        this.connectTimeout = connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }

    public void setReadTimeout(Duration readTimeout) {
        this.readTimeout = readTimeout;
    }
}
