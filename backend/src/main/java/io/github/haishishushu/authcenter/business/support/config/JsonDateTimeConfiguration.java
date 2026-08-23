package io.github.haishishushu.authcenter.business.support.config;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;

/**
 * 统一 API 响应中的时间序列化格式。
 * 数据库存储与业务计算继续使用 UTC，响应仅省略 ISO 8601 的 T、毫秒和时区后缀。
 */
@Configuration(proxyBeanMethods = false)
public class JsonDateTimeConfiguration {

    /** 对外 JSON 时间格式，例如 2026-08-19 07:39:08。 */
    private static final DateTimeFormatter RESPONSE_DATE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 为所有 Controller 响应中的 Instant 与 LocalDateTime 注册统一序列化规则。
     * Instant 固定按 UTC 格式化，避免服务器所在时区影响对外接口。
     */
    @Bean
    Jackson2ObjectMapperBuilderCustomizer responseDateTimeCustomizer() {
        return builder -> {
            builder.serializerByType(Instant.class, new JsonSerializer<Instant>() {
                @Override
                public void serialize(Instant value, JsonGenerator generator, SerializerProvider provider)
                        throws IOException {
                    generator.writeString(RESPONSE_DATE_TIME_FORMATTER
                            .withZone(ZoneOffset.UTC)
                            .format(value));
                }
            });
            builder.serializerByType(LocalDateTime.class, new JsonSerializer<LocalDateTime>() {
                @Override
                public void serialize(LocalDateTime value, JsonGenerator generator, SerializerProvider provider)
                        throws IOException {
                    generator.writeString(RESPONSE_DATE_TIME_FORMATTER.format(value));
                }
            });
        };
    }
}
