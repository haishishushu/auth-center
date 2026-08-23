package io.github.haishishushu.authcenter.business.auth.model;

import java.time.Instant;

/**
 * 登录或刷新成功后签发的双 Token 结果：访问令牌短期有效，
 * 刷新令牌只能用于轮换，二者通过 token_use 严格区分。
 *
 * @param sid              会话 ID 十六进制
 * @param accessToken      访问令牌 JWT
 * @param refreshToken     刷新令牌 JWT
 * @param accessExpiresAt  访问令牌过期时间
 * @param refreshExpiresAt 刷新令牌过期时间
 */
public record IssuedTokens(
        String sid,
        String accessToken,
        String refreshToken,
        Instant accessExpiresAt,
        Instant refreshExpiresAt
) {
}
