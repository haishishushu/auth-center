package io.github.haishishushu.authcenter.api.auth.response;

import java.util.List;

/**
 * 令牌内省响应：active=false 时不携带任何主体字段。
 *
 * @param active      令牌是否有效
 * @param userId      用户 ID（active 时返回）
 * @param username    登录名（active 时返回）
 * @param aud         目标应用编码（active 时返回）
 * @param roles       角色编码（active 时返回）
 */
public record IntrospectResponse(
        boolean active,
        Long userId,
        String username,
        String aud,
        List<String> roles
) {
}
