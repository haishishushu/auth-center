package io.github.haishishushu.authcenter.api.auth.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 修改本人密码请求：必须先验证旧密码；新密码执行统一密码策略。
 *
 * @param oldPassword 旧密码
 * @param newPassword 新密码
 */
public record ChangePasswordRequest(
        @NotBlank(message = "旧密码不能为空")
        String oldPassword,

        @NotBlank(message = "新密码不能为空")
        @Size(min = 12, max = 64, message = "新密码长度必须在 12 至 64 个字符之间")
        String newPassword
) {
}
