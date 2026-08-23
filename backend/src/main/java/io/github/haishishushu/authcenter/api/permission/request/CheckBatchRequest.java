package io.github.haishishushu.authcenter.api.permission.request;

import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

/**
 * 批量权限校验请求：单次最多 100 个权限，去重后执行校验；
 * 不接收 userId，主体只取 JWT sub。
 *
 * @param permissions 权限标识数组
 */
public record CheckBatchRequest(
        @NotEmpty(message = "权限列表不能为空")
        @Size(max = 100, message = "单次最多校验 100 个权限")
        List<@Size(max = 100, message = "权限标识长度不能超过 100") String> permissions
) {
}
