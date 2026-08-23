package io.github.haishishushu.authcenter.api.common.advice;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.haishishushu.authcenter.business.support.web.RequestTraceFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 验证 Spring MVC 异常被转换为统一、安全且可追踪的错误响应。
 */
class GlobalExceptionHandlerTest {

    /** 用于读取并断言 JSON 错误响应。 */
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    /** 使用独立 MockMvc，确保测试 Controller 不进入生产上下文。 */
    private MockMvc mockMvc;

    /** 为每个测试重新建立包含异常处理器和 Trace 过滤器的 MVC 环境。 */
    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ExceptionTestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new RequestTraceFilter())
                .build();
    }

    /** 验证业务异常保留明确声明的 HTTP 状态和数字业务码。 */
    @Test
    void shouldMapBusinessException() throws Exception {
        MvcResult result = mockMvc.perform(get("/test/business-error"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901))
                .andExpect(jsonPath("$.message").value("error"))
                .andExpect(jsonPath("$.data.detail").value("测试业务冲突"))
                .andReturn();

        assertMatchingTraceIds(result);
    }

    /** 验证 DTO 参数校验失败返回固定错误结构。 */
    @Test
    void shouldMapValidationError() throws Exception {
        MvcResult result = mockMvc.perform(post("/test/validation-error")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message").value("error"))
                .andExpect(jsonPath("$.data.detail").value("参数校验失败"))
                .andReturn();

        assertMatchingTraceIds(result);
    }

    /** 验证无法解析的 JSON 不会返回底层解析器错误。 */
    @Test
    void shouldMapMalformedJson() throws Exception {
        MvcResult result = mockMvc.perform(post("/test/validation-error")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40002))
                .andExpect(jsonPath("$.message").value("error"))
                .andExpect(jsonPath("$.data.detail").value("请求体格式错误"))
                .andReturn();

        assertMatchingTraceIds(result);
    }

    /** 验证未知异常的类型、消息和堆栈不会出现在响应中。 */
    @Test
    void shouldHideUnexpectedExceptionDetails() throws Exception {
        MvcResult result = mockMvc.perform(get("/test/unexpected-error"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(50000))
                .andExpect(jsonPath("$.message").value("error"))
                .andExpect(jsonPath("$.data.detail").value("系统内部错误"))
                .andReturn();

        assertMatchingTraceIds(result);
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain("IllegalStateException", "sensitive internal detail");
    }

    /** 验证响应体与响应头使用同一个请求 Trace ID。 */
    private void assertMatchingTraceIds(MvcResult result) throws Exception {
        String headerTraceId = result.getResponse().getHeader(RequestTraceFilter.TRACE_ID_HEADER);
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());

        assertThat(headerTraceId).matches("[0-9a-f]{32}");
        assertThat(body.get("data").get("traceId").asText()).isEqualTo(headerTraceId);
        assertThat(body.get("data").get("responseTime").asText())
                .matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        assertThat(body.size()).isEqualTo(3);
    }
}
