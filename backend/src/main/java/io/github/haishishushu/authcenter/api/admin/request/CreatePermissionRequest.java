package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 创建权限请求。
 *
 * @param permissionCode 权限标识（应用内唯一，如 order:delete）
 * @param permissionName 权限名称
 * @param module         所属模块
 * @param description    描述（可空）
 */
public record CreatePermissionRequest(
        @NotBlank(message = "权限标识不能为空")
        @Size(max = 100, message = "权限标识长度不能超过 100")
        String permissionCode,

        @NotBlank(message = "权限名称不能为空")
        @Size(max = 50, message = "权限名称长度不能超过 50")
        String permissionName,

        @NotBlank(message = "所属模块不能为空")
        @Size(max = 50, message = "模块长度不能超过 50")
        String module,

        @Size(max = 200, message = "描述长度不能超过 200")
        String description
) {
}
