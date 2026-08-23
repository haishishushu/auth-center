package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 全量设置角色权限请求：权限必须与角色同属一个应用。
 *
 * @param permissionIds 权限 ID 全集（空数组表示清空）
 */
public record SetRolePermissionsRequest(
        @NotNull(message = "权限列表不能为空")
        List<Long> permissionIds
) {
}
