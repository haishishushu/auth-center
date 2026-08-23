package io.github.haishishushu.authcenter.business.rbac.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.github.haishishushu.authcenter.business.audit.service.AuditEventRecorder;
import io.github.haishishushu.authcenter.business.rbac.entity.SysApplication;
import io.github.haishishushu.authcenter.business.rbac.entity.SysRole;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysApplicationMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysPermissionMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRoleMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRolePermissionMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserRoleMapper;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;

/** 系统保留角色不可变约束测试。 */
@ExtendWith(MockitoExtension.class)
class RoleAdminServiceTest {

    @Mock private SysRoleMapper roleMapper;
    @Mock private SysApplicationMapper applicationMapper;
    @Mock private SysPermissionMapper permissionMapper;
    @Mock private SysRolePermissionMapper rolePermissionMapper;
    @Mock private SysUserRoleMapper userRoleMapper;
    @Mock private AuditEventRecorder auditRecorder;

    @InjectMocks
    private RoleAdminService roleAdminService;

    @Test
    void reservedRoleCannotBeUpdated() {
        when(roleMapper.selectById(11L)).thenReturn(reservedRole());

        assertThatThrownBy(() -> roleAdminService.update(9L, 11L, null, "新名称", null))
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(40901);
    }

    @Test
    void reservedRoleCannotBeDeleted() {
        when(roleMapper.selectById(11L)).thenReturn(reservedRole());

        assertThatThrownBy(() -> roleAdminService.delete(9L, 11L))
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(40901);
    }

    @Test
    void reservedRoleCodeCannotBeCreatedByManagementApi() {
        SysApplication application = new SysApplication();
        application.setId(9L);
        when(applicationMapper.selectById(9L)).thenReturn(application);

        assertThatThrownBy(() -> roleAdminService.create(9L,
                SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_CODE, "副本", null))
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(40901);
    }

    private SysRole reservedRole() {
        SysRole role = new SysRole();
        role.setId(11L);
        role.setAppId(9L);
        role.setRoleCode(SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_CODE);
        role.setRoleName(SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_NAME);
        return role;
    }
}
