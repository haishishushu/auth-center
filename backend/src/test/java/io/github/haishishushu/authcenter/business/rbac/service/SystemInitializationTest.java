package io.github.haishishushu.authcenter.business.rbac.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;

import io.github.haishishushu.authcenter.business.auth.service.PasswordHasher;
import io.github.haishishushu.authcenter.business.rbac.entity.SysApplication;
import io.github.haishishushu.authcenter.business.rbac.entity.SysSystemConfig;
import io.github.haishishushu.authcenter.business.rbac.entity.SysRole;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUser;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUserRole;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysApplicationMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRoleMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysSystemConfigMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserRoleMapper;
import io.github.haishishushu.authcenter.business.rbac.model.enums.ApplicationStatus;
import io.github.haishishushu.authcenter.business.rbac.model.enums.UserStatus;
import io.github.haishishushu.authcenter.business.support.testinfra.MySqlTestContainer;

/**
 * 系统初始化：启动 Runner 已在空库完成初始化，
 * 本测试验证初始化结果与重复初始化的幂等性。
 */
class SystemInitializationTest extends MySqlTestContainer {

    @Autowired
    private SystemInitializationService systemInitializationService;

    @Autowired
    private SysApplicationMapper applicationMapper;

    @Autowired
    private SysUserMapper userMapper;

    @Autowired
    private SysSystemConfigMapper systemConfigMapper;

    @Autowired
    private SysRoleMapper roleMapper;

    @Autowired
    private SysUserRoleMapper userRoleMapper;

    @Autowired
    private PasswordHasher passwordHasher;

    /** 启动后必须恰好存在一个保留管理应用、一个初始超级管理员和完成标记。 */
    @Test
    void initializationCreatedAdminAppUserAndFlag() {
        SysApplication adminApp = applicationMapper.selectOne(
                Wrappers.<SysApplication>lambdaQuery()
                        .eq(SysApplication::getAppCode, SystemInitializationService.ADMIN_APP_CODE));
        assertThat(adminApp).isNotNull();
        assertThat(adminApp.getStatus()).isEqualTo(ApplicationStatus.ACTIVE);
        assertThat(adminApp.getCreateBy()).isEqualTo(0L);

        SysUser admin = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getUsername, SystemInitializationService.INITIAL_ADMIN_USERNAME));
        assertThat(admin).isNotNull();
        assertThat(admin.getAppId()).isEqualTo(adminApp.getId());
        assertThat(admin.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(admin.getPasswordHash()).isNotBlank();
        assertThat(admin.getUsername()).isEqualTo("admin");
        assertThat(passwordHasher.matches("admin", admin.getPasswordHash())).isTrue();
        assertThat(admin.getCreateBy()).isEqualTo(0L);

        SysRole superAdminRole = roleMapper.selectOne(Wrappers.<SysRole>lambdaQuery()
                .eq(SysRole::getAppId, adminApp.getId())
                .eq(SysRole::getRoleCode, SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_CODE));
        assertThat(superAdminRole).isNotNull();
        assertThat(superAdminRole.getRoleName())
                .isEqualTo(SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_NAME);
        assertThat(userRoleMapper.selectCount(Wrappers.<SysUserRole>lambdaQuery()
                .eq(SysUserRole::getUserId, admin.getId())
                .eq(SysUserRole::getRoleId, superAdminRole.getId())))
                .isEqualTo(1L);

        SysSystemConfig flag = systemConfigMapper.selectOne(Wrappers.<SysSystemConfig>lambdaQuery()
                .eq(SysSystemConfig::getConfigKey, SystemInitializationService.INITIALIZED_CONFIG_KEY));
        assertThat(flag).isNotNull();
        assertThat(flag.getConfigValue()).isEqualTo("true");
    }

    /** 重复调用初始化不得重复创建任何记录。 */
    @Test
    void repeatedInitializationIsIdempotent() {
        systemInitializationService.initializeIfAbsent();

        assertThat(applicationMapper.selectCount(Wrappers.<SysApplication>lambdaQuery()
                .eq(SysApplication::getAppCode, SystemInitializationService.ADMIN_APP_CODE)))
                .isEqualTo(1L);
        assertThat(userMapper.selectCount(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getUsername, SystemInitializationService.INITIAL_ADMIN_USERNAME)))
                .isEqualTo(1L);
        assertThat(systemConfigMapper.selectCount(Wrappers.<SysSystemConfig>lambdaQuery()
                .eq(SysSystemConfig::getConfigKey, SystemInitializationService.INITIALIZED_CONFIG_KEY)))
                .isEqualTo(1L);
    }

    /** 已初始化数据库缺少保留角色或绑定时，启动校验必须幂等补齐。 */
    @Test
    void existingInstallationRepairsMissingSuperAdminRoleAndBinding() {
        SysApplication adminApp = applicationMapper.selectOne(Wrappers.<SysApplication>lambdaQuery()
                .eq(SysApplication::getAppCode, SystemInitializationService.ADMIN_APP_CODE));
        SysUser admin = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getAppId, adminApp.getId())
                .eq(SysUser::getUsername, SystemInitializationService.INITIAL_ADMIN_USERNAME));
        SysRole role = roleMapper.selectOne(Wrappers.<SysRole>lambdaQuery()
                .eq(SysRole::getAppId, adminApp.getId())
                .eq(SysRole::getRoleCode, SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_CODE));
        userRoleMapper.delete(Wrappers.<SysUserRole>lambdaQuery().eq(SysUserRole::getRoleId, role.getId()));
        roleMapper.deleteById(role.getId());

        systemInitializationService.initializeIfAbsent();

        SysRole repaired = roleMapper.selectOne(Wrappers.<SysRole>lambdaQuery()
                .eq(SysRole::getAppId, adminApp.getId())
                .eq(SysRole::getRoleCode, SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_CODE));
        assertThat(repaired).isNotNull();
        assertThat(repaired.getRoleName())
                .isEqualTo(SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_NAME);
        assertThat(userRoleMapper.selectCount(Wrappers.<SysUserRole>lambdaQuery()
                .eq(SysUserRole::getUserId, admin.getId())
                .eq(SysUserRole::getRoleId, repaired.getId())))
                .isEqualTo(1L);
    }

    /** 旧版默认账号在存量数据库中应一次性迁移为新的默认账号和密码。 */
    @Test
    void existingInstallationMigratesLegacyAdminCredentials() {
        SysApplication adminApp = applicationMapper.selectOne(Wrappers.<SysApplication>lambdaQuery()
                .eq(SysApplication::getAppCode, SystemInitializationService.ADMIN_APP_CODE));
        SysUser admin = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getAppId, adminApp.getId())
                .eq(SysUser::getUsername, SystemInitializationService.INITIAL_ADMIN_USERNAME));
        admin.setUsername("admin@auth_center");
        admin.setPasswordHash(passwordHasher.hash("legacy-password"));
        userMapper.updateById(admin);

        systemInitializationService.initializeIfAbsent();

        SysUser migrated = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getAppId, adminApp.getId())
                .eq(SysUser::getUsername, "admin"));
        assertThat(migrated).isNotNull();
        assertThat(passwordHasher.matches("admin", migrated.getPasswordHash())).isTrue();
    }

    /** 已使用旧拼写密码的默认管理员应升级为 admin，且后续不覆盖用户自定义密码。 */
    @Test
    void existingInstallationMigratesTypoPasswordOnlyOnce() {
        SysApplication adminApp = applicationMapper.selectOne(Wrappers.<SysApplication>lambdaQuery()
                .eq(SysApplication::getAppCode, SystemInitializationService.ADMIN_APP_CODE));
        SysUser admin = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getAppId, adminApp.getId())
                .eq(SysUser::getUsername, SystemInitializationService.INITIAL_ADMIN_USERNAME));
        systemConfigMapper.delete(Wrappers.<SysSystemConfig>lambdaQuery()
                .eq(SysSystemConfig::getConfigKey,
                        SystemInitializationService.INITIAL_ADMIN_PASSWORD_MIGRATION_CONFIG_KEY));
        admin.setPasswordHash(passwordHasher.hash("amdin"));
        userMapper.updateById(admin);

        systemInitializationService.initializeIfAbsent();

        SysUser migrated = userMapper.selectById(admin.getId());
        assertThat(passwordHasher.matches("admin", migrated.getPasswordHash())).isTrue();
        assertThat(passwordHasher.matches("amdin", migrated.getPasswordHash())).isFalse();

        migrated.setPasswordHash(passwordHasher.hash("user-changed-password"));
        userMapper.updateById(migrated);
        systemInitializationService.initializeIfAbsent();

        SysUser restarted = userMapper.selectById(admin.getId());
        assertThat(passwordHasher.matches("user-changed-password", restarted.getPasswordHash())).isTrue();

        restarted.setPasswordHash(passwordHasher.hash(SystemInitializationService.INITIAL_ADMIN_PASSWORD));
        userMapper.updateById(restarted);
    }
}
