package io.github.haishishushu.authcenter.api.bff.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 管理端登录请求：必须先通过 GET /bff/session/csrf 获取 CSRF Token；
 * 图形验证码启用时再提交一次性验证码，目标应用由服务端保留管理 Key 确定。
 *
 * @param username    登录名
 * @param password    密码
 * @param captchaId   验证码 ID
 * @param captchaCode 4 位验证码输入（不区分大小写）
 */
public record BffLoginRequest(
        @NotBlank(message = "用户名不能为空")
        @Size(max = 50, message = "用户名长度不能超过 50")
        String username,

        @NotBlank(message = "密码不能为空")
        @Size(max = 64, message = "密码长度不能超过 64")
        String password,

        @Size(max = 100, message = "验证码 ID 长度不能超过 100")
        String captchaId,

        @Size(max = 16, message = "验证码长度不能超过 16")
        String captchaCode
) {
}
