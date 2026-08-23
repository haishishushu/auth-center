package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.Size;

/**
 * 更新权限请求：标识、名称、模块、描述均可选更新。
 *
 * @param permissionCode 新权限标识（null 不变）
 * @param permissionName 新名称（null 不变）
 * @param module         新模块（null 不变）
 * @param description    新描述（null 不变，空串清空）
 */
public record UpdatePermissionRequest(
        @Size(max = 100, message = "权限标识长度不能超过 100")
        String permissionCode,

        @Size(max = 50, message = "权限名称长度不能超过 50")
        String permissionName,

        @Size(max = 50, message = "模块长度不能超过 50")
        String module,

        @Size(max = 200, message = "描述长度不能超过 200")
        String description
) {
}
