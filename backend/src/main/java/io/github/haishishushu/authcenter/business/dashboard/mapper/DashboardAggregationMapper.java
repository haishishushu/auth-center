package io.github.haishishushu.authcenter.business.dashboard.mapper;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import lombok.Data;

/** 工作台数据库聚合查询，避免使用分页明细推算全局指标。 */
@Mapper
public interface DashboardAggregationMapper {

    @Select("""
            SELECT COUNT(*) AS total,
                   COALESCE(SUM(status = 1), 0) AS enabled,
                   COALESCE(SUM(status = 2), 0) AS disabled
              FROM sys_application
            """)
    ApplicationCounts selectApplicationCounts();

    @Select("""
            SELECT COUNT(*) AS total,
                   COALESCE(SUM(k.status = 2), 0) AS disabled
              FROM sys_api_key k
              JOIN sys_application a ON a.id = k.app_id
             WHERE a.app_code != 'AUTH_CENTER_ADMIN'
            """)
    ApiKeyCounts selectApiKeyCounts();

    @Select("""
            SELECT COUNT(*) AS total,
                   COALESCE(SUM(result = 2), 0) AS failure,
                   COALESCE(SUM(event_type = 7), 0) AS login_failure
              FROM sys_audit_log
            """)
    AuditCounts selectAuditCounts();

    @Select("""
            SELECT DATE_FORMAT(DATE_ADD(l.operation_time, INTERVAL #{timezoneOffsetMinutes} MINUTE),
                               '%Y-%m-%dT%H:00:00') AS bucket,
                   a.id AS app_id,
                   a.app_name,
                   COUNT(*) AS event_count
              FROM sys_audit_log l
              JOIN sys_application a ON a.id = l.app_id
             WHERE a.app_code != 'AUTH_CENTER_ADMIN'
               AND l.operation_time >= #{fromTime}
               AND l.operation_time <= #{toTime}
             GROUP BY DATE_FORMAT(DATE_ADD(l.operation_time, INTERVAL #{timezoneOffsetMinutes} MINUTE),
                                  '%Y-%m-%dT%H:00:00'), a.id, a.app_name
             ORDER BY bucket, a.id
            """)
    List<TrendRow> selectHourlyTrend(@Param("fromTime") LocalDateTime fromTime,
                                     @Param("toTime") LocalDateTime toTime,
                                     @Param("timezoneOffsetMinutes") int timezoneOffsetMinutes);

    @Select("""
            SELECT DATE_FORMAT(DATE_ADD(l.operation_time, INTERVAL #{timezoneOffsetMinutes} MINUTE),
                               '%Y-%m-%dT00:00:00') AS bucket,
                   a.id AS app_id,
                   a.app_name,
                   COUNT(*) AS event_count
              FROM sys_audit_log l
              JOIN sys_application a ON a.id = l.app_id
             WHERE a.app_code != 'AUTH_CENTER_ADMIN'
               AND l.operation_time >= #{fromTime}
               AND l.operation_time <= #{toTime}
             GROUP BY DATE_FORMAT(DATE_ADD(l.operation_time, INTERVAL #{timezoneOffsetMinutes} MINUTE),
                                  '%Y-%m-%dT00:00:00'), a.id, a.app_name
             ORDER BY bucket, a.id
            """)
    List<TrendRow> selectDailyTrend(@Param("fromTime") LocalDateTime fromTime,
                                    @Param("toTime") LocalDateTime toTime,
                                    @Param("timezoneOffsetMinutes") int timezoneOffsetMinutes);

    @Select("""
            SELECT a.id AS app_id, a.app_name, COUNT(*) AS event_count
              FROM sys_audit_log l
              JOIN sys_application a ON a.id = l.app_id
             WHERE a.app_code != 'AUTH_CENTER_ADMIN'
             GROUP BY a.id, a.app_name
             ORDER BY event_count DESC, a.id
             LIMIT 10
            """)
    List<RankingRow> selectApplicationRanking();

    @Data
    class ApplicationCounts {
        private long total;
        private long enabled;
        private long disabled;
    }

    @Data
    class ApiKeyCounts {
        private long total;
        private long disabled;
    }

    @Data
    class AuditCounts {
        private long total;
        private long failure;
        private long loginFailure;
    }

    @Data
    class TrendRow {
        private String bucket;
        private Long appId;
        private String appName;
        private long eventCount;
    }

    @Data
    class RankingRow {
        private Long appId;
        private String appName;
        private long eventCount;
    }
}
