package io.github.haishishushu.authcenter.api.bff.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.haishishushu.authcenter.business.auth.service.CaptchaService;
import io.github.haishishushu.authcenter.business.rbac.service.SystemInitializationService;
import io.github.haishishushu.authcenter.business.support.testinfra.MySqlTestContainer;

/**
 * 管理端 BFF 会话端到端集成测试：真实 MySQL/Redis 容器上覆盖
 * “CSRF → 验证码 → Cookie 登录 → 当前会话 → 管理 Key 服务端注入 →
 * 刷新轮换 → 登出清理”全链路，以及非法 Origin、缺失 CSRF、验证码
 * 一次性消费。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BffSessionFlowTest extends MySqlTestContainer {

    private static final String INITIAL_PASSWORD = SystemInitializationService.INITIAL_ADMIN_PASSWORD;

    private static final String ROTATED_TEST_PASSWORD = System.getenv()
            .getOrDefault("AUTH_CENTER_TEST_ROTATED_PASSWORD", "Rotated-" + INITIAL_PASSWORD + "-2026");

    private static final String RESET_TEST_PASSWORD = "Reset-" + INITIAL_PASSWORD + "-2026";

    /** 测试直连后端（无 /api 反向代理），Cookie Path 必须退化为 /。 */
    @DynamicPropertySource
    static void bffProps(DynamicPropertyRegistry registry) {
        registry.add("auth-center.bff.cookie-path-prefix", () -> "/");
        registry.add("auth-center.bff.captcha-enabled", () -> true);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CaptchaService captchaService;

    /**
     * BFF 主链路：CSRF → 验证码 → 登录写 HttpOnly Cookie（响应体无 Token）→
     * 当前会话 → 浏览器无 API Key 访问管理 API（伪造 Key 被覆盖）→
     * 刷新轮换 → 登出清理；验证码一次性消费；CSRF 与 Origin 拦截。
     */
    @Test
    void fullBffSessionFlow() throws Exception {
        CookieJar jar = new CookieJar();
        String origin = origin();

        // 1. 获取 CSRF Token（写可读 XSRF-TOKEN Cookie）。
        int csrfStatus = status(exchange(HttpMethod.GET, "/bff/session/csrf", jar, origin, null, null));
        assertThat(csrfStatus).isEqualTo(200);
        assertThat(jar.get("XSRF-TOKEN")).isNotBlank();

        // 2. 获取验证码：答案不返回；服务端直接生成拿明文用于测试。
        CaptchaService.CaptchaData captcha = captchaService.generate("127.0.0.1");
        assertThat(captcha.imageData()).startsWith("iVBOR"); // PNG Base64 头。
        assertThat(captcha.expiresIn()).isEqualTo(30); // application.yml 的验证码时效。

        // 3. CSRF 缺失与非法 Origin 拦截。
        HttpHeaders noCsrf = new HttpHeaders();
        noCsrf.setContentType(MediaType.APPLICATION_JSON);
        noCsrf.set("Cookie", jar.cookieHeader());
        assertThat(rest.exchange(url("/bff/session/login"), HttpMethod.POST,
                new HttpEntity<>("{}", noCsrf), String.class).getStatusCode().value()).isEqualTo(403);
        HttpHeaders badOrigin = new HttpHeaders();
        badOrigin.setContentType(MediaType.APPLICATION_JSON);
        badOrigin.set("Cookie", jar.cookieHeader());
        badOrigin.set("X-XSRF-TOKEN", jar.get("XSRF-TOKEN"));
        badOrigin.set("Origin", "http://evil.example.com");
        assertThat(rest.exchange(url("/bff/session/login"), HttpMethod.POST,
                new HttpEntity<>("{}", badOrigin), String.class).getStatusCode().value()).isEqualTo(403);

        // 4. 错误验证码 → 400/40003，且该验证码已消费。
        assertThat(postLogin(jar, origin, captcha.captchaId(), "WRONG").getStatusCode().value())
                .isEqualTo(400);
        assertThat(postLogin(jar, origin, captcha.captchaId(), captcha.code())
                .getStatusCode().value()).isEqualTo(400);

        // 5. 正确凭证登录成功：响应体无 Token，Cookie 为 HttpOnly。
        String password = resolveUsablePassword(jar, origin);
        CaptchaService.CaptchaData fresh = captchaService.generate("127.0.0.1");
        var login = postLogin(jar, origin, fresh.captchaId(), fresh.code(), password);
        assertThat(login.getStatusCode().value()).isEqualTo(200);
        JsonNode data = objectMapper.readTree(login.getBody()).get("data");
        assertThat(data.get("status").asText()).isEqualTo("SESSION_ESTABLISHED");
        assertThat(data.get("user").get("username").asText())
                .isEqualTo(SystemInitializationService.INITIAL_ADMIN_USERNAME);
        assertThat(login.getBody()).doesNotContain("accessToken").doesNotContain("refreshToken");
        assertThat(jar.get("AUTH_CENTER_ACCESS_TOKEN")).isNotBlank();
        assertThat(jar.get("AUTH_CENTER_REFRESH_TOKEN")).isNotBlank();
        assertThat(login.getHeaders().get(HttpHeaders.SET_COOKIE).toString())
                .contains("AUTH_CENTER_ACCESS_TOKEN").contains("HttpOnly")
                .contains("AUTH_CENTER_REFRESH_TOKEN").contains("HttpOnly")
                .contains("SameSite=Strict");

        // 6. 当前会话查询：访问 Cookie 三层验证后返回本人信息。
        var me = exchange(HttpMethod.GET, "/bff/session/me", jar, origin, null, null);
        assertThat(me.getStatusCode().value()).isEqualTo(200);
        assertThat(objectMapper.readTree(me.getBody()).get("data").get("username").asText())
                .isEqualTo(SystemInitializationService.INITIAL_ADMIN_USERNAME);
        assertThat(objectMapper.readTree(me.getBody()).get("data").get("roles").toString())
                .contains(SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_CODE);

        // 7. 头像选择后可单字段立即保存，随后查询会话应返回持久化头像。
        String avatar = "data:image/jpg;base64,iVBORw0KGgo=";
        String normalizedAvatar = "data:image/jpeg;base64,iVBORw0KGgo=";
        var updateAvatar = exchange(HttpMethod.PUT, "/bff/session/me", jar, origin, null,
                Map.of("avatarBase64", avatar));
        assertThat(updateAvatar.getStatusCode().value()).isEqualTo(200);
        var meAfterAvatarUpdate = exchange(HttpMethod.GET, "/bff/session/me", jar, origin, null, null);
        assertThat(objectMapper.readTree(meAfterAvatarUpdate.getBody())
                .get("data").get("avatarBase64").asText()).isEqualTo(normalizedAvatar);

        var invalidAvatar = exchange(HttpMethod.PUT, "/bff/session/me", jar, origin, null,
                Map.of("avatarBase64", "data:image/svg+xml;base64,PHN2Zz48L3N2Zz4="));
        assertThat(invalidAvatar.getStatusCode().value()).isEqualTo(400);

        // 8. 浏览器不携带 API Key 也能访问管理 API；伪造 Key 被服务端覆盖。
        HttpHeaders forged = new HttpHeaders();
        forged.set("Cookie", jar.cookieHeader());
        forged.set("X-API-Key", "sk-" + "0".repeat(64));
        forged.set("X-XSRF-TOKEN", jar.get("XSRF-TOKEN"));
        forged.set("Origin", origin);
        var admin = rest.exchange(url("/admin/apps?page=1&pageSize=5"), HttpMethod.GET,
                new HttpEntity<>(null, forged), String.class);
        assertThat(admin.getStatusCode().value()).isEqualTo(200);

        // 9. 刷新：无 CSRF 拒绝；携带 CSRF 成功并轮换 Cookie。
        HttpHeaders refreshNoCsrf = new HttpHeaders();
        refreshNoCsrf.set("Cookie", jar.cookieHeader());
        refreshNoCsrf.set("Origin", origin);
        assertThat(rest.exchange(url("/bff/session/refresh"), HttpMethod.POST,
                new HttpEntity<>(null, refreshNoCsrf), String.class).getStatusCode().value()).isEqualTo(403);
        // RS256 签名确定且载荷秒级精度：同一秒内重签的访问令牌字符串可能
        // 相同，轮换断言使用携带唯一 jti 的刷新令牌。
        String oldRefresh = jar.get("AUTH_CENTER_REFRESH_TOKEN");
        var refresh = exchange(HttpMethod.POST, "/bff/session/refresh", jar, origin, null, null);
        assertThat(refresh.getStatusCode().value()).isEqualTo(200);
        assertThat(refresh.getHeaders().get(HttpHeaders.SET_COOKIE).toString())
                .contains("AUTH_CENTER_ACCESS_TOKEN").contains("AUTH_CENTER_REFRESH_TOKEN");
        assertThat(jar.get("AUTH_CENTER_REFRESH_TOKEN")).isNotEqualTo(oldRefresh);

        // 10. 登出：删除全部认证 Cookie；同一 Cookie 集合重复提交保持幂等。
        String cookiesBeforeLogout = jar.cookieHeader();
        String csrfBeforeLogout = jar.get("XSRF-TOKEN");
        var logout = exchange(HttpMethod.POST, "/bff/session/logout", jar, origin, null, null);
        assertThat(logout.getStatusCode().value()).isEqualTo(200);
        assertThat(logout.getHeaders().get(HttpHeaders.SET_COOKIE).toString()).contains("Max-Age=0");
        HttpHeaders repeatLogout = new HttpHeaders();
        repeatLogout.set("Cookie", cookiesBeforeLogout);
        repeatLogout.set("X-XSRF-TOKEN", csrfBeforeLogout);
        repeatLogout.set("Origin", origin);
        assertThat(rest.exchange(url("/bff/session/logout"), HttpMethod.POST,
                new HttpEntity<>(null, repeatLogout), String.class)
                .getStatusCode().value()).isEqualTo(200);
    }

    /**
     * 解析当前可用管理员密码并保证会话不受限：
     * 依次尝试候选密码；登录成功但受限（必须先改密）时立即改密并重登。
     */
    private String resolveUsablePassword(CookieJar jar, String origin) {
        ensureCsrf(jar, origin);
        for (String candidate : List.of(INITIAL_PASSWORD, ROTATED_TEST_PASSWORD, RESET_TEST_PASSWORD)) {
            CaptchaService.CaptchaData captcha = captchaService.generate("127.0.0.1");
            var response = postLogin(jar, origin, captcha.captchaId(), captcha.code(), candidate);
            if (!isEstablished(response)) {
                jar.clearAuth();
                continue;
            }
            if (status(exchange(HttpMethod.GET, "/admin/apps?page=1&pageSize=1",
                    jar, origin, null, null)) == 200) {
                return candidate;
            }
            // 受限会话：改为稳定密码后重新登录（受限令牌只允许改密与登出）。
            String stable = candidate.equals(ROTATED_TEST_PASSWORD) ? RESET_TEST_PASSWORD
                    : ROTATED_TEST_PASSWORD;
            CaptchaService.CaptchaData changeCaptcha = captchaService.generate("127.0.0.1");
            postLogin(jar, origin, changeCaptcha.captchaId(), changeCaptcha.code(), candidate);
            var changed = exchange(HttpMethod.PUT, "/auth/password", jar, origin, null,
                    Map.of("oldPassword", candidate, "newPassword", stable));
            assertThat(changed.getStatusCode().value()).isEqualTo(200);
            jar.clearAuth();
            CaptchaService.CaptchaData reloginCaptcha = captchaService.generate("127.0.0.1");
            var relogin = postLogin(jar, origin, reloginCaptcha.captchaId(),
                    reloginCaptcha.code(), stable);
            assertThat(isEstablished(relogin)).isTrue();
            return stable;
        }
        throw new IllegalStateException("无法解析可用管理员密码");
    }

    /**
     * 确保会话 Jar 已持有 CSRF Token（登录前必须获取）。
     */
    private void ensureCsrf(CookieJar jar, String origin) {
        if (jar.get("XSRF-TOKEN") == null) {
            assertThat(status(exchange(HttpMethod.GET, "/bff/session/csrf", jar, origin, null, null)))
                    .isEqualTo(200);
        }
    }

    private boolean isEstablished(org.springframework.http.ResponseEntity<String> response) {
        try {
            return response.getStatusCode().value() == 200 && "SESSION_ESTABLISHED".equals(
                    objectMapper.readTree(response.getBody()).get("data").get("status").asText());
        } catch (Exception exception) {
            return false;
        }
    }

    private org.springframework.http.ResponseEntity<String> postLogin(CookieJar jar, String origin,
                                                                      String captchaId, String code)
            throws Exception {
        return postLogin(jar, origin, captchaId, code, null);
    }

    private org.springframework.http.ResponseEntity<String> postLogin(CookieJar jar, String origin,
                                                                      String captchaId, String code,
                                                                      String password) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Cookie", jar.cookieHeader());
        headers.set("X-XSRF-TOKEN", jar.get("XSRF-TOKEN") == null ? "" : jar.get("XSRF-TOKEN"));
        headers.set("Origin", origin);
        Map<String, String> body = new LinkedHashMap<>();
        body.put("username", SystemInitializationService.INITIAL_ADMIN_USERNAME);
        body.put("password", password == null ? "whatever-password" : password);
        body.put("captchaId", captchaId);
        body.put("captchaCode", code);
        org.springframework.http.ResponseEntity<String> response = rest.postForEntity(
                url("/bff/session/login"), new HttpEntity<>(body, headers), String.class);
        jar.absorb(response.getHeaders().get(HttpHeaders.SET_COOKIE));
        return response;
    }

    private org.springframework.http.ResponseEntity<String> exchange(HttpMethod method, String path,
                                                                     CookieJar jar, String origin,
                                                                     String query, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Cookie", jar.cookieHeader());
        headers.set("X-XSRF-TOKEN", jar.get("XSRF-TOKEN") == null ? "" : jar.get("XSRF-TOKEN"));
        headers.set("Origin", origin);
        org.springframework.http.ResponseEntity<String> response = rest.exchange(
                url(path + (query == null ? "" : query)), method,
                new HttpEntity<>(body, headers), String.class);
        jar.absorb(response.getHeaders().get(HttpHeaders.SET_COOKIE));
        return response;
    }

    private int status(org.springframework.http.ResponseEntity<String> entity) {
        return entity.getStatusCode().value();
    }

    private String url(String path) {
        return "http://127.0.0.1:" + port + path;
    }

    private String origin() {
        return "http://127.0.0.1:" + port;
    }

    /**
     * 简单 Cookie 容器：解析 Set-Cookie 并回放 Cookie 请求头。
     */
    private static final class CookieJar {

        private final Map<String, String> cookies = new LinkedHashMap<>();

        String get(String name) {
            return cookies.get(name);
        }

        void clearAuth() {
            cookies.remove("AUTH_CENTER_ACCESS_TOKEN");
            cookies.remove("AUTH_CENTER_REFRESH_TOKEN");
        }

        void absorb(List<String> setCookies) {
            if (setCookies == null) {
                return;
            }
            for (String header : setCookies) {
                String pair = header.split(";")[0];
                int eq = pair.indexOf('=');
                if (eq > 0) {
                    String value = pair.substring(eq + 1);
                    // Max-Age=0 的清理响应移除对应 Cookie。
                    if (header.contains("Max-Age=0")) {
                        cookies.remove(pair.substring(0, eq));
                    } else {
                        cookies.put(pair.substring(0, eq), value);
                    }
                }
            }
        }

        String cookieHeader() {
            StringBuilder builder = new StringBuilder();
            for (Map.Entry<String, String> entry : cookies.entrySet()) {
                if (builder.length() > 0) {
                    builder.append("; ");
                }
                builder.append(entry.getKey()).append('=').append(entry.getValue());
            }
            return builder.toString();
        }
    }
}
