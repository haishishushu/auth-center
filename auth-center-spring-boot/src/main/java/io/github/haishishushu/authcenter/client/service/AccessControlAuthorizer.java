package io.github.haishishushu.authcenter.client.service;

/** 供 MVC 拦截器调用的鉴权契约。 */
public interface AccessControlAuthorizer {

    /** 验证用户令牌是否有效且属于当前业务应用。 */
    AuthorizationOutcome authenticate(String accessToken);

    /** 验证用户是否拥有当前业务接口所需权限。 */
    AuthorizationOutcome checkPermission(String accessToken, String permission);
}
