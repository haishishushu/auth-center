package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 创建业务应用请求：只登记应用基本信息，API Key 单独创建。
 *
 * @param appCode     应用编码（全局唯一，创建后不可修改）
 * @param appName     应用名称
 * @param description 应用描述（可空）
 */
public record CreateApplicationRequest(
        @NotBlank(message = "应用编码不能为空")
        @Size(max = 50, message = "应用编码长度不能超过 50")
        String appCode,

        @NotBlank(message = "应用名称不能为空")
        @Size(max = 100, message = "应用名称长度不能超过 100")
        String appName,

        @Size(max = 200, message = "描述长度不能超过 200")
        String description
) {
}
