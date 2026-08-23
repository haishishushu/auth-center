package io.github.haishishushu.authcenter.business.support.exception;

import org.springframework.http.HttpStatus;

import java.util.Objects;

/**
 * 表示可以预期并安全返回给调用方的业务异常。
 */
public class BusinessException extends RuntimeException {

    /** 调用方可据此稳定处理错误，不能使用异常类名代替。 */
    private final int code;

    /** 该业务错误对应的 HTTP 状态。 */
    private final HttpStatus status;

    /**
     * 创建业务异常并校验必要字段。
     *
     * @param code    稳定错误码
     * @param message 可安全返回给调用方的错误说明
     * @param status  HTTP 状态
     */
    public BusinessException(int code, String message, HttpStatus status) {
        super(Objects.requireNonNull(message, "message 不能为空"));
        if (code <= 0) {
            throw new IllegalArgumentException("code 必须是正整数");
        }
        this.code = code;
        this.status = Objects.requireNonNull(status, "status 不能为空");
    }

    /**
     * @return 稳定错误码
     */
    public int getCode() {
        return code;
    }

    /**
     * @return 业务错误对应的 HTTP 状态
     */
    public HttpStatus getStatus() {
        return status;
    }
}
