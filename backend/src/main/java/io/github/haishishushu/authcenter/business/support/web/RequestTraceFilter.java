package io.github.haishishushu.authcenter.business.support.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * 为每个 HTTP 请求生成服务端可信 Trace ID，并写入日志上下文和响应头。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestTraceFilter extends OncePerRequestFilter {

    /** 返回给调用方的 Trace ID 响应头名称。 */
    public static final String TRACE_ID_HEADER = "X-Trace-Id";

    /** 日志 MDC 中保存 Trace ID 的键名。 */
    public static final String TRACE_ID_MDC_KEY = "traceId";

    /**
     * 在安全过滤器之前建立追踪上下文，不采用客户端提交的 Trace ID。
     */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        // UUID v4 去除连字符后得到 32 位小写十六进制标识。
        String traceId = UUID.randomUUID().toString().replace("-", "");
        MDC.put(TRACE_ID_MDC_KEY, traceId);
        response.setHeader(TRACE_ID_HEADER, traceId);

        try {
            filterChain.doFilter(request, response);
        } finally {
            // 容器线程会被复用，请求完成后必须清理，防止日志串号。
            MDC.remove(TRACE_ID_MDC_KEY);
        }
    }
}
