package io.github.haishishushu.authcenter.business.auth.model;

/**
 * 登录成功结果：双 Token 与登录响应所需元数据。
 *
 * @param tokens 已签发的双 Token
 */
public record LoginResult(IssuedTokens tokens) {
}
