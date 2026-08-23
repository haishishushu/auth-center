package io.github.haishishushu.authcenter.client.annotation;

/** 接口访问模式。 */
public enum AccessMode {

    /** 必须登录；如指定 permission，则还必须具备该权限。 */
    AUTHENTICATED,

    /** 完全公开，不校验用户令牌。 */
    PUBLIC
}
