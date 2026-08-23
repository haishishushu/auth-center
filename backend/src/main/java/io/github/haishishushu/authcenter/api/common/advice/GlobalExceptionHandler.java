package io.github.haishishushu.authcenter.api.common.advice;

import io.github.haishishushu.authcenter.api.common.response.ApiResponse;
import io.github.haishishushu.authcenter.api.common.response.ErrorData;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.web.RequestTraceFilter;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 将 Spring MVC 内的异常统一转换为安全、稳定的 HTTP 错误响应。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 仅服务端日志记录未知异常堆栈，响应不得返回堆栈。 */
    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 追踪上下文异常缺失时使用的兜底标识。 */
    private static final String UNKNOWN_TRACE_ID = "unknown";

    /**
     * 返回业务异常明确声明的状态、错误码和安全消息。
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<ErrorData>> handleBusinessException(BusinessException exception) {
        return ResponseEntity
                .status(exception.getStatus())
                .body(ApiResponse.error(exception.getCode(), exception.getMessage(), currentTraceId()));
    }

    /**
     * 参数校验失败统一返回同一错误，避免接口间错误结构漂移。
     */
    @ExceptionHandler({MethodArgumentNotValidException.class, ConstraintViolationException.class})
    public ResponseEntity<ApiResponse<ErrorData>> handleValidationException(Exception exception) {
        return errorResponse(
                HttpStatus.BAD_REQUEST,
                40001,
                "参数校验失败"
        );
    }

    /**
     * 请求体无法解析时返回通用格式错误，不暴露解析器细节。
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<ErrorData>> handleUnreadableMessage(HttpMessageNotReadableException exception) {
        return errorResponse(
                HttpStatus.BAD_REQUEST,
                40002,
                "请求体格式错误"
        );
    }

    /**
     * 捕获未预期异常并记录完整服务端日志，对外只返回通用消息。
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<ErrorData>> handleUnexpectedException(Exception exception) {
        String traceId = currentTraceId();
        LOGGER.error("Unhandled exception, traceId={}", traceId, exception);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error(50000, "系统内部错误", traceId));
    }

    /**
     * 创建携带当前 Trace ID 的错误响应。
     */
    private ResponseEntity<ApiResponse<ErrorData>> errorResponse(HttpStatus status, int code, String detail) {
        return ResponseEntity.status(status).body(ApiResponse.error(code, detail, currentTraceId()));
    }

    /**
     * 从请求日志上下文读取 Trace ID，避免错误处理生成不同标识。
     */
    private String currentTraceId() {
        String traceId = MDC.get(RequestTraceFilter.TRACE_ID_MDC_KEY);
        return traceId == null ? UNKNOWN_TRACE_ID : traceId;
    }
}
