package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.NotNull;

/** 审计记录开关请求。 */
public record UpdateAuditLoggingSettingsRequest(
        @NotNull(message = "审计日志开关不能为空")
        Boolean enabled
) {
}
