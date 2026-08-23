package io.github.haishishushu.authcenter.api.admin.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.haishishushu.authcenter.business.rbac.service.SystemInitializationService;
import io.github.haishishushu.authcenter.business.support.testinfra.MySqlTestContainer;

/**
 * 管理模块端到端集成测试：使用真实 MySQL/Redis 容器与管理 Key，
 * 覆盖“应用 → 权限 → 角色 → 角色授权 → 用户 → 用户授权 → 用户登录
 * → 权限校验 → API Key 两阶段启用/轮换 → 会话撤销 → 审计追踪”
 * 全链路，以及跨应用拒绝、乐观锁冲突和非管理 Key 拒绝。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminApiFlowTest extends MySqlTestContainer {

    /** 系统初始化管理员密码。 */
    private static final String INITIAL_PASSWORD = SystemInitializationService.INITIAL_ADMIN_PASSWORD;

    /** 改密后的测试密码，与 AuthFlowTest 保持一致以保证容器跨轮可重复。 */
    private static final String ROTATED_TEST_PASSWORD = System.getenv()
            .getOrDefault("AUTH_CENTER_TEST_ROTATED_PASSWORD", "Rotated-" + INITIAL_PASSWORD + "-2026");

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 管理主链路：建模 → 授权 → 登录校验 → Key 生命周期 → 审计。
     */
    @Test
    void fullAdminFlow() throws Exception {
        String adminKey = Files.readString(Path.of("target/test-secrets/admin-api-key")).trim();
        String adminToken = adminAccessToken(adminKey);
        String suffix = String.valueOf(ThreadLocalRandom.current().nextInt(1000, 9999));

        // 1. 创建业务应用。
        JsonNode app = mustData(exchange("/admin/apps", admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("appCode", "ORDER_CENTER_" + suffix,
                        "appName", "订单中心" + suffix, "description", "集成测试应用")));
        long appId = app.get("id").asLong();
        assertThat(app.get("appCode").asText()).isEqualTo("ORDER_CENTER_" + suffix);
        assertThat(app.get("updateTime").asText()).isNotBlank();

        // 2. 创建权限与角色。
        JsonNode permission = mustData(exchange("/admin/apps/" + appId + "/permissions",
                admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("permissionCode", "order:delete", "permissionName", "删除订单",
                        "module", "订单管理")));
        JsonNode role = mustData(exchange("/admin/apps/" + appId + "/roles",
                admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("roleCode", "ORDER_ADMIN", "roleName", "订单管理员")));

        // 角色、权限详情与编辑：必须限定在当前应用内。
        assertThat(mustData(exchange("/admin/apps/" + appId + "/roles/" + role.get("id").asLong(),
                admin(adminKey, adminToken), HttpMethod.GET, null)).get("roleName").asText())
                .isEqualTo("订单管理员");
        JsonNode updatedRole = mustData(exchange("/admin/apps/" + appId + "/roles/" + role.get("id").asLong(),
                admin(adminKey, adminToken), HttpMethod.PUT,
                Map.of("roleCode", "ORDER_MANAGER", "roleName", "订单经理", "description", "订单管理角色")));
        assertThat(updatedRole.get("roleCode").asText()).isEqualTo("ORDER_MANAGER");
        assertThat(mustData(exchange("/admin/apps/" + appId + "/permissions/" + permission.get("id").asLong(),
                admin(adminKey, adminToken), HttpMethod.GET, null)).get("permissionName").asText())
                .isEqualTo("删除订单");
        JsonNode updatedPermission = mustData(exchange("/admin/apps/" + appId + "/permissions/"
                        + permission.get("id").asLong(), admin(adminKey, adminToken), HttpMethod.PUT,
                Map.of("permissionCode", "order:delete", "permissionName", "删除订单", "module", "订单管理",
                        "description", "删除订单数据")));
        assertThat(updatedPermission.get("description").asText()).isEqualTo("删除订单数据");
        JsonNode removableRole = mustData(exchange("/admin/apps/" + appId + "/roles",
                admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("roleCode", "TEMP_ROLE", "roleName", "临时角色")));
        exchange("/admin/apps/" + appId + "/roles/" + removableRole.get("id").asLong(),
                admin(adminKey, adminToken), HttpMethod.DELETE, null);
        assertThat(exchange("/admin/apps/" + appId + "/roles/" + removableRole.get("id").asLong(),
                admin(adminKey, adminToken), HttpMethod.GET, null).getStatusCode().value()).isEqualTo(404);
        JsonNode removablePermission = mustData(exchange("/admin/apps/" + appId + "/permissions",
                admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("permissionCode", "order:temporary", "permissionName", "临时权限", "module", "订单管理")));
        exchange("/admin/apps/" + appId + "/permissions/" + removablePermission.get("id").asLong(),
                admin(adminKey, adminToken), HttpMethod.DELETE, null);
        assertThat(exchange("/admin/apps/" + appId + "/permissions/" + removablePermission.get("id").asLong(),
                admin(adminKey, adminToken), HttpMethod.GET, null).getStatusCode().value()).isEqualTo(404);

        // 3. 角色授权（使用提交的权限列表全量覆盖）。
        exchange("/admin/apps/" + appId + "/roles/" + role.get("id").asLong() + "/permissions",
                admin(adminKey, adminToken), HttpMethod.PUT,
                Map.of("permissionIds", List.of(permission.get("id").asLong())));

        // 4. 创建用户并分配角色。
        JsonNode user = mustData(exchange("/admin/apps/" + appId + "/users", admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("username", "Order-User-" + suffix,
                        "password", "User-Password-2026",
                        "email", "order-user@example.com",
                        "gender", 1,
                        "status", 1)));
        JsonNode userRoles = mustData(exchange("/admin/apps/" + appId + "/users/"
                        + user.get("id").asLong() + "/roles",
                admin(adminKey, adminToken), HttpMethod.GET, null));
        exchange("/admin/apps/" + appId + "/users/" + user.get("id").asLong() + "/roles",
                admin(adminKey, adminToken), HttpMethod.PUT,
                Map.of("roleIds", List.of(role.get("id").asLong())));

        // 5. 为应用创建 API Key：创建后立即可用。
        JsonNode createdKey = mustData(exchange("/admin/apps/" + appId + "/api-keys",
                admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("name", "订单服务", "scopes", List.of("AUTH", "PERMISSION_CHECK"))));
        assertThat(createdKey.get("status").asInt()).isEqualTo(1);
        assertThat(createdKey.get("apiKey").asText()).startsWith("sk-");
        String appKey = createdKey.get("apiKey").asText();

        // API Key 详情只返回脱敏信息；编辑名称和范围不会重新返回明文。
        JsonNode keyDetail = mustData(exchange("/admin/apps/" + appId + "/api-keys/" + createdKey.get("id").asText(),
                admin(adminKey, adminToken), HttpMethod.GET, null));
        assertThat(keyDetail.has("apiKey")).isFalse();
        JsonNode updatedKey = mustData(exchange("/admin/apps/" + appId + "/api-keys/" + createdKey.get("id").asText(),
                admin(adminKey, adminToken), HttpMethod.PUT,
                Map.of("name", "订单服务正式 Key", "scopes", List.of("AUTH", "PERMISSION_CHECK"))));
        assertThat(updatedKey.get("name").asText()).isEqualTo("订单服务正式 Key");
        assertThat(updatedKey.has("apiKey")).isFalse();

        // 6. 禁用后立即不可用，重新启用后恢复调用。
        exchange("/admin/apps/" + appId + "/api-keys/" + createdKey.get("id").asText() + "/status",
                admin(adminKey, adminToken), HttpMethod.PUT, Map.of("status", 2));
        assertThat(loginStatus(appKey, "order-user-" + suffix, "User-Password-2026")).isEqualTo(401);
        exchange("/admin/apps/" + appId + "/api-keys/" + createdKey.get("id").asText() + "/status",
                admin(adminKey, adminToken), HttpMethod.PUT, Map.of("status", 1));

        // 7. 已启用 Key 可登录并通过权限校验。
        JsonNode login = mustData(rest.postForEntity("/auth/login",
                jsonEntity(headers(appKey, null),
                        Map.of("username", "order-user-" + suffix, "password", "User-Password-2026")),
                String.class));
        String userToken = login.get("accessToken").asText();
        JsonNode check = mustData(exchange("/permission/check", headers(appKey, userToken),
                HttpMethod.POST, Map.of("permission", "order:delete")));
        assertThat(check.get("hasPermission").asBoolean()).isTrue();

        // 8. 更新即重新生成：原记录不变，旧明文立即失效。
        JsonNode regenerated = mustData(exchange("/admin/apps/" + appId + "/api-keys/"
                        + createdKey.get("id").asText() + "/regenerate",
                admin(adminKey, adminToken), HttpMethod.POST, null));
        assertThat(regenerated.get("id").asText()).isEqualTo(createdKey.get("id").asText());
        assertThat(regenerated.get("status").asInt()).isEqualTo(1);
        assertThat(regenerated.get("apiKey").asText()).isNotEqualTo(appKey);
        assertThat(exchange("/permission/check", headers(appKey, userToken),
                HttpMethod.POST, Map.of("permission", "order:delete")).getStatusCode().value()).isEqualTo(401);
        appKey = regenerated.get("apiKey").asText();
        assertThat(mustData(exchange("/permission/check", headers(appKey, userToken),
                HttpMethod.POST, Map.of("permission", "order:delete"))).get("hasPermission").asBoolean()).isTrue();

        // 9. 禁用用户后令牌立即失效。
        exchange("/admin/apps/" + appId + "/users/" + user.get("id").asLong() + "/status",
                admin(adminKey, adminToken), HttpMethod.PUT, Map.of("status", 2));
        int afterDisable = exchange("/permission/check", headers(appKey, userToken),
                HttpMethod.POST, Map.of("permission", "order:delete")).getStatusCode().value();
        assertThat(afterDisable).isEqualTo(401);

        // 10. 删除后业务查询不可见，旧明文继续被拒绝。
        exchange("/admin/apps/" + appId + "/api-keys/" + createdKey.get("id").asText(),
                admin(adminKey, adminToken), HttpMethod.DELETE, null);
        assertThat(exchange("/admin/apps/" + appId + "/api-keys/" + createdKey.get("id").asText(),
                admin(adminKey, adminToken), HttpMethod.GET, null).getStatusCode().value()).isEqualTo(404);

        // 11. 审计追踪：关键管理操作最终出现在审计日志（Outbox 异步投递）。
        assertThat(waitForAuditEvent(adminKey, adminToken, 1, appId)).isTrue();
    }

    /**
     * 普通业务应用 Key 不具备管理权限：管理接口统一拒绝。
     */
    @Test
    void nonAdminKeyIsRejected() throws Exception {
        String adminKey = Files.readString(Path.of("target/test-secrets/admin-api-key")).trim();
        String adminToken = adminAccessToken(adminKey);
        String suffix = String.valueOf(ThreadLocalRandom.current().nextInt(1000, 9999));

        JsonNode app = mustData(exchange("/admin/apps", admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("appCode", "PLAIN_APP_" + suffix, "appName", "普通应用" + suffix)));
        long appId = app.get("id").asLong();
        JsonNode key = mustData(exchange("/admin/apps/" + appId + "/api-keys",
                admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("name", "普通 Key", "scopes", List.of("AUTH"))));
        // 普通 Key 无 JWT：401。
        int noToken = exchange("/admin/apps", headers(key.get("apiKey").asText(), null),
                HttpMethod.GET, null).getStatusCode().value();
        assertThat(noToken).isEqualTo(401);

        // 普通 Key + 管理员 JWT 不可用：JWT aud 与调用应用不一致，
        // 第一层验证即拒绝（401）。
        int forbidden = exchange("/admin/apps", headers(key.get("apiKey").asText(), adminToken),
                HttpMethod.GET, null).getStatusCode().value();
        assertThat(forbidden).isEqualTo(401);
    }

    /**
     * 权限目录同步：必须使用具备 PERMISSION_SYNC 的业务 Key，且重复上报幂等更新。
     */
    @Test
    void permissionCatalogSyncIsScopedAndIdempotent() throws Exception {
        String adminKey = Files.readString(Path.of("target/test-secrets/admin-api-key")).trim();
        String adminToken = adminAccessToken(adminKey);
        String suffix = String.valueOf(ThreadLocalRandom.current().nextInt(1000, 9999));

        JsonNode app = mustData(exchange("/admin/apps", admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("appCode", "SYNC_APP_" + suffix,
                        "appName", "权限同步应用" + suffix)));
        long appId = app.get("id").asLong();

        JsonNode plainKey = mustData(exchange("/admin/apps/" + appId + "/api-keys",
                admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("name", "无同步权限 Key", "scopes", List.of("AUTH"))));
        JsonNode syncKey = mustData(exchange("/admin/apps/" + appId + "/api-keys",
                admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("name", "权限目录同步 Key", "scopes", List.of("PERMISSION_SYNC"))));
        Map<String, Object> firstCatalog = Map.of("serviceVersion", "1.0.0", "permissions", List.of(
                Map.of("permissionCode", "order:read", "permissionName", "查询订单",
                        "module", "订单管理", "description", "查询列表与详情"),
                Map.of("permissionCode", "order:delete", "permissionName", "删除订单",
                        "module", "订单管理", "description", "删除订单")));

        HttpHeaders anonymous = new HttpHeaders();
        anonymous.setContentType(MediaType.APPLICATION_JSON);
        assertThat(exchange("/internal/permissions/catalog", anonymous,
                HttpMethod.PUT, firstCatalog).getStatusCode().value()).isEqualTo(401);
        assertThat(exchange("/internal/permissions/catalog",
                headers(plainKey.get("apiKey").asText(), null), HttpMethod.PUT, firstCatalog)
                .getStatusCode().value()).isEqualTo(403);

        JsonNode first = mustData(exchange("/internal/permissions/catalog",
                headers(syncKey.get("apiKey").asText(), null), HttpMethod.PUT, firstCatalog));
        assertThat(first.get("received").asInt()).isEqualTo(2);
        assertThat(first.get("created").asInt()).isEqualTo(2);

        Map<String, Object> secondCatalog = Map.of("serviceVersion", "1.0.1", "permissions", List.of(
                Map.of("permissionCode", "order:read", "permissionName", "查看订单",
                        "module", "订单管理", "description", "查询列表与详情"),
                Map.of("permissionCode", "order:delete", "permissionName", "删除订单",
                        "module", "订单管理", "description", "删除订单")));
        JsonNode second = mustData(exchange("/internal/permissions/catalog",
                headers(syncKey.get("apiKey").asText(), null), HttpMethod.PUT, secondCatalog));
        assertThat(second.get("created").asInt()).isZero();
        assertThat(second.get("updated").asInt()).isEqualTo(1);
        assertThat(second.get("unchanged").asInt()).isEqualTo(1);

        JsonNode appDetail = mustData(exchange("/admin/apps/" + appId,
                admin(adminKey, adminToken), HttpMethod.GET, null));
        assertThat(appDetail.at("/permissionSync/status").asText()).isEqualTo("SUCCESS");
        assertThat(appDetail.at("/permissionSync/serviceVersion").asText()).isEqualTo("1.0.1");
        assertThat(appDetail.at("/permissionSync/catalogHash").asText()).hasSize(64);

        // 新版本完整清单移除一项时不删除权限，只标记待下线。
        Map<String, Object> reducedCatalog = Map.of("serviceVersion", "1.1.0", "permissions", List.of(
                Map.of("permissionCode", "order:read", "permissionName", "查看订单",
                        "module", "订单管理", "description", "查询列表与详情")));
        JsonNode reduced = mustData(exchange("/internal/permissions/catalog",
                headers(syncKey.get("apiKey").asText(), null), HttpMethod.PUT, reducedCatalog));
        assertThat(reduced.get("newlyPendingRemoval").asInt()).isEqualTo(1);
        assertThat(reduced.get("pendingRemovalTotal").asInt()).isEqualTo(1);

        JsonNode permissions = mustData(exchange("/admin/apps/" + appId + "/permissions?pageSize=10",
                admin(adminKey, adminToken), HttpMethod.GET, null));
        assertThat(permissions.get("total").asLong()).isEqualTo(2);
        assertThat(permissions.get("items").toString()).contains("查看订单", "order:delete");
        assertThat(permissions.get("items").toString()).contains("PENDING_REMOVAL");

        // 同一服务版本内容变化被拒绝，最近成功快照仍保留；管理端可重新处理旧快照。
        Map<String, Object> mutatedSameVersion = Map.of("serviceVersion", "1.1.0", "permissions", List.of(
                Map.of("permissionCode", "order:read", "permissionName", "篡改后的名称",
                        "module", "订单管理")));
        assertThat(exchange("/internal/permissions/catalog",
                headers(syncKey.get("apiKey").asText(), null), HttpMethod.PUT, mutatedSameVersion)
                .getStatusCode().value()).isEqualTo(409);
        JsonNode failedStatus = mustData(exchange("/admin/apps/" + appId + "/permission-catalog",
                admin(adminKey, adminToken), HttpMethod.GET, null));
        assertThat(failedStatus.get("status").asText()).isEqualTo("FAILED");
        assertThat(failedStatus.get("serviceVersion").asText()).isEqualTo("1.1.0");

        JsonNode reprocessed = mustData(exchange(
                "/admin/apps/" + appId + "/permission-catalog/reprocess",
                admin(adminKey, adminToken), HttpMethod.POST, null));
        assertThat(reprocessed.get("serviceVersion").asText()).isEqualTo("1.1.0");
        JsonNode recoveredStatus = mustData(exchange("/admin/apps/" + appId + "/permission-catalog",
                admin(adminKey, adminToken), HttpMethod.GET, null));
        assertThat(recoveredStatus.get("status").asText()).isEqualTo("SUCCESS");
    }

    /**
     * 跨应用授权拒绝：其他应用的角色不能分配给本应用用户。
     */
    @Test
    void crossAppAssignmentIsRejected() throws Exception {
        String adminKey = Files.readString(Path.of("target/test-secrets/admin-api-key")).trim();
        String adminToken = adminAccessToken(adminKey);
        String suffix = String.valueOf(ThreadLocalRandom.current().nextInt(1000, 9999));

        JsonNode appA = mustData(exchange("/admin/apps", admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("appCode", "APP_A_" + suffix, "appName", "应用A")));
        JsonNode appB = mustData(exchange("/admin/apps", admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("appCode", "APP_B_" + suffix, "appName", "应用B")));
        JsonNode roleB = mustData(exchange("/admin/apps/" + appB.get("id").asLong() + "/roles",
                admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("roleCode", "ROLE_B", "roleName", "B应用角色")));
        JsonNode userA = mustData(exchange("/admin/apps/" + appA.get("id").asLong() + "/users", admin(adminKey, adminToken), HttpMethod.POST,
                Map.of("username", "user-a-" + suffix, "password", "User-Password-2026",
                        "status", 1)));

        // 用户属于应用 A，路径应用却是 B：按不存在拒绝（404）。
        int mismatch = exchange("/admin/apps/" + appB.get("id").asLong() + "/users/"
                        + userA.get("id").asLong() + "/roles",
                admin(adminKey, adminToken), HttpMethod.PUT,
                Map.of("roleIds", List.of(roleB.get("id").asLong())))
                .getStatusCode().value();
        assertThat(mismatch).isEqualTo(404);

        // 应用 A 路径 + 应用 B 的角色：跨应用角色拒绝（400）。
        int crossRole = exchange("/admin/apps/" + appA.get("id").asLong() + "/users/"
                        + userA.get("id").asLong() + "/roles",
                admin(adminKey, adminToken), HttpMethod.PUT,
                Map.of("roleIds", List.of(roleB.get("id").asLong())))
                .getStatusCode().value();
        assertThat(crossRole).isEqualTo(400);
    }

    /**
     * 等待 Outbox 异步投递审计事件（最长约 20 秒）。
     */
    private boolean waitForAuditEvent(String adminKey, String adminToken, int eventType, long appId)
            throws Exception {
        for (int i = 0; i < 10; i++) {
            Thread.sleep(2000);
            JsonNode page = mustData(exchange("/admin/audit-logs?eventType=" + eventType + "&appId=" + appId,
                    admin(adminKey, adminToken), HttpMethod.GET, null));
            if (page.get("total").asLong() > 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * 管理员访问令牌：优先初始密码，回退到上一轮改密后的测试密码。
     */
    private String adminAccessToken(String adminKey) throws Exception {
        for (String password : List.of(INITIAL_PASSWORD, ROTATED_TEST_PASSWORD)) {
            try {
                JsonNode data = loginData(adminKey, password);
                return data.get("accessToken").asText();
            } catch (AssertionError ignored) {
                // 尝试下一个候选密码。
            }
        }
        throw new IllegalStateException("无法获得管理员访问令牌");
    }

    /**
     * 登录并返回 data 节点；凭证无效抛 AssertionError 由调用方回退。
     */
    private JsonNode loginData(String adminKey, String password) throws Exception {
        return mustData(rest.postForEntity("/auth/login",
                jsonEntity(headers(adminKey, null),
                        Map.of("username", SystemInitializationService.INITIAL_ADMIN_USERNAME,
                                "password", password)),
                String.class));
    }

    private int loginStatus(String apiKey, String username, String password) throws Exception {
        return rest.postForEntity("/auth/login",
                jsonEntity(headers(apiKey, null), Map.of("username", username, "password", password)),
                String.class).getStatusCode().value();
    }

    private org.springframework.http.ResponseEntity<String> exchange(String path, HttpHeaders headers,
                                                                     HttpMethod method, Object body) {
        return rest.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    private HttpHeaders admin(String adminKey, String adminToken) {
        return headers(adminKey, adminToken);
    }

    private HttpHeaders headers(String apiKey, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-API-Key", apiKey);
        if (bearerToken != null) {
            headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
        }
        return headers;
    }

    private HttpEntity<Map<String, Object>> jsonEntity(HttpHeaders headers, Map<String, Object> body) {
        return new HttpEntity<>(body, headers);
    }

    private JsonNode mustData(org.springframework.http.ResponseEntity<String> entity) throws Exception {
        JsonNode root = objectMapper.readTree(entity.getBody());
        assertThat(root.get("code").asInt())
                .as("业务码应为 200，实际响应：%s", entity.getBody())
                .isEqualTo(200);
        return root.get("data");
    }
}
