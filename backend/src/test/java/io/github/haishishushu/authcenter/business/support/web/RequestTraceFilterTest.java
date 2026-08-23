package io.github.haishishushu.authcenter.business.support.web;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证请求追踪标识由服务端生成，并在请求完成后正确清理。
 */
class RequestTraceFilterTest {

    /** 被测过滤器不依赖 Spring Context，可直接创建。 */
    private final RequestTraceFilter filter = new RequestTraceFilter();

    /** 验证客户端无法伪造 Trace ID，且 MDC 不会污染后续请求。 */
    @Test
    void shouldGenerateServerTraceIdAndClearMdcAfterRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestTraceFilter.TRACE_ID_HEADER, "client-controlled-value");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> traceIdInsideChain = new AtomicReference<>();

        filter.doFilter(request, response, (servletRequest, servletResponse) ->
                traceIdInsideChain.set(MDC.get(RequestTraceFilter.TRACE_ID_MDC_KEY))
        );

        assertThat(traceIdInsideChain.get()).matches("[0-9a-f]{32}");
        assertThat(traceIdInsideChain.get()).isNotEqualTo("client-controlled-value");
        assertThat(response.getHeader(RequestTraceFilter.TRACE_ID_HEADER))
                .isEqualTo(traceIdInsideChain.get());
        assertThat(MDC.get(RequestTraceFilter.TRACE_ID_MDC_KEY)).isNull();
    }
}
