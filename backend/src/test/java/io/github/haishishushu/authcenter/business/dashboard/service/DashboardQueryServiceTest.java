package io.github.haishishushu.authcenter.business.dashboard.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.github.haishishushu.authcenter.business.dashboard.mapper.DashboardAggregationMapper;
import io.github.haishishushu.authcenter.business.dashboard.mapper.DashboardAggregationMapper.ApiKeyCounts;
import io.github.haishishushu.authcenter.business.dashboard.mapper.DashboardAggregationMapper.ApplicationCounts;
import io.github.haishishushu.authcenter.business.dashboard.mapper.DashboardAggregationMapper.AuditCounts;
import io.github.haishishushu.authcenter.business.dashboard.mapper.DashboardAggregationMapper.RankingRow;
import io.github.haishishushu.authcenter.business.dashboard.mapper.DashboardAggregationMapper.TrendRow;
import io.github.haishishushu.authcenter.business.dashboard.service.DashboardQueryService.TrendBucket;

@ExtendWith(MockitoExtension.class)
class DashboardQueryServiceTest {

    @Mock
    private DashboardAggregationMapper aggregationMapper;

    @InjectMocks
    private DashboardQueryService service;

    @Test
    void returnsDatabaseAggregatesWithoutPagingDetailRows() {
        ApplicationCounts applications = new ApplicationCounts();
        applications.setTotal(321);
        applications.setEnabled(300);
        applications.setDisabled(21);
        ApiKeyCounts apiKeys = new ApiKeyCounts();
        apiKeys.setTotal(1_500);
        apiKeys.setDisabled(8);
        AuditCounts audits = new AuditCounts();
        audits.setTotal(98_765);
        audits.setFailure(123);
        audits.setLoginFailure(45);
        TrendRow trend = new TrendRow();
        trend.setBucket("2026-08-22T10:00:00");
        trend.setAppId(9L);
        trend.setAppName("订单中心");
        trend.setEventCount(432);
        RankingRow ranking = new RankingRow();
        ranking.setAppId(9L);
        ranking.setAppName("订单中心");
        ranking.setEventCount(50_000);
        LocalDateTime from = LocalDateTime.of(2026, 8, 22, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 8, 22, 23, 59, 59);

        when(aggregationMapper.selectApplicationCounts()).thenReturn(applications);
        when(aggregationMapper.selectApiKeyCounts()).thenReturn(apiKeys);
        when(aggregationMapper.selectAuditCounts()).thenReturn(audits);
        when(aggregationMapper.selectHourlyTrend(from, to, 480)).thenReturn(List.of(trend));
        when(aggregationMapper.selectApplicationRanking()).thenReturn(List.of(ranking));

        var summary = service.summary(from, to, TrendBucket.HOUR, 480);

        assertThat(summary.applicationTotal()).isEqualTo(321);
        assertThat(summary.apiKeyTotal()).isEqualTo(1_500);
        assertThat(summary.auditTotal()).isEqualTo(98_765);
        assertThat(summary.trend()).singleElement().satisfies(item -> assertThat(item.count()).isEqualTo(432));
        assertThat(summary.ranking()).singleElement().satisfies(item -> assertThat(item.count()).isEqualTo(50_000));
    }
}
