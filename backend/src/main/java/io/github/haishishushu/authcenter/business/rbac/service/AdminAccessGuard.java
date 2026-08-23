package io.github.haishishushu.authcenter.business.rbac.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import io.github.haishishushu.authcenter.business.auth.model.ApiKeyAdmission;
import io.github.haishishushu.authcenter.business.auth.model.ApiKeyScopes;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.security.RequestAuthContext;
import io.github.haishishushu.authcenter.business.support.security.RequestAuthContext.AuthenticatedPrincipal;
import lombok.RequiredArgsConstructor;

/**
 * 管理接口访问守卫：必须同时满足“保留管理应用 API Key（ADMIN_API scope）
 * + 归属保留管理应用的超级管理员访问令牌”，二者缺一不可跨应用执行管理操作。
 * 三层验证已由过滤器完成，这里只做管理身份的组合校验。
 */
@Service
@RequiredArgsConstructor
public class AdminAccessGuard {

    private final PermissionDecisionService permissionDecisionService;

    /**
     * 校验当前请求具备完整管理身份。
     *
     * @return 已通过三层验证且归属保留管理应用的超级管理员主体
     */
    public AuthenticatedPrincipal requireAdmin() {
        ApiKeyAdmission admission = RequestAuthContext.apiKey();
        AuthenticatedPrincipal principal = RequestAuthContext.principal();
        if (admission == null || principal == null) {
            throw new BusinessException(40101, "登录状态已失效，请重新登录", HttpStatus.UNAUTHORIZED);
        }
        if (!admission.hasScope(ApiKeyScopes.ADMIN_API)
                || !SystemInitializationService.ADMIN_APP_CODE.equals(admission.appCode())
                || !SystemInitializationService.ADMIN_APP_CODE.equals(principal.appCode())
                || !permissionDecisionService.checkRole(principal,
                        SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_CODE)) {
            throw new BusinessException(40301, "访问被拒绝", HttpStatus.FORBIDDEN);
        }
        return principal;
    }
}
