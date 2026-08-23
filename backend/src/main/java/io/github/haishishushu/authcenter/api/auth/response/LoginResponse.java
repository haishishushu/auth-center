package io.github.haishishushu.authcenter.api.auth.response;

import java.time.Instant;

/**
 * 标准登录/刷新响应：双 Token 只在响应体返回一次，管理前端场景由 BFF
 * 转写为 HttpOnly Cookie。
 *
 * @param accessToken      访问令牌 JWT
 * @param refreshToken     刷新令牌 JWT
 * @param tokenType        固定 Bearer
 * @param expiresIn        访问令牌有效期（秒）
 */
public record LoginResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn
) {

    /**
     * 由签发结果组装响应。
     *
     * @param accessToken      访问令牌
     * @param refreshToken     刷新令牌
     * @param accessExpiresAt  访问令牌过期时间
     * @return 响应对象
     */
    public static LoginResponse of(String accessToken, String refreshToken, Instant accessExpiresAt) {
        return new LoginResponse(accessToken, refreshToken, "Bearer",
                accessExpiresAt.getEpochSecond() - Instant.now().getEpochSecond());
    }
}
