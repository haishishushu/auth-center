package io.github.haishishushu.authcenter.api.admin.controller;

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

import io.github.haishishushu.authcenter.api.admin.request.CreatePermissionRequest;
import io.github.haishishushu.authcenter.api.admin.request.UpdatePermissionRequest;
import io.github.haishishushu.authcenter.api.common.response.ApiResponse;
import io.github.haishishushu.authcenter.api.common.response.PageResponse;
import io.github.haishishushu.authcenter.business.rbac.service.AdminAccessGuard;
import io.github.haishishushu.authcenter.business.rbac.service.PermissionAdminService;
import io.github.haishishushu.authcenter.business.rbac.service.PermissionAdminService.PermissionView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 权限管理接口：权限标识应用内唯一；删除前必须解除角色关联。
 */
@RestController
@RequestMapping("/admin/apps/{appId}/permissions")
@RequiredArgsConstructor
@Tag(name = "内部-权限管理", description = "权限增删改查")
public class PermissionAdminController {

    private final AdminAccessGuard adminAccessGuard;
    private final PermissionAdminService permissionAdminService;

    /**
     * 分页查询应用内权限。
     */
    @GetMapping
    @Operation(summary = "分页查询权限", description = "支持按名称、标识、模块、描述模糊查询")
    public ResponseEntity<ApiResponse<PageResponse<PermissionView>>> list(
            @PathVariable long appId,
            @RequestParam(required = false) String permissionName,
            @RequestParam(required = false) String permissionCode,
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String description,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long pageSize) {
        adminAccessGuard.requireAdmin();
        var view = permissionAdminService.page(
                appId, permissionName, permissionCode, module, description, page, clamp(pageSize));
        return ResponseEntity.ok(ApiResponse.success(
                PageResponse.of(view.items(), view.page(), view.pageSize(), view.total())));
    }

    /**
     * 查询单个权限详情。
     */
    @GetMapping("/{permissionId}")
    @Operation(summary = "权限详情", description = "返回当前应用内权限的最新信息")
    public ResponseEntity<ApiResponse<PermissionView>> detail(
            @PathVariable long appId, @PathVariable long permissionId) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(permissionAdminService.detail(appId, permissionId)));
    }

    /**
     * 在应用内创建权限。
     */
    @PostMapping
    @Operation(summary = "创建权限", description = "权限标识应用内唯一，如 order:delete")
    public ResponseEntity<ApiResponse<PermissionView>> create(
            @PathVariable long appId, @Valid @RequestBody CreatePermissionRequest request) {
        adminAccessGuard.requireAdmin();
        var permission = permissionAdminService.create(appId, request.permissionCode(),
                request.permissionName(), request.module(), request.description());
        return ResponseEntity.ok(ApiResponse.success(PermissionAdminService.toView(permission)));
    }

    /**
     * 更新权限信息。
     */
    @PutMapping("/{permissionId}")
    @Operation(summary = "更新权限", description = "标识、名称、模块、描述可选更新")
    public ResponseEntity<ApiResponse<PermissionView>> update(
            @PathVariable long appId, @PathVariable long permissionId,
            @Valid @RequestBody UpdatePermissionRequest request) {
        adminAccessGuard.requireAdmin();
        var permission = permissionAdminService.update(appId, permissionId, request.permissionCode(),
                request.permissionName(), request.module(), request.description());
        return ResponseEntity.ok(ApiResponse.success(PermissionAdminService.toView(permission)));
    }

    /**
     * 删除权限。
     */
    @DeleteMapping("/{permissionId}")
    @Operation(summary = "删除权限", description = "仍被角色关联时返回 409")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable long appId, @PathVariable long permissionId) {
        adminAccessGuard.requireAdmin();
        permissionAdminService.delete(appId, permissionId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    private long clamp(long pageSize) {
        return Math.min(Math.max(pageSize, 1), 100);
    }
}
