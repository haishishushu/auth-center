package io.github.haishishushu.authcenter.business.support.security;

import io.github.haishishushu.authcenter.business.auth.model.ApiKeyAdmission;

/**
 * 当前请求的可信身份上下文：由安全过滤器在完成准入与三层验证后写入，
 * 业务代码只读；过滤器负责在请求结束时清理，防止线程复用串号。
 */
public final class RequestAuthContext {

    /** API Key 准入结果（调用应用身份）。 */
    private static final ThreadLocal<ApiKeyAdmission> API_KEY = new ThreadLocal<>();

    /** 已通过三层验证的用户主体。 */
    private static final ThreadLocal<AuthenticatedPrincipal> PRINCIPAL = new ThreadLocal<>();

    private RequestAuthContext() {
    }

    /**
     * @return 当前请求的 API Key 准入结果；未设置返回 null
     */
    public static ApiKeyAdmission apiKey() {
        return API_KEY.get();
    }

    /**
     * @return 当前请求的已验证用户主体；未设置返回 null
     */
    public static AuthenticatedPrincipal principal() {
        return PRINCIPAL.get();
    }

    /**
     * 记录 API Key 准入结果。
     *
     * @param admission 准入结果
     */
    public static void setApiKey(ApiKeyAdmission admission) {
        API_KEY.set(admission);
    }

    /**
     * 记录已验证用户主体。
     *
     * @param principal 主体
     */
    public static void setPrincipal(AuthenticatedPrincipal principal) {
        PRINCIPAL.set(principal);
    }

    /**
     * 请求结束时清理全部上下文。
     */
    public static void clear() {
        API_KEY.remove();
        PRINCIPAL.remove();
    }

    /**
     * 通过三层验证的用户主体：userId 只来自已验签 JWT 的 sub。
     *
     * @param userId             用户 ID
     * @param appId              用户所属应用 ID
     * @param appCode            应用编码
     * @param sidHex             会话 ID 十六进制
     */
    public record AuthenticatedPrincipal(
            long userId,
            long appId,
            String appCode,
            String sidHex
    ) {
    }
}
