package io.github.haishishushu.authcenter.api.common.response;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * 统一错误响应的 data 数据，不包含异常类型、堆栈或内部路径。
 *
 * @param detail    可安全展示的中文错误详情
 * @param traceId   请求追踪标识
 * @param responseTime 服务端生成此响应的时间，固定使用 UTC
 */
public record ErrorData(
        String detail,
        String traceId,
        String responseTime
) {

    /** 错误响应时间格式，例如 2026-08-19 07:39:08。 */
    private static final DateTimeFormatter RESPONSE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);

    /** 校验错误数据必填字段，防止异常处理再次产生无效响应。 */
    public ErrorData {
        Objects.requireNonNull(detail, "detail 不能为空");
        Objects.requireNonNull(traceId, "traceId 不能为空");
        Objects.requireNonNull(responseTime, "responseTime 不能为空");
    }

    /**
     * 创建包含当前 UTC 响应时间的错误数据。
     *
     * @param detail  可安全展示的中文错误详情
     * @param traceId 请求追踪标识
     * @return 错误响应数据
     */
    public static ErrorData of(String detail, String traceId) {
        return new ErrorData(detail, traceId, RESPONSE_TIME_FORMATTER.format(Instant.now()));
    }
}
