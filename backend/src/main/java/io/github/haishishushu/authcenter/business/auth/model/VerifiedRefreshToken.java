package io.github.haishishushu.authcenter.business.auth.model;

import java.time.Instant;

/**
 * 通过第一层密码学与类型验证的刷新令牌声明。
 *
 * @param sub      用户主键 ID 字符串
 * @param aud      目标应用 appCode
 * @param sid      会话 ID 十六进制
 * @param jti      刷新令牌唯一 ID 十六进制
 * @param expiresAt 过期时间
 */
public record VerifiedRefreshToken(
        String sub,
        String aud,
        String sid,
        String jti,
        Instant expiresAt
) {
}
