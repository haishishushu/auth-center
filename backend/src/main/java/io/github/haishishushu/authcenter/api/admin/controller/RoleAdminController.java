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

import io.github.haishishushu.authcenter.api.admin.request.CreateRoleRequest;
import io.github.haishishushu.authcenter.api.admin.request.SetRolePermissionsRequest;
import io.github.haishishushu.authcenter.api.admin.request.UpdateRoleRequest;
import io.github.haishishushu.authcenter.api.common.response.ApiResponse;
import io.github.haishishushu.authcenter.api.common.response.PageResponse;
import io.github.haishishushu.authcenter.business.rbac.service.AdminAccessGuard;
import io.github.haishishushu.authcenter.business.rbac.service.RoleAdminService;
import io.github.haishishushu.authcenter.business.rbac.service.RoleAdminService.RolePermissionsView;
import io.github.haishishushu.authcenter.business.rbac.service.RoleAdminService.RoleView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 角色管理接口：角色始终归属一个应用；删除前必须解除用户与权限关联。
 */
@RestController
@RequestMapping("/admin/apps/{appId}/roles")
@RequiredArgsConstructor
@Tag(name = "内部-角色管理", description = "角色增删改查与角色权限授权")
public class RoleAdminController {

    private final AdminAccessGuard adminAccessGuard;
    private final RoleAdminService roleAdminService;

    /**
     * 分页查询应用内角色。
     */
    @GetMapping
    @Operation(summary = "分页查询角色", description = "支持按角色名称、角色编码、描述模糊查询")
    public ResponseEntity<ApiResponse<PageResponse<RoleView>>> list(
            @PathVariable long appId,
            @RequestParam(required = false) String roleName,
            @RequestParam(required = false) String roleCode,
            @RequestParam(required = false) String description,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long pageSize) {
        adminAccessGuard.requireAdmin();
        var view = roleAdminService.page(appId, roleName, roleCode, description, page, clamp(pageSize));
        return ResponseEntity.ok(ApiResponse.success(
                PageResponse.of(view.items(), view.page(), view.pageSize(), view.total())));
    }

    /**
     * 查询单个角色详情。
     */
    @GetMapping("/{roleId}")
    @Operation(summary = "角色详情", description = "返回当前应用内角色的最新信息")
    public ResponseEntity<ApiResponse<RoleView>> detail(
            @PathVariable long appId, @PathVariable long roleId) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(roleAdminService.detail(appId, roleId)));
    }

    /**
     * 在应用内创建角色。
     */
    @PostMapping
    @Operation(summary = "创建角色", description = "角色编码应用内唯一")
    public ResponseEntity<ApiResponse<RoleView>> create(
            @PathVariable long appId, @Valid @RequestBody CreateRoleRequest request) {
        adminAccessGuard.requireAdmin();
        var role = roleAdminService.create(appId, request.roleCode(), request.roleName(), request.description());
        return ResponseEntity.ok(ApiResponse.success(roleAdminService.toView(role)));
    }

    /**
     * 更新角色信息。
     */
    @PutMapping("/{roleId}")
    @Operation(summary = "更新角色", description = "编码、名称、描述可选更新")
    public ResponseEntity<ApiResponse<RoleView>> update(
            @PathVariable long appId, @PathVariable long roleId,
            @Valid @RequestBody UpdateRoleRequest request) {
        adminAccessGuard.requireAdmin();
        var role = roleAdminService.update(appId, roleId, request.roleCode(),
                request.roleName(), request.description());
        return ResponseEntity.ok(ApiResponse.success(roleAdminService.toView(role)));
    }

    /**
     * 删除角色。
     */
    @DeleteMapping("/{roleId}")
    @Operation(summary = "删除角色", description = "仍关联用户或权限时返回 409")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable long appId, @PathVariable long roleId) {
        adminAccessGuard.requireAdmin();
        roleAdminService.delete(appId, roleId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    /**
     * 查询角色拥有的全部权限。
     */
    @GetMapping("/{roleId}/permissions")
    @Operation(summary = "查询角色权限", description = "返回角色当前拥有的权限列表")
    public ResponseEntity<ApiResponse<RolePermissionsView>> permissions(
            @PathVariable long appId, @PathVariable long roleId) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(roleAdminService.permissionsOf(appId, roleId)));
    }

    /**
     * 全量设置角色权限。
     */
    @PutMapping("/{roleId}/permissions")
    @Operation(summary = "全量设置角色权限", description = "使用提交的权限列表覆盖当前角色权限")
    public ResponseEntity<ApiResponse<Void>> setPermissions(
            @PathVariable long appId, @PathVariable long roleId,
            @Valid @RequestBody SetRolePermissionsRequest request) {
        adminAccessGuard.requireAdmin();
        roleAdminService.setPermissions(appId, roleId, request.permissionIds());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    /**
     * 移除角色单个权限。
     */
    @DeleteMapping("/{roleId}/permissions/{permissionId}")
    @Operation(summary = "移除角色权限", description = "移除后推进应用策略版本")
    public ResponseEntity<ApiResponse<Void>> removePermission(
            @PathVariable long appId, @PathVariable long roleId, @PathVariable long permissionId) {
        adminAccessGuard.requireAdmin();
        roleAdminService.removePermission(appId, roleId, permissionId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    private long clamp(long pageSize) {
        return Math.min(Math.max(pageSize, 1), 100);
    }

}
