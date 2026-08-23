package io.github.haishishushu.authcenter.api.auth.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 标准登录请求：不接收 captchaId/captchaCode，管理端验证码只走 BFF；
 * 也不接收 appCode，目标应用由 X-API-Key 确定。
 *
 * @param username 登录名
 * @param password 明文密码
 */
public record LoginRequest(
        @NotBlank(message = "用户名不能为空")
        @Size(max = 50, message = "用户名长度不能超过 50")
        String username,

        @NotBlank(message = "密码不能为空")
        @Size(max = 64, message = "密码长度不能超过 64")
        String password
) {
}
