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

import io.github.haishishushu.authcenter.api.admin.AdminStatusCodes;
import io.github.haishishushu.authcenter.api.admin.request.CreateUserRequest;
import io.github.haishishushu.authcenter.api.admin.request.ResetPasswordRequest;
import io.github.haishishushu.authcenter.api.admin.request.SetUserRolesRequest;
import io.github.haishishushu.authcenter.api.admin.request.UpdateUserRequest;
import io.github.haishishushu.authcenter.api.admin.request.UpdateUserStatusRequest;
import io.github.haishishushu.authcenter.api.common.response.ApiResponse;
import io.github.haishishushu.authcenter.api.common.response.PageResponse;
import io.github.haishishushu.authcenter.business.rbac.service.AdminAccessGuard;
import io.github.haishishushu.authcenter.business.rbac.service.UserAdminService;
import io.github.haishishushu.authcenter.business.rbac.service.UserAdminService.UserRolesView;
import io.github.haishishushu.authcenter.business.rbac.service.UserAdminService.UserView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 应用内用户管理接口：全部端点要求“保留管理应用 Key + 超级管理员令牌”组合。
 * 路径中的应用 ID 是唯一的归属边界，用户与角色授权均不能跨应用。
 */
@RestController
@RequestMapping("/admin/apps/{appId}/users")
@RequiredArgsConstructor
@Tag(name = "内部-用户管理", description = "用户增删改查、启停、重置密码与角色授权")
public class UserAdminController {

    private final AdminAccessGuard adminAccessGuard;
    private final UserAdminService userAdminService;

    /**
     * 分页查询用户列表。
     */
    @GetMapping
    @Operation(summary = "分页查询应用用户", description = "支持按账号、名称模糊查询及状态筛选；为控制响应体积，列表不返回头像（avatar 为 null），邮箱脱敏")
    public ResponseEntity<ApiResponse<PageResponse<UserView>>> list(
            @PathVariable long appId,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String displayName,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long pageSize) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(toPage(userAdminService.page(
                appId, username, displayName, AdminStatusCodes.userStatus(status), page, clamp(pageSize)))));
    }

    /**
     * 查询单个用户详情：返回包含头像在内的全量字段。
     */
    @GetMapping("/{userId}")
    @Operation(summary = "用户详情", description = "返回包含头像在内的完整用户信息；列表接口不携带头像，需要头像时调用本接口")
    public ResponseEntity<ApiResponse<UserView>> detail(
            @PathVariable long appId, @PathVariable long userId) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(userAdminService.detail(appId, userId)));
    }

    /**
     * 创建用户。
     */
    @PostMapping
    @Operation(summary = "创建应用用户", description = "路径应用必须启用；头像仅允许 JPG/JPEG、PNG、WebP Base64；密码只保存 BCrypt 哈希")
    public ResponseEntity<ApiResponse<UserView>> create(
            @PathVariable long appId, @Valid @RequestBody CreateUserRequest request) {
        adminAccessGuard.requireAdmin();
        var user = userAdminService.create(appId, request.username(), request.password(),
                request.displayName(), request.avatarBase64(), request.email(), AdminStatusCodes.userGender(request.gender()),
                AdminStatusCodes.userStatus(request.status()));
        return ResponseEntity.ok(ApiResponse.success(userAdminService.toView(user)));
    }

    /**
     * 更新用户基本信息。
     */
    @PutMapping("/{userId}")
    @Operation(summary = "更新用户", description = "只允许显示名称、头像、邮箱、性别；头像支持 JPG/JPEG、PNG、WebP Base64")
    public ResponseEntity<ApiResponse<UserView>> update(
            @PathVariable long appId, @PathVariable long userId, @Valid @RequestBody UpdateUserRequest request) {
        adminAccessGuard.requireAdmin();
        var user = userAdminService.update(appId, userId, request.displayName(), request.avatarBase64(), request.email(),
                AdminStatusCodes.userGender(request.gender()));
        return ResponseEntity.ok(ApiResponse.success(userAdminService.toView(user)));
    }

    /**
     * 删除用户。
     */
    @DeleteMapping("/{userId}")
    @Operation(summary = "删除用户", description = "物理删除并撤销全部会话，不可恢复")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable long appId, @PathVariable long userId) {
        adminAccessGuard.requireAdmin();
        userAdminService.delete(appId, userId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    /**
     * 重置用户密码。
     */
    @PutMapping("/{userId}/password")
    @Operation(summary = "重置密码", description = "重置后立即撤销目标用户的现有会话")
    public ResponseEntity<ApiResponse<Void>> resetPassword(
            @PathVariable long appId, @PathVariable long userId, @Valid @RequestBody ResetPasswordRequest request) {
        adminAccessGuard.requireAdmin();
        userAdminService.resetPassword(appId, userId, request.newPassword());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    /**
     * 启用/禁用用户。
     */
    @PutMapping("/{userId}/status")
    @Operation(summary = "启用/禁用用户", description = "禁用立即撤销全部会话")
    public ResponseEntity<ApiResponse<Void>> updateStatus(
            @PathVariable long appId, @PathVariable long userId,
            @Valid @RequestBody UpdateUserStatusRequest request) {
        adminAccessGuard.requireAdmin();
        userAdminService.updateStatus(appId, userId, AdminStatusCodes.userStatus(request.status()));
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    /**
     * 查询用户在所属应用中的全部角色。
     */
    @GetMapping("/{userId}/roles")
    @Operation(summary = "查询用户角色", description = "返回当前用户的角色列表")
    public ResponseEntity<ApiResponse<UserRolesView>> roles(
            @PathVariable long appId, @PathVariable long userId) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(userAdminService.rolesOf(appId, userId)));
    }

    /**
     * 全量设置用户角色。
     */
    @PutMapping("/{userId}/roles")
    @Operation(summary = "全量设置用户角色", description = "角色必须属于当前应用")
    public ResponseEntity<ApiResponse<Void>> setRoles(
            @PathVariable long appId, @PathVariable long userId,
            @Valid @RequestBody SetUserRolesRequest request) {
        adminAccessGuard.requireAdmin();
        userAdminService.setRoles(appId, userId, request.roleIds());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    /**
     * 移除用户单个角色。
     */
    @DeleteMapping("/{userId}/roles/{roleId}")
    @Operation(summary = "移除用户角色", description = "移除用户的单个角色")
    public ResponseEntity<ApiResponse<Void>> removeRole(
            @PathVariable long appId, @PathVariable long userId, @PathVariable long roleId) {
        adminAccessGuard.requireAdmin();
        userAdminService.removeRole(appId, userId, roleId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    private long clamp(long pageSize) {
        return Math.min(Math.max(pageSize, 1), 100);
    }

    private <T> PageResponse<T> toPage(io.github.haishishushu.authcenter.business.support.web.PageView<T> view) {
        return PageResponse.of(view.items(), view.page(), view.pageSize(), view.total());
    }

}
