package io.github.haishishushu.authcenter.business.dashboard.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.haishishushu.authcenter.business.dashboard.mapper.DashboardAggregationMapper;
import io.github.haishishushu.authcenter.business.dashboard.mapper.DashboardAggregationMapper.ApiKeyCounts;
import io.github.haishishushu.authcenter.business.dashboard.mapper.DashboardAggregationMapper.ApplicationCounts;
import io.github.haishishushu.authcenter.business.dashboard.mapper.DashboardAggregationMapper.AuditCounts;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import lombok.RequiredArgsConstructor;

/** 工作台全局统计与指定时间范围趋势查询。 */
@Service
@RequiredArgsConstructor
public class DashboardQueryService {

    private static final Duration MAX_RANGE = Duration.ofDays(90);

    private final DashboardAggregationMapper aggregationMapper;

    @Transactional(readOnly = true)
    public DashboardSummary summary(LocalDateTime fromTime, LocalDateTime toTime, TrendBucket bucket,
                                    int timezoneOffsetMinutes) {
        validateRange(fromTime, toTime);
        if (timezoneOffsetMinutes < -840 || timezoneOffsetMinutes > 840) {
            throw new BusinessException(40001, "时区偏移不合法", HttpStatus.BAD_REQUEST);
        }
        ApplicationCounts applications = aggregationMapper.selectApplicationCounts();
        ApiKeyCounts apiKeys = aggregationMapper.selectApiKeyCounts();
        AuditCounts audits = aggregationMapper.selectAuditCounts();
        List<TrendMetric> trend = (bucket == TrendBucket.HOUR
                ? aggregationMapper.selectHourlyTrend(fromTime, toTime, timezoneOffsetMinutes)
                : aggregationMapper.selectDailyTrend(fromTime, toTime, timezoneOffsetMinutes)).stream()
                .map(row -> new TrendMetric(row.getBucket(), String.valueOf(row.getAppId()),
                        row.getAppName(), row.getEventCount()))
                .toList();
        List<ApplicationMetric> ranking = aggregationMapper.selectApplicationRanking().stream()
                .map(row -> new ApplicationMetric(String.valueOf(row.getAppId()),
                        row.getAppName(), row.getEventCount()))
                .toList();
        return new DashboardSummary(
                applications.getTotal(), applications.getEnabled(), applications.getDisabled(),
                apiKeys.getTotal(), apiKeys.getDisabled(), audits.getTotal(), audits.getFailure(),
                audits.getLoginFailure(), trend, ranking);
    }

    private void validateRange(LocalDateTime fromTime, LocalDateTime toTime) {
        if (fromTime == null || toTime == null || fromTime.isAfter(toTime)
                || Duration.between(fromTime, toTime).compareTo(MAX_RANGE) > 0) {
            throw new BusinessException(40001, "时间范围必须有效且不超过 90 天", HttpStatus.BAD_REQUEST);
        }
    }

    public enum TrendBucket {
        HOUR,
        DAY
    }

    public record DashboardSummary(
            long applicationTotal,
            long enabledApplicationTotal,
            long disabledApplicationTotal,
            long apiKeyTotal,
            long disabledApiKeyTotal,
            long auditTotal,
            long failureAuditTotal,
            long loginFailureTotal,
            List<TrendMetric> trend,
            List<ApplicationMetric> ranking) {
    }

    public record TrendMetric(String bucket, String appId, String appName, long count) {
    }

    public record ApplicationMetric(String appId, String appName, long count) {
    }
}
