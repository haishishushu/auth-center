package io.github.haishishushu.authcenter.api.common.advice;

import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 仅供全局异常处理测试使用，不会进入生产 JAR 的测试 Controller。
 */
@RestController
class ExceptionTestController {

    /** 主动抛出可预期业务异常。 */
    @GetMapping("/test/business-error")
    void businessError() {
        throw new BusinessException(40901, "测试业务冲突", HttpStatus.CONFLICT);
    }

    /** 通过空名称触发 Jakarta Validation 参数校验异常。 */
    @PostMapping("/test/validation-error")
    void validationError(@Valid @RequestBody TestRequest request) {
    }

    /** 主动抛出包含敏感详情的未知异常，验证响应不会泄漏。 */
    @GetMapping("/test/unexpected-error")
    void unexpectedError() {
        throw new IllegalStateException("sensitive internal detail");
    }

    /** 测试参数模型，名称不能为空。 */
    record TestRequest(@NotBlank String name) {
    }
}
