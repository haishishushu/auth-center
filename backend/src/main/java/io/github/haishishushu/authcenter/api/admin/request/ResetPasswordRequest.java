package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 管理员重置用户密码请求。
 *
 * @param newPassword 新密码明文（12 至 64 字符，UTF-8 不超过 72 字节）
 */
public record ResetPasswordRequest(
        @NotBlank(message = "新密码不能为空")
        @Size(max = 64, message = "密码长度不能超过 64")
        String newPassword
) {
}
