package io.github.haishishushu.authcenter.business.rbac.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.github.haishishushu.authcenter.business.audit.model.enums.AuditEventType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditTargetType;
import io.github.haishishushu.authcenter.business.audit.service.AuditEventRecorder;
import io.github.haishishushu.authcenter.business.auth.service.PasswordHasher;
import io.github.haishishushu.authcenter.business.auth.service.SessionService;
import io.github.haishishushu.authcenter.business.rbac.entity.SysApplication;
import io.github.haishishushu.authcenter.business.rbac.entity.SysRole;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUser;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysApplicationMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysPermissionMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRoleMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRolePermissionMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserRoleMapper;
import io.github.haishishushu.authcenter.business.rbac.model.enums.UserStatus;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.secret.PiiCipher;

/** 用户管理审计快照测试。 */
@ExtendWith(MockitoExtension.class)
class UserAdminServiceTest {

    @Mock private SysUserMapper userMapper;
    @Mock private SysApplicationMapper applicationMapper;
    @Mock private SysRoleMapper roleMapper;
    @Mock private SysUserRoleMapper userRoleMapper;
    @Mock private SysRolePermissionMapper rolePermissionMapper;
    @Mock private SysPermissionMapper permissionMapper;
    @Mock private PasswordHasher passwordHasher;
    @Mock private PiiCipher piiCipher;
    @Mock private SessionService sessionService;
    @Mock private AuditEventRecorder auditRecorder;

    @InjectMocks
    private UserAdminService userAdminService;

    @Test
    void statusAuditKeepsOriginalStatusInBeforeSnapshot() {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setAppId(9L);
        user.setStatus(UserStatus.ACTIVE);
        SysApplication application = new SysApplication();
        application.setAppCode("ORDER_SERVICE");
        when(userMapper.selectById(7L)).thenReturn(user);
        when(applicationMapper.selectById(9L)).thenReturn(application);

        userAdminService.updateStatus(9L, 7L, UserStatus.DISABLED);

        verify(auditRecorder).recordSuccess(
                eq(AuditEventType.STATUS_CHANGED), eq(9L), eq(AuditTargetType.USER), eq("7"),
                eq(Map.of("status", UserStatus.ACTIVE.code())),
                eq(Map.of("status", UserStatus.DISABLED.code())));
        verify(userMapper).updateById(any(SysUser.class));
    }

    @Test
    void initialAdminCannotLoseSystemSuperAdminRoleThroughFullReplacement() {
        SysUser admin = initialAdmin();
        SysApplication application = adminApplication();
        when(userMapper.selectById(7L)).thenReturn(admin);
        when(applicationMapper.selectById(9L)).thenReturn(application);

        assertThatThrownBy(() -> userAdminService.setRoles(9L, 7L, List.of()))
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(40901);
    }

    @Test
    void initialAdminCannotRemoveSystemSuperAdminRole() {
        SysUser admin = initialAdmin();
        SysApplication application = adminApplication();
        SysRole role = new SysRole();
        role.setId(11L);
        role.setAppId(9L);
        role.setRoleCode(SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_CODE);
        when(userMapper.selectById(7L)).thenReturn(admin);
        when(applicationMapper.selectById(9L)).thenReturn(application);
        when(roleMapper.selectById(11L)).thenReturn(role);

        assertThatThrownBy(() -> userAdminService.removeRole(9L, 7L, 11L))
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(40901);
    }

    private SysUser initialAdmin() {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setAppId(9L);
        user.setUsername(SystemInitializationService.INITIAL_ADMIN_USERNAME);
        return user;
    }

    private SysApplication adminApplication() {
        SysApplication application = new SysApplication();
        application.setId(9L);
        application.setAppCode(SystemInitializationService.ADMIN_APP_CODE);
        return application;
    }
}
