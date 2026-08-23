package io.github.haishishushu.authcenter.business.support.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.haishishushu.authcenter.AuthCenterApplication;
import io.github.haishishushu.authcenter.business.support.testinfra.MySqlTestContainer;
import io.github.haishishushu.authcenter.business.support.web.RequestTraceFilter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 通过真实随机端口验证第一阶段安全白名单和默认拒绝策略。
 */
@SpringBootTest(
        classes = AuthCenterApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
class SecurityBaselineTest extends MySqlTestContainer {

    /** 使用 JDK HTTP 客户端访问真实内嵌服务器。 */
    private final HttpClient httpClient = HttpClient.newHttpClient();

    /** 用于校验安全过滤链直接输出的 JSON。 */
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    /** Spring Boot 测试启动后分配的随机端口。 */
    @LocalServerPort
    private int port;

    /** 验证存活探针无需身份即可访问。 */
    @Test
    void shouldAllowLivenessProbeWithoutAuthentication() throws Exception {
        HttpResponse<String> response = get("/actuator/health/liveness");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
        assertTraceHeader(response);
    }

    /** 验证就绪探针无需身份即可访问。 */
    @Test
    void shouldAllowReadinessProbeWithoutAuthentication() throws Exception {
        HttpResponse<String> response = get("/actuator/health/readiness");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
        assertTraceHeader(response);
    }

    /** 验证 health 根端点不在公开白名单中。 */
    @Test
    void shouldDenyRootHealthEndpointWithStableError() throws Exception {
        assertAccessDenied(get("/actuator/health"));
    }

    /** 验证未知路径在进入 Spring MVC 前就被拒绝。 */
    @Test
    void shouldDenyUnknownPathBeforeMvcHandling() throws Exception {
        assertAccessDenied(get("/not-found"));
    }

    /** 向当前随机端口发送 GET 请求。 */
    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /** 验证安全拒绝状态、响应格式及追踪信息。 */
    private void assertAccessDenied(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().firstValue("WWW-Authenticate")).isEmpty();
        assertThat(response.headers().firstValue("Content-Type").orElse(""))
                .startsWith("application/json");

        String traceId = assertTraceHeader(response);
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("code").asInt()).isEqualTo(40301);
        assertThat(body.get("message").asText()).isEqualTo("error");
        assertThat(body.get("data").get("detail").asText()).isEqualTo("访问被拒绝");
        assertThat(body.get("data").get("traceId").asText()).isEqualTo(traceId);
        assertThat(body.get("data").get("responseTime").asText())
                .matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        assertThat(body.size()).isEqualTo(3);
    }

    /** 验证响应包含格式正确的服务端 Trace ID。 */
    private String assertTraceHeader(HttpResponse<String> response) {
        String traceId = response.headers()
                .firstValue(RequestTraceFilter.TRACE_ID_HEADER)
                .orElse(null);
        assertThat(traceId).matches("[0-9a-f]{32}");
        return traceId;
    }
}
