package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 创建角色请求。
 *
 * @param roleCode    角色编码（应用内唯一）
 * @param roleName    角色名称
 * @param description 描述（可空）
 */
public record CreateRoleRequest(
        @NotBlank(message = "角色编码不能为空")
        @Size(max = 50, message = "角色编码长度不能超过 50")
        String roleCode,

        @NotBlank(message = "角色名称不能为空")
        @Size(max = 50, message = "角色名称长度不能超过 50")
        String roleName,

        @Size(max = 200, message = "描述长度不能超过 200")
        String description
) {
}
