package io.github.haishishushu.authcenter.api.internal.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.haishishushu.authcenter.api.common.response.ApiResponse;
import io.github.haishishushu.authcenter.api.internal.request.SyncPermissionCatalogRequest;
import io.github.haishishushu.authcenter.business.auth.model.ApiKeyAdmission;
import io.github.haishishushu.authcenter.business.auth.model.ApiKeyScopes;
import io.github.haishishushu.authcenter.business.rbac.service.PermissionCatalogSyncService;
import io.github.haishishushu.authcenter.business.rbac.service.PermissionCatalogSyncService.CatalogItem;
import io.github.haishishushu.authcenter.business.rbac.service.PermissionCatalogSyncService.SyncResult;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.security.RequestAuthContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 服务间权限目录同步接口：应用身份完全取自可信 API Key 上下文，
 * 请求不得指定 appId，从源头阻断跨应用目录写入。
 */
@RestController
@RequestMapping("/internal/permissions")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "内部-权限目录同步", description = "第三方服务向鉴权中台登记自身权限目录")
public class PermissionCatalogSyncController {

    private final PermissionCatalogSyncService syncService;

    /**
     * 幂等同步权限目录；只新增、更新或恢复，不自动删除未上报权限。
     */
    @PutMapping("/catalog")
    @Operation(
            summary = "同步权限目录",
            description = "需要 PERMISSION_SYNC scope；应用由 X-API-Key 自动确定，单次最多 500 项")
    public ResponseEntity<ApiResponse<SyncResult>> sync(
            @Valid @RequestBody SyncPermissionCatalogRequest request) {
        ApiKeyAdmission admission = requireSyncScope();
        List<CatalogItem> items = request.permissions().stream()
                .map(item -> new CatalogItem(
                        item.permissionCode(), item.permissionName(), item.module(), item.description()))
                .toList();
        try {
            return ResponseEntity.ok(ApiResponse.success(
                    syncService.sync(admission.appId(), request.serviceVersion(), items)));
        } catch (RuntimeException exception) {
            recordFailureWithoutMasking(admission.appId(), request.serviceVersion(), exception);
            throw exception;
        }
    }

    private void recordFailureWithoutMasking(long appId, String serviceVersion, RuntimeException original) {
        try {
            syncService.recordFailure(appId, serviceVersion, original);
        } catch (RuntimeException recordingFailure) {
            log.error("权限目录同步失败状态记录失败 | appId={}", appId, recordingFailure);
        }
    }

    private ApiKeyAdmission requireSyncScope() {
        ApiKeyAdmission admission = RequestAuthContext.apiKey();
        if (admission == null) {
            throw new BusinessException(40101, "凭证无效或缺失", HttpStatus.UNAUTHORIZED);
        }
        if (!admission.hasScope(ApiKeyScopes.PERMISSION_SYNC)) {
            throw new BusinessException(40301, "访问被拒绝", HttpStatus.FORBIDDEN);
        }
        return admission;
    }
}
