package io.github.haishishushu.authcenter.api.admin.request;

import java.util.List;

import jakarta.validation.constraints.NotNull;

/**
 * 全量设置用户角色请求：角色必须与用户同属一个应用。
 *
 * @param roleIds 角色 ID 全集（空数组表示清空）
 */
public record SetUserRolesRequest(
        @NotNull(message = "角色列表不能为空")
        List<Long> roleIds
) {
}
