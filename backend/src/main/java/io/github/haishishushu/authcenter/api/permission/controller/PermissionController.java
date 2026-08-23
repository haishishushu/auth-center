package io.github.haishishushu.authcenter.api.permission.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.haishishushu.authcenter.api.common.response.ApiResponse;
import io.github.haishishushu.authcenter.api.permission.request.CheckBatchRequest;
import io.github.haishishushu.authcenter.api.permission.request.CheckPermissionRequest;
import io.github.haishishushu.authcenter.api.permission.request.CheckRoleRequest;
import io.github.haishishushu.authcenter.business.auth.model.ApiKeyAdmission;
import io.github.haishishushu.authcenter.business.auth.model.ApiKeyScopes;
import io.github.haishishushu.authcenter.business.rbac.service.PermissionDecisionService;
import io.github.haishishushu.authcenter.business.rbac.service.PermissionDecisionService.Snapshot;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.security.RequestAuthContext;
import io.github.haishishushu.authcenter.business.support.security.RequestAuthContext.AuthenticatedPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 权限校验接口：统一遵循双重身份规则（X-API-Key 定应用、JWT 定主体），
 * 主体只取已验证 JWT 的 sub；请求体不接收 userId，应用边界由过滤器保证。
 */
@RestController
@RequestMapping("/permission")
@RequiredArgsConstructor
@Tag(name = "外部-权限校验", description = "当前 JWT 主体的权限与角色校验")
public class PermissionController {

    private final PermissionDecisionService permissionDecisionService;

    /**
     * 检查当前主体是否拥有指定权限。
     */
    @PostMapping("/check")
    @Operation(summary = "检查权限", description = "返回当前主体是否拥有指定权限")
    public ResponseEntity<ApiResponse<CheckPermissionResponse>> check(
            @Valid @RequestBody CheckPermissionRequest request) {
        boolean hasPermission = permissionDecisionService.checkPermission(requirePrincipal(), request.permission());
        return ResponseEntity.ok(ApiResponse.success(new CheckPermissionResponse(hasPermission)));
    }

    /**
     * 检查当前主体是否拥有指定角色。
     */
    @PostMapping("/checkRole")
    @Operation(summary = "检查角色", description = "返回当前主体是否拥有指定角色")
    public ResponseEntity<ApiResponse<CheckRoleResponse>> checkRole(
            @Valid @RequestBody CheckRoleRequest request) {
        boolean hasRole = permissionDecisionService.checkRole(requirePrincipal(), request.roleCode());
        return ResponseEntity.ok(ApiResponse.success(new CheckRoleResponse(hasRole)));
    }

    /**
     * 返回当前主体全部权限与角色。
     */
    @GetMapping("/userPermissions")
    @Operation(summary = "获取权限列表", description = "返回当前主体的全部权限与角色")
    public ResponseEntity<ApiResponse<UserPermissionsResponse>> userPermissions() {
        Snapshot snapshot = permissionDecisionService.userPermissions(requirePrincipal());
        return ResponseEntity.ok(ApiResponse.success(new UserPermissionsResponse(
                List.copyOf(snapshot.permissions()), snapshot.roles())));
    }

    /**
     * 批量校验权限（去重后执行）。
     */
    @PostMapping("/checkBatch")
    @Operation(summary = "批量检查权限", description = "单次最多 100 个权限")
    public ResponseEntity<ApiResponse<CheckBatchResponse>> checkBatch(
            @Valid @RequestBody CheckBatchRequest request) {
        Map<String, Boolean> results = permissionDecisionService.checkBatch(requirePrincipal(), request.permissions());
        return ResponseEntity.ok(ApiResponse.success(new CheckBatchResponse(results)));
    }

    private AuthenticatedPrincipal requirePrincipal() {
        ApiKeyAdmission admission = RequestAuthContext.apiKey();
        if (admission == null || (!admission.hasScope(ApiKeyScopes.PERMISSION_CHECK)
                && !admission.hasScope(ApiKeyScopes.ADMIN_API))) {
            throw new BusinessException(40301, "访问被拒绝", org.springframework.http.HttpStatus.FORBIDDEN);
        }
        AuthenticatedPrincipal principal = RequestAuthContext.principal();
        if (principal == null) {
            throw new BusinessException(40101, "凭证无效或缺失", org.springframework.http.HttpStatus.UNAUTHORIZED);
        }
        return principal;
    }

    /**
     * 单权限校验响应。
     *
     * @param hasPermission 是否拥有权限
     */
    record CheckPermissionResponse(boolean hasPermission) {
    }

    /**
     * 角色校验响应。
     *
     * @param hasRole 是否拥有角色
     */
    record CheckRoleResponse(boolean hasRole) {
    }

    /**
     * 权限列表响应。
     *
     * @param permissions 权限标识数组
     * @param roles 角色编码数组
     */
    record UserPermissionsResponse(
            java.util.List<String> permissions,
            java.util.List<String> roles
    ) {
    }

    /**
     * 批量校验响应。
     *
     * @param results 每个权限的校验结果
     */
    record CheckBatchResponse(java.util.Map<String, Boolean> results) {
    }
}
