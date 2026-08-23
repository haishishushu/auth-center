package io.github.haishishushu.authcenter.api.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.haishishushu.authcenter.business.rbac.service.SystemInitializationService;
import io.github.haishishushu.authcenter.business.auth.service.JwtTokenService;
import io.github.haishishushu.authcenter.business.support.cache.RedisKeys;
import io.github.haishishushu.authcenter.business.support.testinfra.MySqlTestContainer;

/**
 * 端到端认证流集成测试：使用真实 MySQL/Redis 容器与管理 Key，
 * 覆盖“登录 → 正常内省 → 改密 → 重登 → 内省 →
 * 刷新轮换 → 重放标记 COMPROMISED → 重登 → 登出失效”全链路。
 * 初始密码使用系统初始化服务公开常量，不在测试中重复维护明文。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthFlowTest extends MySqlTestContainer {

    /** 初始管理员密码。 */
    private static final String INITIAL_PASSWORD = SystemInitializationService.INITIAL_ADMIN_PASSWORD;

    /** 改密后的测试密码：优先环境变量，保证单例容器跨轮可重复。 */
    private static final String ROTATED_TEST_PASSWORD = System.getenv()
            .getOrDefault("AUTH_CENTER_TEST_ROTATED_PASSWORD", "Rotated-" + INITIAL_PASSWORD + "-2026");

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtTokenService jwtTokenService;

    @Autowired
    private StringRedisTemplate redisTemplate;

    /**
     * 登录令牌可直接访问业务接口；改密后旧会话失效，新密码登录令牌可正常内省。
     */
    @Test
    void fullAuthFlowFromInitialAdmin() throws Exception {
        String adminKey = Files.readString(Path.of("target/test-secrets/admin-api-key")).trim();
        String password = resolveUsablePassword(adminKey);

        // 1. 登录成功，拿到双 Token。
        JsonNode first = login(adminKey, password);
        String firstAccess = first.get("accessToken").asText();
        String firstRefresh = first.get("refreshToken").asText();
        assertThat(firstAccess).isNotBlank();
        assertThat(firstRefresh).isNotBlank();

        // 2. 登录成功后的令牌可立即通过内省与业务权限接口校验。
        assertThat(introspectActive(adminKey, firstAccess)).isTrue();
        int permissionStatus = exchange("/permission/userPermissions",
                headers(adminKey, firstAccess), HttpMethod.GET, null).getStatusCode().value();
        assertThat(permissionStatus).isEqualTo(200);

        // 3. 修改密码成功后旧会话全部撤销。
        int changed = exchange("/auth/password", headers(adminKey, firstAccess), HttpMethod.PUT,
                Map.of("oldPassword", password, "newPassword", ROTATED_TEST_PASSWORD))
                .getStatusCode().value();
        assertThat(changed).isEqualTo(200);
        assertThat(introspectActive(adminKey, firstAccess)).isFalse();

        // 4. 新密码登录后令牌仍可正常内省。
        JsonNode second = login(adminKey, ROTATED_TEST_PASSWORD);
        String secondAccess = second.get("accessToken").asText();
        String secondRefresh = second.get("refreshToken").asText();
        assertThat(introspectActive(adminKey, secondAccess)).isTrue();

        // 5. 刷新轮换：旧刷新令牌立即失效，重放触发 401。
        JsonNode rotated = refresh(adminKey, secondRefresh);
        assertThat(rotated.get("accessToken").asText()).isNotBlank();
        assertThat(refreshStatus(adminKey, secondRefresh)).isEqualTo(401);

        // 6. 轮换后旧访问令牌随会话 COMPROMISED 一并失效。
        assertThat(introspectActive(adminKey, secondAccess)).isFalse();

        // Redis 拒绝墓碑丢失后，MySQL 中的 COMPROMISED 状态仍必须阻止会话复活。
        String sid = jwtTokenService.verifyAccessToken(secondAccess,
                SystemInitializationService.ADMIN_APP_CODE).sid();
        redisTemplate.delete(RedisKeys.session(sid));
        assertThat(introspectActive(adminKey, secondAccess)).isFalse();

        // 7. 重新登录后登出：会话撤销，令牌失效且幂等。
        JsonNode third = login(adminKey, ROTATED_TEST_PASSWORD);
        String thirdAccess = third.get("accessToken").asText();
        assertThat(introspectActive(adminKey, thirdAccess)).isTrue();
        assertThat(exchange("/auth/logout", headers(adminKey, thirdAccess), HttpMethod.POST, null)
                .getStatusCode().value()).isEqualTo(200);
        assertThat(exchange("/auth/logout", headers(adminKey, thirdAccess), HttpMethod.POST, null)
                .getStatusCode().value()).isEqualTo(200);
        assertThat(introspectActive(adminKey, thirdAccess)).isFalse();
    }

    /**
     * 无效 API Key 统一 401，不进入业务处理。
     */
    @Test
    void invalidApiKeyIsRejectedBeforeBusiness() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-API-Key", "sk-" + "0".repeat(64));
        int status = rest.postForEntity("/auth/login",
                new HttpEntity<>(Map.of("username", "admin", "password", "whatever"), headers),
                String.class).getStatusCode().value();
        assertThat(status).isEqualTo(401);
    }

    /** 账号不存在与密码错误对外使用同一提示，避免暴露账号是否存在。 */
    @Test
    void invalidUsernameOrPasswordUsesSameUserFriendlyMessage() throws Exception {
        String adminKey = Files.readString(Path.of("target/test-secrets/admin-api-key")).trim();
        var response = exchange("/auth/login", headers(adminKey, null), HttpMethod.POST,
                Map.of("username", "not-found-user", "password", "incorrect-password"));

        assertThat(response.getStatusCode().value()).isEqualTo(401);
        JsonNode root = objectMapper.readTree(response.getBody());
        assertThat(root.get("code").asInt()).isEqualTo(40101);
        assertThat(root.get("data").get("detail").asText()).isEqualTo("账号或密码不正确");
    }

    /**
     * 解析当前可用密码，保证测试在容器跨轮复用时仍能登录。
     */
    private String resolveUsablePassword(String adminKey) throws Exception {
        String usable = null;
        for (String candidate : List.of(INITIAL_PASSWORD, ROTATED_TEST_PASSWORD)) {
            try {
                login(adminKey, candidate);
                usable = candidate;
                break;
            } catch (AssertionError ignored) {
                // 尝试下一个候选密码。
            }
        }
        assertThat(usable).as("至少一个候选密码可用").isNotNull();
        return usable;
    }

    private JsonNode login(String adminKey, String password) throws Exception {
        String body = exchange("/auth/login", headers(adminKey, null), HttpMethod.POST,
                Map.of("username", SystemInitializationService.INITIAL_ADMIN_USERNAME, "password", password))
                .getBody();
        JsonNode root = objectMapper.readTree(body);
        assertThat(root.get("code").asInt()).isEqualTo(200);
        return root.get("data");
    }

    private JsonNode refresh(String adminKey, String refreshToken) throws Exception {
        HttpHeaders headers = headers(adminKey, null);
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + refreshToken);
        org.springframework.http.ResponseEntity<String> entity =
                exchange("/auth/refresh", headers, HttpMethod.POST, null);
        String body = entity.getBody();
        JsonNode root = objectMapper.readTree(body);
        assertThat(root.get("code").asInt()).isEqualTo(200);
        return root.get("data");
    }

    private int refreshStatus(String adminKey, String refreshToken) {
        HttpHeaders headers = headers(adminKey, null);
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + refreshToken);
        org.springframework.http.ResponseEntity<String> entity =
                exchange("/auth/refresh", headers, HttpMethod.POST, null);
        return entity.getStatusCode().value();
    }

    private boolean introspectActive(String adminKey, String accessToken) throws Exception {
        HttpHeaders headers = headers(adminKey, null);
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
        String body = exchange("/auth/introspect", headers, HttpMethod.POST, null).getBody();
        JsonNode root = objectMapper.readTree(body);
        assertThat(root.get("code").asInt()).isEqualTo(200);
        return root.get("data").get("active").asBoolean();
    }

    private HttpHeaders headers(String adminKey, String bearer) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-API-Key", adminKey);
        if (bearer != null) {
            headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
        }
        return headers;
    }

    private <T> org.springframework.http.ResponseEntity<String> exchange(
            String path, HttpHeaders headers, HttpMethod method, T body) {
        return rest.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }
}
