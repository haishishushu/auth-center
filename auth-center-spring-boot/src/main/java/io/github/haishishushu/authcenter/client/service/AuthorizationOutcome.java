package io.github.haishishushu.authcenter.client.service;

/** 认证中心返回结果在 Starter 内部的归一化表示。 */
public enum AuthorizationOutcome {
    ALLOWED,
    UNAUTHENTICATED,
    FORBIDDEN,
    UNAVAILABLE
}
