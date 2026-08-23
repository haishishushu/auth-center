package io.github.haishishushu.authcenter.api.admin.request;

import java.util.Set;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

/**
 * 更新 API Key 元数据请求：仅允许更新名称与授权范围，绝不处理 Key 明文。
 *
 * @param name   Key 名称
 * @param scopes 授权范围（AUTH/INTROSPECT/PERMISSION_CHECK/PERMISSION_SYNC）
 */
public record UpdateApiKeyRequest(
        @NotBlank(message = "名称不能为空")
        @Size(max = 100, message = "名称长度不能超过 100")
        String name,

        @NotEmpty(message = "至少选择一个授权范围")
        Set<String> scopes
) {
}
