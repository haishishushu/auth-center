package io.github.haishishushu.authcenter.api.auth.response;

import java.util.List;
import java.time.LocalDateTime;

/**
 * 个人信息响应：只返回 JWT sub 对应的本人信息，不包含密码哈希、
 * 完整 Token、API Key 或内部加密字段。
 *
 * @param id                 用户 ID
 * @param username           登录名
 * @param displayName        显示名称
 * @param avatarBase64       头像 Data URL
 * @param appId              所属应用 ID
 * @param appName            所属应用名称
 * @param email              邮箱（本人视角解密返回）
 * @param gender             性别：0-未知，1-男，2-女
 * @param lastLoginAt        最近一次成功登录时间（UTC）
 * @param roles              角色编码
 */
public record MeResponse(
        Long id,
        String username,
        String displayName,
        String avatarBase64,
        Long appId,
        String appName,
        String email,
        int gender,
        LocalDateTime lastLoginAt,
        List<String> roles
) {
}
