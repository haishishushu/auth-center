package io.github.haishishushu.authcenter.api.admin.controller;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.haishishushu.authcenter.api.admin.AdminStatusCodes;
import io.github.haishishushu.authcenter.api.admin.request.UpdateAuditLoggingSettingsRequest;
import io.github.haishishushu.authcenter.api.common.response.ApiResponse;
import io.github.haishishushu.authcenter.api.common.response.PageResponse;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditActorType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditEventType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditTargetType;
import io.github.haishishushu.authcenter.business.audit.service.AuditLoggingSettingsService;
import io.github.haishishushu.authcenter.business.audit.service.AuditQueryService;
import io.github.haishishushu.authcenter.business.audit.service.AuditQueryService.AuditLogView;
import io.github.haishishushu.authcenter.business.rbac.service.AdminAccessGuard;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/**
 * 审计日志查询接口：只读；支持事件 ID、链路 ID、时间范围、应用、事件类型、
 * 操作类型、目标类型、请求结果、请求 IP 与请求方法等可选筛选条件。
 */
@RestController
@RequestMapping("/admin/audit-logs")
@RequiredArgsConstructor
@Tag(name = "内部-审计日志", description = "审计日志分页与详情查询（只读）")
public class AuditLogAdminController {

    private final AdminAccessGuard adminAccessGuard;
    private final AuditQueryService auditQueryService;
    private final AuditLoggingSettingsService auditLoggingSettingsService;

    /** 查询审计记录开关状态。 */
    @GetMapping("/settings")
    @Operation(summary = "查询审计记录开关", description = "返回当前是否记录新的审计事件")
    public ResponseEntity<ApiResponse<AuditLoggingSettingsService.AuditLoggingSettingsView>> settings() {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(
                new AuditLoggingSettingsService.AuditLoggingSettingsView(auditLoggingSettingsService.isEnabled())));
    }

    /**
     * 开启或关闭新的审计记录；已有审计日志不会删除。
     */
    @PutMapping("/settings")
    @Operation(summary = "更新审计记录开关", description = "关闭后立即停止创建新的审计事件，已有日志保持可查询")
    public ResponseEntity<ApiResponse<AuditLoggingSettingsService.AuditLoggingSettingsView>> updateSettings(
            @Valid @RequestBody UpdateAuditLoggingSettingsRequest request) {
        adminAccessGuard.requireAdmin();
        boolean enabled = auditLoggingSettingsService.update(request.enabled());
        return ResponseEntity.ok(ApiResponse.success(
                new AuditLoggingSettingsService.AuditLoggingSettingsView(enabled)));
    }

    /**
     * 分页查询审计日志。
     */
    @GetMapping
    @Operation(summary = "分页查询审计日志", description = "支持事件 ID、链路 ID、时间范围、应用、事件类型、操作类型、目标类型、请求结果、请求 IP 与请求方法筛选")
    public ResponseEntity<ApiResponse<PageResponse<AuditLogView>>> list(
            @RequestParam(required = false) String fromTime,
            @RequestParam(required = false) String toTime,
            @RequestParam(required = false) String eventId,
            @RequestParam(required = false) String traceId,
            @RequestParam(required = false) Long appId,
            @RequestParam(required = false) Integer eventType,
            @RequestParam(required = false) Integer actorType,
            @RequestParam(required = false) Integer targetType,
            @RequestParam(required = false) Integer result,
            @RequestParam(required = false) String requestIp,
            @RequestParam(required = false) String requestMethod,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long pageSize) {
        adminAccessGuard.requireAdmin();
        try {
            var view = auditQueryService.query(parseTime(fromTime), parseTime(toTime), eventId, traceId, appId,
                    AuditEventType.fromCode(eventType), AuditActorType.fromCode(actorType),
                    AuditTargetType.fromCode(targetType), AdminStatusCodes.auditResult(result), requestIp,
                    requestMethod, page, clamp(pageSize));
            return ResponseEntity.ok(ApiResponse.success(
                    PageResponse.of(view.items(), view.page(), view.pageSize(), view.total())));
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * 查询单条审计详情。
     */
    @GetMapping("/{auditId}")
    @Operation(summary = "审计详情", description = "返回脱敏后的完整事件记录")
    public ResponseEntity<ApiResponse<AuditLogView>> detail(@PathVariable String auditId) {
        adminAccessGuard.requireAdmin();
        return ResponseEntity.ok(ApiResponse.success(auditQueryService.detail(auditId)));
    }

    /**
     * 解析 ISO 8601 时间参数；非法格式统一 40001。
     */
    private LocalDateTime parseTime(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(raw).atOffset(ZoneOffset.UTC).toLocalDateTime();
        } catch (DateTimeParseException exception) {
            throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
        }
    }

    private long clamp(long pageSize) {
        return Math.min(Math.max(pageSize, 1), 100);
    }
}
