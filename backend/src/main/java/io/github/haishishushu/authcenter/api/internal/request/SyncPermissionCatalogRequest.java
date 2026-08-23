package io.github.haishishushu.authcenter.api.internal.request;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

/**
 * 第三方服务权限目录同步请求。
 *
 * @param serviceVersion 当前服务构建版本；同一版本的目录内容必须不可变
 * @param permissions 当前服务完整权限目录，单次最多 500 项
 */
public record SyncPermissionCatalogRequest(
        @NotBlank(message = "服务版本不能为空")
        @Size(max = 64, message = "服务版本长度不能超过 64")
        String serviceVersion,

        @NotEmpty(message = "权限目录不能为空")
        @Size(max = 500, message = "单次最多同步 500 个权限")
        List<@Valid PermissionItem> permissions
) {

    /**
     * 权限目录项；权限编码是应用内稳定标识，不与具体接口地址绑定。
     *
     * @param permissionCode 权限编码，例如 order:delete
     * @param permissionName 权限名称
     * @param module         所属模块
     * @param description    权限说明（可空）
     */
    public record PermissionItem(
            @NotBlank(message = "权限编码不能为空")
            @Size(max = 100, message = "权限编码长度不能超过 100")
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
}
