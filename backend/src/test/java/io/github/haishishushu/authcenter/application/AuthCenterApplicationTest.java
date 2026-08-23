package io.github.haishishushu.authcenter.application;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.haishishushu.authcenter.AuthCenterApplication;
import io.github.haishishushu.authcenter.business.support.testinfra.MySqlTestContainer;

/**
 * 验证后端应用 Spring Context 在真实 MySQL 数据源与最新结构脚本下可以正常加载。
 */
class AuthCenterApplicationTest extends MySqlTestContainer {

    @Autowired
    private ObjectMapper objectMapper;

    /** 验证启动类、数据源与 MyBatis-Plus 自动装配之间不存在装配错误。 */
    @Test
    void contextLoads() {
    }

    /** 验证所有 API 响应使用统一的秒级 UTC 时间文本格式。 */
    @Test
    void shouldSerializeResponseDateTimesWithUnifiedFormat() throws Exception {
        JsonNode body = objectMapper.readTree(objectMapper.writeValueAsString(Map.of(
                "instant", Instant.parse("2026-08-19T07:39:08.821996300Z"),
                "localDateTime", LocalDateTime.of(2026, 8, 19, 7, 39, 8))));

        org.assertj.core.api.Assertions.assertThat(body.get("instant").asText())
                .isEqualTo("2026-08-19 07:39:08");
        org.assertj.core.api.Assertions.assertThat(body.get("localDateTime").asText())
                .isEqualTo("2026-08-19 07:39:08");
    }
}
