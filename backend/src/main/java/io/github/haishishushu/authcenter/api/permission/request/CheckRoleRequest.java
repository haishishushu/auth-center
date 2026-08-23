package io.github.haishishushu.authcenter.api.permission.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 角色校验请求：不接收 userId，主体只取 JWT sub。
 *
 * @param roleCode 角色编码，如 ADMIN
 */
public record CheckRoleRequest(
        @NotBlank(message = "角色编码不能为空")
        @Size(max = 50, message = "角色编码长度不能超过 50")
        @Pattern(regexp = "[A-Z][A-Z0-9_]{2,49}", message = "角色编码格式不正确")
        String roleCode
) {
}
