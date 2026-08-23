package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.Size;

/**
 * 更新业务应用请求：只允许名称与描述；应用编码不可修改。
 *
 * @param appName     应用名称（null 不变）
 * @param description 描述（null 不变，空串清空）
 */
public record UpdateApplicationRequest(
        @Size(max = 100, message = "应用名称长度不能超过 100")
        String appName,

        @Size(max = 200, message = "描述长度不能超过 200")
        String description
) {
}
