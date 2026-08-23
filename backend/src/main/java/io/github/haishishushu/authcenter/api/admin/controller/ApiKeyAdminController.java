package io.github.haishishushu.authcenter.api.admin.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.haishishushu.authcenter.api.admin.AdminStatusCodes;
import io.github.haishishushu.authcenter.api.admin.request.CreateApiKeyRequest;
import io.github.haishishushu.authcenter.api.admin.request.UpdateApiKeyRequest;
import io.github.haishishushu.authcenter.api.admin.request.UpdateApiKeyStatusRequest;
import io.github.haishishushu.authcenter.api.common.response.ApiResponse;
import io.github.haishishushu.authcenter.api.common.response.PageResponse;
import io.github.haishishushu.authcenter.business.auth.service.ApiKeyAdminService;
import io.github.haishishushu.authcenter.business.auth.service.ApiKeyAdminService.ApiKeyView;
import io.github.haishishushu.authcenter.business.auth.service.ApiKeyAdminService.CreatedKeyView;
import io.github.haishishushu.authcenter.business.rbac.service.AdminAccessGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * API Key 管理接口：创建与重新生成后立即启用，完整明文仅返回一次；
 * 重新生成响应禁止缓存，查询永不返回明文或指纹。
 */
@RestController
@RequestMapping("/admin/apps/{appId}/api-keys")
@RequiredArgsConstructor
@Tag(name = "内部-API Key 管理", description = "Key 创建、查询、更新、启用/禁用与物理删除")
public class ApiKeyAdminController {

    /** 携带一次性明文的响应必须禁止任何缓存。 */
    private static final String NO_STORE = "no-store";

    private final AdminAccessGuard adminAccessGuard;
    private final ApiKeyAdminService apiKeyAdminService;

    /**
     * 分页查询应用 API Key。
     */
    @GetMapping
    @Operation(summary = "分页查询 Key", description = "只返回元数据与脱敏提示，永不返回明文")
    public ResponseEntity<ApiResponse<PageResponse<ApiKeyView>>> list(
            @PathVariable long appId,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long pageSize) {
        adminAccessGuard.requireAdmin();
        var view = apiKeyAdminService.page(appId, name,
                AdminStatusCodes.apiKeyStatus(status), page, clamp(pageSize));
        return ResponseEntity.ok(ApiResponse.success(
                PageResponse.of(view.items(), view.page(), view.pageSize(), view.total())));
    }

    /**
     * 创建立即启用的 API Key；明文只返回一次。
     */
    @PostMapping
    @Operation(summary = "创建 Key", description = "创建后立即启用；完整明文仅本次响应返回一次")
    public ResponseEntity<ApiResponse<CreatedKeyView>> create(
            @PathVariable long appId, @Valid @RequestBody CreateApiKeyRequest request) {
        adminAccessGuard.requireAdmin();
        var created = apiKeyAdminService.create(appId, request.name(), request.scopes());
        return noStore(ApiResponse.success(created.toView()));
    }

    /**
     * 查询单个 Key 元数据。
     */
    @GetMapping("/{keyId}")
    @Operation(summary = "Key 详情", description = "返回元数据与使用状态，不返回明文")
    public ResponseEntity<ApiResponse<ApiKeyView>> detail(@PathVariable long appId, @PathVariable String keyId) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(apiKeyAdminService.detail(appId, keyId)));
    }

    /**
     * 更新 Key 名称与授权范围；完整明文不会出现在此接口的请求或响应中。
     */
    @PutMapping("/{keyId}")
    @Operation(summary = "编辑 Key", description = "仅更新名称和授权范围，永不返回 Key 明文")
    public ResponseEntity<ApiResponse<ApiKeyView>> update(
            @PathVariable long appId, @PathVariable String keyId,
            @Valid @RequestBody UpdateApiKeyRequest request) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(
                apiKeyAdminService.update(appId, keyId, request.name(), request.scopes())));
    }

    /** 启用或禁用 Key；禁用后旧密钥立即不可用。 */
    @PutMapping("/{keyId}/status")
    @Operation(summary = "启用/禁用 Key", description = "禁用后立即拒绝该 Key；启用后恢复准入")
    public ResponseEntity<ApiResponse<Void>> updateStatus(
            @PathVariable long appId, @PathVariable String keyId,
            @Valid @RequestBody UpdateApiKeyStatusRequest request) {
        adminAccessGuard.requireAdmin();
        apiKeyAdminService.updateStatus(appId, keyId, AdminStatusCodes.apiKeyStatus(request.status()));
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    /** 物理删除 Key，同时使旧明文立即失效。 */
    @DeleteMapping("/{keyId}")
    @Operation(summary = "删除 Key", description = "物理删除 Key，旧密钥立即失效且无法恢复")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable long appId, @PathVariable String keyId) {
        adminAccessGuard.requireAdmin();
        apiKeyAdminService.delete(appId, keyId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    /** 重新生成原 Key 的完整明文，旧明文立即失效。 */
    @PostMapping("/{keyId}/regenerate")
    @Operation(summary = "重新生成 Key", description = "重新生成原 Key，旧密钥立即失效；完整明文仅本次响应返回一次")
    public ResponseEntity<ApiResponse<CreatedKeyView>> regenerate(
            @PathVariable long appId, @PathVariable String keyId) {
        adminAccessGuard.requireAdmin();
        var regenerated = apiKeyAdminService.regenerate(appId, keyId);
        return noStore(ApiResponse.success(regenerated.toView()));
    }

    private <T> ResponseEntity<ApiResponse<T>> noStore(ApiResponse<T> body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .header("Pragma", "no-cache")
                .body(body);
    }

    private long clamp(long pageSize) {
        return Math.min(Math.max(pageSize, 1), 100);
    }
}
