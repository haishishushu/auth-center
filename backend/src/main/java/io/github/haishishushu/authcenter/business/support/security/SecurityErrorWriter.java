package io.github.haishishushu.authcenter.business.support.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.haishishushu.authcenter.business.support.web.RequestTraceFilter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * 将进入 Spring MVC 之前发生的认证或授权拒绝转换为稳定 JSON 响应。
 */
@Component
public class SecurityErrorWriter implements AuthenticationEntryPoint, AccessDeniedHandler {

    /** 第一阶段所有非白名单请求统一按禁止访问处理。 */
    private static final int ACCESS_DENIED_STATUS = HttpServletResponse.SC_FORBIDDEN;

    /** 安全拒绝使用的稳定错误码。 */
    private static final int ACCESS_DENIED_CODE = 40301;

    /** 认证失败（凭证缺失或无效）使用的稳定错误码。 */
    private static final int UNAUTHORIZED_CODE = 40101;

    /** 所有错误响应顶层固定使用 error。 */
    private static final String ERROR_MESSAGE = "error";

    /** 安全拒绝详情使用固定中文文案，避免泄漏内部判断原因。 */
    private static final String ACCESS_DENIED_DETAIL = "访问被拒绝";

    /** 凭证无效详情使用固定中文文案，不区分缺失、禁用或撤销等内部原因。 */
    private static final String UNAUTHORIZED_DETAIL = "凭证无效或缺失";

    /** 仅在追踪过滤器未执行的异常情况下使用的兜底值。 */
    private static final String UNKNOWN_TRACE_ID = "unknown";

    /** 安全错误响应时间格式，例如 2026-08-19 07:39:08。 */
    private static final DateTimeFormatter RESPONSE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);

    /** 复用 Spring Boot 统一配置的 JSON 序列化器。 */
    private final ObjectMapper objectMapper;

    /**
     * @param objectMapper JSON 序列化器
     */
    public SecurityErrorWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 处理匿名请求无法建立身份时的安全拒绝。
     */
    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception
    ) throws IOException, ServletException {
        write(response);
    }

    /**
     * 处理已进入安全链但权限不足时的安全拒绝。
     */
    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            org.springframework.security.access.AccessDeniedException exception
    ) throws IOException, ServletException {
        write(response);
    }

    /**
     * 写入统一安全错误响应（进入 MVC 前的安全拒绝固定 403/40301）。
     */
    private void write(HttpServletResponse response) throws IOException {
        write(response, ACCESS_DENIED_STATUS, ACCESS_DENIED_CODE, ACCESS_DENIED_DETAIL);
    }

    /**
     * 写入认证失败响应：API Key 缺失或无效、JWT 无效等统一 401/40101，
     * 不暴露具体失败原因。
     *
     * @param response HTTP 响应
     * @throws IOException 写入失败
     */
    public void writeUnauthorized(HttpServletResponse response) throws IOException {
        write(response, HttpServletResponse.SC_UNAUTHORIZED, UNAUTHORIZED_CODE, UNAUTHORIZED_DETAIL);
    }

    /**
     * 把业务异常映射为统一错误响应（进入 MVC 前被过滤器拦截时使用），
     * 状态与业务码来自异常本身。
     *
     * @param response  HTTP 响应
     * @param exception 业务异常
     * @throws IOException 写入失败
     */
    public void writeBusinessException(HttpServletResponse response,
                                        io.github.haishishushu.authcenter.business.support.exception.BusinessException exception)
            throws IOException {
        write(response, exception.getStatus().value(), exception.getCode(), exception.getMessage());
    }

    /**
     * 写入不含内部异常信息的统一安全错误响应。
     */
    private void write(HttpServletResponse response, int status, int code, String detail) throws IOException {
        // 响应一旦提交就不能再次写入，否则可能破坏已有响应体。
        if (response.isCommitted()) {
            return;
        }

        String traceId = MDC.get(RequestTraceFilter.TRACE_ID_MDC_KEY);
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(
                response.getOutputStream(),
                new SecurityErrorResponse(
                        code,
                        ERROR_MESSAGE,
                        new SecurityErrorData(
                                detail,
                                traceId == null ? UNKNOWN_TRACE_ID : traceId,
                                RESPONSE_TIME_FORMATTER.format(Instant.now())
                        )
                )
        );
    }

    /**
     * 安全过滤链专用响应模型，避免 business 包反向依赖 api 包。
     */
    private record SecurityErrorResponse(
            int code,
            String message,
            SecurityErrorData data
    ) {
    }

    /**
     * 安全过滤链专用错误数据，所有具体信息都位于顶层 data 中。
     */
    private record SecurityErrorData(
            String detail,
            String traceId,
            String responseTime
    ) {
    }
}
