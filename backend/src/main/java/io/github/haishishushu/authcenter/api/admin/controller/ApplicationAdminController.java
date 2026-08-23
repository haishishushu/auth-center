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
import io.github.haishishushu.authcenter.api.admin.request.CreateApplicationRequest;
import io.github.haishishushu.authcenter.api.admin.request.UpdateApplicationRequest;
import io.github.haishishushu.authcenter.api.admin.request.UpdateApplicationStatusRequest;
import io.github.haishishushu.authcenter.api.common.response.ApiResponse;
import io.github.haishishushu.authcenter.api.common.response.PageResponse;
import io.github.haishishushu.authcenter.business.rbac.service.AdminAccessGuard;
import io.github.haishishushu.authcenter.business.rbac.service.ApplicationAdminService;
import io.github.haishishushu.authcenter.business.rbac.service.ApplicationAdminService.AppView;
import io.github.haishishushu.authcenter.business.rbac.service.PermissionCatalogSyncService;
import io.github.haishishushu.authcenter.business.rbac.service.PermissionCatalogSyncService.CatalogStatusView;
import io.github.haishishushu.authcenter.business.rbac.service.PermissionCatalogSyncService.SyncResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 业务应用管理接口：应用是授权边界；禁用立即失效全部 API Key 并
 * 撤销全部会话；保留管理应用不允许禁用或删除。
 */
@RestController
@RequestMapping("/admin/apps")
@RequiredArgsConstructor
@Tag(name = "内部-业务应用管理", description = "应用增删改查与启停")
public class ApplicationAdminController {

    private final AdminAccessGuard adminAccessGuard;
    private final ApplicationAdminService applicationAdminService;
    private final PermissionCatalogSyncService permissionCatalogSyncService;

    /**
     * 分页查询业务应用。
     */
    @GetMapping
    @Operation(summary = "分页查询应用", description = "支持按名称、编码、状态筛选")
    public ResponseEntity<ApiResponse<PageResponse<AppView>>> list(
            @RequestParam(required = false) String appName,
            @RequestParam(required = false) String appCode,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long pageSize) {
        adminAccessGuard.requireAdmin();
        var view = applicationAdminService.page(appName, appCode,
                AdminStatusCodes.appStatus(status), page, clamp(pageSize));
        return ResponseEntity.ok(ApiResponse.success(
                PageResponse.of(view.items(), view.page(), view.pageSize(), view.total())));
    }

    /**
     * 创建业务应用。
     */
    @PostMapping
    @Operation(summary = "创建应用", description = "appCode 全局唯一且创建后不可修改")
    public ResponseEntity<ApiResponse<AppView>> create(@Valid @RequestBody CreateApplicationRequest request) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(applicationAdminService.createView(
                request.appCode(), request.appName(), request.description())));
    }

    /**
     * 查询应用详情。
     */
    @GetMapping("/{appId}")
    @Operation(summary = "应用详情", description = "返回应用基本信息与策略版本")
    public ResponseEntity<ApiResponse<AppView>> detail(@PathVariable long appId) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(applicationAdminService.detail(appId)));
    }

    /**
     * 更新应用基本信息。
     */
    @PutMapping("/{appId}")
    @Operation(summary = "更新应用", description = "只允许名称与描述，编码不可修改")
    public ResponseEntity<ApiResponse<AppView>> update(
            @PathVariable long appId, @Valid @RequestBody UpdateApplicationRequest request) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(applicationAdminService.updateView(
                appId, request.appName(), request.description())));
    }

    /** 查询应用权限目录同步状态。 */
    @GetMapping("/{appId}/permission-catalog")
    @Operation(summary = "权限目录同步状态", description = "返回最近成功快照与最近一次同步尝试状态")
    public ResponseEntity<ApiResponse<CatalogStatusView>> permissionCatalog(@PathVariable long appId) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(permissionCatalogSyncService.status(appId)));
    }

    /** 使用中台保存的最近成功快照重新处理权限目录。 */
    @PostMapping("/{appId}/permission-catalog/reprocess")
    @Operation(summary = "重新处理权限目录", description = "只重放中台快照，不调用第三方服务")
    public ResponseEntity<ApiResponse<SyncResult>> reprocessPermissionCatalog(@PathVariable long appId) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(permissionCatalogSyncService.reprocess(appId)));
    }

    /**
     * 启用/禁用应用。
     */
    @PutMapping("/{appId}/status")
    @Operation(summary = "启用/禁用应用", description = "禁用立即失效全部 Key 并撤销全部会话")
    public ResponseEntity<ApiResponse<Void>> updateStatus(
            @PathVariable long appId, @Valid @RequestBody UpdateApplicationStatusRequest request) {
        adminAccessGuard.requireAdmin();
        applicationAdminService.updateStatus(appId, AdminStatusCodes.appStatus(request.status()));
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    /**
     * 物理删除应用。
     */
    @DeleteMapping("/{appId}")
    @Operation(summary = "删除应用", description = "存在用户、角色、权限或 Key 时拒绝删除")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable long appId) {
        adminAccessGuard.requireAdmin();
        applicationAdminService.delete(appId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    private long clamp(long pageSize) {
        return Math.min(Math.max(pageSize, 1), 100);
    }
}
