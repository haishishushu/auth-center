package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotEmpty;

import java.util.Set;

/**
 * 创建 API Key 请求：新 Key 创建后立即启用，明文只在创建响应出现一次；
 * scopes 禁止 ADMIN_API，该范围只属于系统初始化的保留管理 Key。
 *
 * @param name   用途名称
 * @param scopes 授权范围（AUTH/INTROSPECT/PERMISSION_CHECK/PERMISSION_SYNC）
 */
public record CreateApiKeyRequest(
        @NotBlank(message = "名称不能为空")
        @Size(max = 100, message = "名称长度不能超过 100")
        String name,

        @NotEmpty(message = "至少选择一个授权范围")
        Set<String> scopes
) {
}
