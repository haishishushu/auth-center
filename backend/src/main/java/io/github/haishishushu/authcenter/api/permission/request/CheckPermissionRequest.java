package io.github.haishishushu.authcenter.api.permission.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 权限校验请求：不接收 userId 或 appCode，主体只取 JWT sub。
 *
 * @param permission 权限标识，如 order:delete
 */
public record CheckPermissionRequest(
        @NotBlank(message = "权限标识不能为空")
        @Size(max = 100, message = "权限标识长度不能超过 100")
        String permission
) {
}
