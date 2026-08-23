package io.github.haishishushu.authcenter.api.bff.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * 管理端修改本人基本资料请求。
 *
 * @param displayName  显示名称（null 不变）
 * @param avatarBase64 头像 Data URL（仅 JPG/JPEG、PNG、WebP；null 不变，空串清空）
 * @param email        邮箱（null 不变，空串清空）
 * @param gender       性别：0-未知，1-男，2-女（null 不变）
 */
public record BffUpdateMeRequest(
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
