package io.github.haishishushu.authcenter.business.rbac.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.github.haishishushu.authcenter.business.auth.model.ApiKeyAdmission;
import io.github.haishishushu.authcenter.business.auth.model.ApiKeyScopes;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.security.RequestAuthContext;
import io.github.haishishushu.authcenter.business.support.security.RequestAuthContext.AuthenticatedPrincipal;

/** 管理接口 API Key 与真实用户角色双重授权测试。 */
@ExtendWith(MockitoExtension.class)
class AdminAccessGuardTest {

    @Mock
    private PermissionDecisionService permissionDecisionService;

    @AfterEach
    void clearRequestContext() {
        RequestAuthContext.clear();
    }

    @Test
    void acceptsAdminScopeAndSystemSuperAdminRole() {
        AuthenticatedPrincipal principal = principal();
        RequestAuthContext.setApiKey(adminAdmission());
        RequestAuthContext.setPrincipal(principal);
        when(permissionDecisionService.checkRole(principal,
                SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_CODE)).thenReturn(true);

        assertThat(new AdminAccessGuard(permissionDecisionService).requireAdmin()).isEqualTo(principal);
    }

    @Test
    void rejectsAdminScopeWhenUserRoleWasRevoked() {
        AuthenticatedPrincipal principal = principal();
        RequestAuthContext.setApiKey(adminAdmission());
        RequestAuthContext.setPrincipal(principal);
        when(permissionDecisionService.checkRole(principal,
                SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_CODE)).thenReturn(false);

        assertThatThrownBy(() -> new AdminAccessGuard(permissionDecisionService).requireAdmin())
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(40301);
    }

    @Test
    void rejectsUserRoleWhenApiKeyLacksAdminScope() {
        RequestAuthContext.setApiKey(new ApiKeyAdmission(
                "key", 1L, SystemInitializationService.ADMIN_APP_CODE, 1, Set.of(ApiKeyScopes.AUTH)));
        RequestAuthContext.setPrincipal(principal());

        assertThatThrownBy(() -> new AdminAccessGuard(permissionDecisionService).requireAdmin())
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(40301);
    }

    private ApiKeyAdmission adminAdmission() {
        return new ApiKeyAdmission("key", 1L, SystemInitializationService.ADMIN_APP_CODE,
                1, Set.of(ApiKeyScopes.ADMIN_API));
    }

    private AuthenticatedPrincipal principal() {
        return new AuthenticatedPrincipal(2L, 1L, SystemInitializationService.ADMIN_APP_CODE, "sid");
    }
}
