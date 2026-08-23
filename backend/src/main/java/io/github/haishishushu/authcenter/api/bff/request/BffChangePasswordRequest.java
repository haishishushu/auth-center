package io.github.haishishushu.authcenter.api.bff.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 管理端修改本人密码请求体；响应不携带任何凭证，成功后需重新登录。 */
public record BffChangePasswordRequest(
        @NotBlank(message = "当前密码不能为空")
        @Size(max = 72, message = "当前密码长度不能超过 72")
        String oldPassword,

        @NotBlank(message = "新密码不能为空")
        @Size(min = 12, max = 64, message = "新密码长度须为 12-64 个字符")
        String newPassword
) {
}
