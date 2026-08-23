package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.NotNull;

/**
 * 启用/禁用 API Key 请求：只允许 1-启用与 2-禁用互切。
 *
 * @param status 目标状态数字码
 */
public record UpdateApiKeyStatusRequest(
        @NotNull(message = "状态不能为空")
        Integer status
) {
}
