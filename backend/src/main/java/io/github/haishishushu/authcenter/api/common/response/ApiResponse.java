package io.github.haishishushu.authcenter.api.common.response;

import java.util.Objects;
import java.util.Set;

/**
 * 普通业务接口的统一响应，顶层固定只包含状态码、消息和数据。
 *
 * @param code    数字业务码
 * @param message 固定为 success 或 error
 * @param data    实际响应数据
 * @param <T>     响应数据类型
 */
public record ApiResponse<T>(
        int code,
        String message,
        T data
) {

    /** 成功响应使用的固定业务码。 */
    private static final int SUCCESS_CODE = 200;

    /** 成功响应使用的固定说明。 */
    private static final String SUCCESS_MESSAGE = "success";

    /** 错误响应使用的固定说明。 */
    private static final String ERROR_MESSAGE = "error";

    /** 对外响应只允许出现这两种固定消息。 */
    private static final Set<String> ALLOWED_MESSAGES = Set.of(SUCCESS_MESSAGE, ERROR_MESSAGE);

    /**
     * 在创建响应时校验固定契约，避免输出非数字码或任意消息。
     */
    public ApiResponse {
        if (code <= 0) {
            throw new IllegalArgumentException("code 必须是正整数");
        }
        Objects.requireNonNull(message, "message 不能为空");
        if (!ALLOWED_MESSAGES.contains(message)) {
            throw new IllegalArgumentException("message 只能是 success 或 error");
        }
    }

    /**
     * 创建统一成功响应。
     *
     * @param data 业务响应数据
     * @param <T>  业务数据类型
     * @return 统一成功响应
     */
    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(SUCCESS_CODE, SUCCESS_MESSAGE, data);
    }

    /**
     * 创建统一错误响应，具体错误信息全部放入 data。
     *
     * @param code    数字错误码
     * @param detail  可安全展示的中文错误详情
     * @param traceId 请求追踪标识
     * @return 统一错误响应
     */
    public static ApiResponse<ErrorData> error(int code, String detail, String traceId) {
        return new ApiResponse<>(code, ERROR_MESSAGE, ErrorData.of(detail, traceId));
    }
}
