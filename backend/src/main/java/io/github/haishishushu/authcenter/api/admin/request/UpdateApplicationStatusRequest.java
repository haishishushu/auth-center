package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.NotNull;

/**
 * 启用/禁用业务应用请求：只允许 1-启用 与 2-禁用 互切；
 * 3-删除 是终态，不得通过本接口设置或恢复。
 *
 * @param status 目标状态数字码
 */
public record UpdateApplicationStatusRequest(
        @NotNull(message = "状态不能为空")
        Integer status
) {
}
