package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.Size;

/**
 * 更新角色请求：编码、名称、描述均可选更新。
 *
 * @param roleCode    新角色编码（null 不变）
 * @param roleName    新名称（null 不变）
 * @param description 新描述（null 不变，空串清空）
 */
public record UpdateRoleRequest(
        @Size(max = 50, message = "角色编码长度不能超过 50")
        String roleCode,

        @Size(max = 50, message = "角色名称长度不能超过 50")
        String roleName,

        @Size(max = 200, message = "描述长度不能超过 200")
        String description
) {
}
