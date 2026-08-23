package io.github.haishishushu.authcenter.business.auth.model;

/**
 * 通过第一层密码学与类型验证的访问令牌声明。
 * 只有完成验签后这些字段才可被信任。
 *
 * @param sub           用户主键 ID 字符串
 * @param aud           目标应用 appCode
 * @param sid           会话 ID 十六进制
 */
public record VerifiedAccessToken(
        String sub,
        String aud,
        String sid
) {
}
