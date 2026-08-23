package io.github.haishishushu.authcenter.business.auth.model;

import java.util.Set;

/**
 * 通过三级准入链路验证的 API Key 上下文：只有 Key 状态、所属应用状态
 * 与 scope 全部校验通过才会产生该对象，作为后续请求的可信应用身份。
 *
 * @param keyId        Key 的公开标识（十六进制）
 * @param appId        所属应用 ID
 * @param appCode      所属应用编码（用于 JWT aud 比对）
 * @param appStatusId  所属应用状态数字码
 * @param scopes       允许调用的功能范围
 */
public record ApiKeyAdmission(
        String keyId,
        long appId,
        String appCode,
        int appStatusId,
        Set<String> scopes
) {

    /** 应用启用状态数字码。 */
    public static final int APP_ACTIVE_CODE = 1;

    /**
     * @param scope 调用范围
     * @return 是否具备指定调用范围
     */
    public boolean hasScope(String scope) {
        return scopes.contains(scope);
    }
}
