package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * 更新用户基本信息请求：只允许显示名称、头像、邮箱、性别；
 * 用户名、所属应用、状态、角色与权限不得通过本接口修改。
 *
 * @param displayName 显示名称（null 不变）
 * @param avatarBase64 头像 Data URL Base64（仅 JPG/JPEG、PNG、WebP；null 不变，空串清空）
 * @param email       邮箱（null 不变，空串清空）
 * @param gender      性别：0-未知，1-男，2-女（null 不变）
 */
public record UpdateUserRequest(
        @Size(max = 100, message = "显示名称长度不能超过 100")
        String displayName,

        @Size(max = 14000000, message = "头像图片不能超过 10 MB")
        String avatarBase64,

        @Email(message = "邮箱格式不正确")
        @Size(max = 255, message = "邮箱长度不能超过 255")
        String email,

        Integer gender
) {
}
