package io.github.haishishushu.authcenter.api.admin.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 创建用户请求：所属应用由接口路径确定，避免请求体伪造应用归属；
 * 密码只用于生成 BCrypt 哈希，不进入日志与审计。
 *
 * @param username    登录名（应用内唯一，服务端统一规范化）
 * @param password    初始密码明文
 * @param displayName 显示名称
 * @param avatarBase64 头像 Data URL Base64（仅 JPG/JPEG、PNG、WebP，原图不超过 10 MB）
 * @param email       邮箱（可空）
 * @param gender      性别：0-未知，1-男，2-女（可空，默认未知）
 * @param status      初始状态：1-启用，2-禁用
 */
public record CreateUserRequest(
        @NotBlank(message = "用户名不能为空")
        @Size(max = 50, message = "用户名长度不能超过 50")
        String username,

        @NotBlank(message = "密码不能为空")
        @Size(max = 64, message = "密码长度不能超过 64")
        String password,

        @Size(max = 100, message = "显示名称长度不能超过 100")
        String displayName,

        @Size(max = 14000000, message = "头像图片不能超过 10 MB")
        String avatarBase64,

        @Email(message = "邮箱格式不正确")
        @Size(max = 255, message = "邮箱长度不能超过 255")
        String email,

        Integer gender,

        @NotNull(message = "状态不能为空")
        Integer status
) {
}
