package io.github.haishishushu.authcenter.business.dashboard.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import io.github.haishishushu.authcenter.business.support.testinfra.MySqlTestContainer;

/** 工作台聚合 SQL 在真实 MySQL 8 上的语法与结果映射测试。 */
class DashboardAggregationMapperIntegrationTest extends MySqlTestContainer {

    @Autowired
    private DashboardAggregationMapper mapper;

    @Test
    void executesAllDashboardAggregateQueries() {
        LocalDateTime from = LocalDateTime.now().minusDays(1);
        LocalDateTime to = LocalDateTime.now().plusDays(1);

        assertThat(mapper.selectApplicationCounts()).isNotNull();
        assertThat(mapper.selectApiKeyCounts()).isNotNull();
        assertThat(mapper.selectAuditCounts()).isNotNull();
        assertThat(mapper.selectHourlyTrend(from, to, 480)).isNotNull();
        assertThat(mapper.selectDailyTrend(from, to, 480)).isNotNull();
        assertThat(mapper.selectApplicationRanking()).isNotNull();
    }
}
