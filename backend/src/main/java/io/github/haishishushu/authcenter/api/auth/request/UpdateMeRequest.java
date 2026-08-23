package io.github.haishishushu.authcenter.api.auth.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * 修改本人基本信息请求：只允许改显示名称、头像、邮箱和性别；
 * 不接收 userId、username、appId、状态、角色或权限等字段。
 *
 * @param displayName 显示名称
 * @param avatarBase64 头像 Data URL（仅 JPG/JPEG、PNG、WebP，原图不超过 10 MB）
 * @param email       邮箱
 * @param gender      性别：0-未知，1-男，2-女
 */
public record UpdateMeRequest(
        @Size(max = 100, message = "显示名称长度不能超过 100")
        String displayName,

        @Size(max = 14_000_000, message = "头像数据不能超过 1400 万字符")
        String avatarBase64,

        @Email(message = "邮箱格式不正确")
        @Size(max = 255, message = "邮箱长度不能超过 255")
        String email,

        Integer gender
) {
}
