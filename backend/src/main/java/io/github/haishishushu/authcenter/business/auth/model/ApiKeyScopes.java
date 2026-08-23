package io.github.haishishushu.authcenter.business.auth.model;

import java.util.Set;

/**
 * API Key 授权范围常量：普通业务应用只能持有 AUTH、INTROSPECT、
 * PERMISSION_CHECK、PERMISSION_SYNC；ADMIN_API 仅保留管理应用 Key 可用。
 */
public final class ApiKeyScopes {

    /** 登录与令牌能力。 */
    public static final String AUTH = "AUTH";

    /** 令牌内省能力。 */
    public static final String INTROSPECT = "INTROSPECT";

    /** 权限校验能力。 */
    public static final String PERMISSION_CHECK = "PERMISSION_CHECK";

    /** 将应用自身定义的权限目录同步到鉴权中台。 */
    public static final String PERMISSION_SYNC = "PERMISSION_SYNC";

    /** 保留管理 API 能力，仅保留管理应用 Key 可持有。 */
    public static final String ADMIN_API = "ADMIN_API";

    /** 全部合法取值。 */
    public static final Set<String> ALL = Set.of(
            AUTH, INTROSPECT, PERMISSION_CHECK, PERMISSION_SYNC, ADMIN_API);

    private ApiKeyScopes() {
    }
}
