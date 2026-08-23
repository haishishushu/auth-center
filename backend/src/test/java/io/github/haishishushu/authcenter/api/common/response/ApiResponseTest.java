package io.github.haishishushu.authcenter.api.common.response;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证统一响应的数字状态码、固定消息和数据字段约定。
 */
class ApiResponseTest {

    /** 验证成功响应的顶层只包含数字状态码、固定消息和业务数据。 */
    @Test
    void shouldCreateSuccessResponseWithStableFields() {
        ApiResponse<String> response = ApiResponse.success("payload");

        assertThat(response.code()).isEqualTo(200);
        assertThat(response.message()).isEqualTo("success");
        assertThat(response.data()).isEqualTo("payload");
        assertThat(Arrays.stream(ApiResponse.class.getRecordComponents())
                .map(component -> component.getName()))
                .containsExactly("code", "message", "data");
    }

    /** 验证错误详情和追踪信息全部放在 data 中。 */
    @Test
    void shouldCreateErrorResponseWithDetailsInsideData() {
        ApiResponse<ErrorData> response = ApiResponse.error(
                40001,
                "参数校验失败",
                "trace-456"
        );

        assertThat(response.code()).isEqualTo(40001);
        assertThat(response.message()).isEqualTo("error");
        assertThat(response.data().detail()).isEqualTo("参数校验失败");
        assertThat(response.data().traceId()).isEqualTo("trace-456");
        assertThat(response.data().responseTime()).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        assertThat(Arrays.stream(ErrorData.class.getRecordComponents())
                .map(component -> component.getName()))
                .containsExactly("detail", "traceId", "responseTime");
    }
}
