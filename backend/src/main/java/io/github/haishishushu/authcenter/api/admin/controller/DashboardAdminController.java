package io.github.haishishushu.authcenter.api.admin.controller;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.haishishushu.authcenter.api.common.response.ApiResponse;
import io.github.haishishushu.authcenter.business.dashboard.service.DashboardQueryService;
import io.github.haishishushu.authcenter.business.dashboard.service.DashboardQueryService.DashboardSummary;
import io.github.haishishushu.authcenter.business.dashboard.service.DashboardQueryService.TrendBucket;
import io.github.haishishushu.authcenter.business.rbac.service.AdminAccessGuard;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 管理工作台聚合统计接口。 */
@RestController
@RequestMapping("/admin/dashboard")
@RequiredArgsConstructor
@Tag(name = "内部-管理工作台", description = "全局统计、审计趋势与应用排名")
public class DashboardAdminController {

    private final AdminAccessGuard adminAccessGuard;
    private final DashboardQueryService dashboardQueryService;

    @GetMapping("/summary")
    @Operation(summary = "查询工作台聚合数据", description = "时间范围最多 90 天；bucket 支持 HOUR 或 DAY")
    public ResponseEntity<ApiResponse<DashboardSummary>> summary(
            @RequestParam String fromTime,
            @RequestParam String toTime,
            @RequestParam(defaultValue = "DAY") TrendBucket bucket,
            @RequestParam(defaultValue = "0") int timezoneOffsetMinutes) {
        adminAccessGuard.requireAdmin();
        try {
            return ResponseEntity.ok(ApiResponse.success(dashboardQueryService.summary(
                    LocalDateTime.parse(fromTime), LocalDateTime.parse(toTime), bucket, timezoneOffsetMinutes)));
        } catch (DateTimeParseException exception) {
            throw new BusinessException(40001, "时间格式不正确", HttpStatus.BAD_REQUEST);
        }
    }
}
