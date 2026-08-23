package io.github.haishishushu.authcenter.business.rbac.service;

import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.toolkit.Db;

import io.github.haishishushu.authcenter.business.audit.service.AuditEventRecorder;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditEventType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditTargetType;
import io.github.haishishushu.authcenter.business.auth.service.PasswordHasher;
import io.github.haishishushu.authcenter.business.auth.service.SessionService;
import io.github.haishishushu.authcenter.business.rbac.entity.SysApplication;
import io.github.haishishushu.authcenter.business.rbac.entity.SysPermission;
import io.github.haishishushu.authcenter.business.rbac.entity.SysRole;
import io.github.haishishushu.authcenter.business.rbac.entity.SysRolePermission;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUser;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUserRole;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysApplicationMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysPermissionMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRoleMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRolePermissionMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserRoleMapper;
import io.github.haishishushu.authcenter.business.rbac.model.enums.ApplicationStatus;
import io.github.haishishushu.authcenter.business.rbac.model.enums.UserGender;
import io.github.haishishushu.authcenter.business.rbac.model.enums.UserStatus;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.secret.PiiCipher;
import io.github.haishishushu.authcenter.business.support.util.AvatarDataUrlValidator;
import io.github.haishishushu.authcenter.business.support.util.InputNormalizer;
import io.github.haishishushu.authcenter.business.support.web.PageView;
import lombok.RequiredArgsConstructor;

/**
 * 用户管理服务：创建、修改、启停、物理删除、重置密码与用户角色授权。
 * 用户唯一归属一个应用（appId 创建后不可修改）；禁用、删除或重置密码
 * 必须在同一操作中撤销该用户全部会话。
 * 保留管理应用下的账号禁止禁用与删除，防止管理入口被锁死。
 */
@Service
@RequiredArgsConstructor
public class UserAdminService {

    /** 单用户角色数量上限。 */
    public static final int MAX_ROLES_PER_USER = 100;

    /** 单用户最终去重权限数量上限。 */
    public static final int MAX_PERMISSIONS_PER_USER = 5000;

    /** 分页列表裁剪掉的数据库列：头像最大 14M 字符，列表视图不返回。 */
    private static final String COLUMN_AVATAR_BASE64 = "avatar_base64";

    private final SysUserMapper userMapper;
    private final SysApplicationMapper applicationMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysPermissionMapper permissionMapper;
    private final PasswordHasher passwordHasher;
    private final PiiCipher piiCipher;
    private final SessionService sessionService;
    private final AuditEventRecorder auditRecorder;

    /**
     * 分页查询用户；邮箱只返回脱敏值。
     * 头像 Base64 单条可达 14M 字符，列表查询按列裁剪排除 avatar_base64，
     * 列表视图 avatar 返回 null；需要头像时走 {@link #detail} 单条全量查询。
     *
     * @param appId     当前应用 ID
     * @param username    账号模糊筛选（可空）
     * @param displayName 名称模糊筛选（可空）
     * @param status      状态筛选（可空）
     * @param page        页码
     * @param pageSize    每页条数
     * @return 分页用户视图
     */
    public PageView<UserView> page(long appId, String username, String displayName,
                                   UserStatus status, long page, long pageSize) {
        SysApplication app = requireApp(appId);
        return PageView.of(userMapper.selectPage(new Page<>(page, pageSize),
                Wrappers.<SysUser>lambdaQuery()
                        .select(SysUser.class, field -> !COLUMN_AVATAR_BASE64.equals(field.getColumn()))
                        .eq(SysUser::getAppId, appId)
                        .like(username != null && !username.isBlank(), SysUser::getUsername, username)
                        .like(displayName != null && !displayName.isBlank(), SysUser::getDisplayName, displayName)
                        .eq(status != null, SysUser::getStatus, status)
                        .orderByDesc(SysUser::getId)),
                user -> toView(user, app.getAppName()));
    }

    /**
     * 查询单个用户详情：返回包含头像在内的全量字段，供详情弹窗等
     * 需要头像的场景单独取用。
     *
     * @param appId  路径应用 ID
     * @param userId 用户 ID
     * @return 用户视图（含头像）
     */
    public UserView detail(long appId, long userId) {
        return toView(requireUserInApp(appId, userId));
    }

    /**
     * 实体转对外视图：PII 字段脱敏，时间转 Instant（ISO 8601 UTC）。
     *
     * @param user 用户实体
     * @return 用户视图
     */
    public UserView toView(SysUser user) {
        return toView(user, requireApp(user.getAppId()).getAppName());
    }

    /**
     * 实体转用户视图；分页场景复用已查询的应用名称，避免逐行查询应用表。
     */
    private UserView toView(SysUser user, String appName) {
        return new UserView(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getAppId(),
                appName,
                user.getAvatarBase64(),
                maskedEmail(user),
                user.getGender().code(),
                user.getStatus().code(),
                user.getCreateTime() == null ? null : user.getCreateTime().toInstant(ZoneOffset.UTC),
                user.getUpdateTime() == null ? null : user.getUpdateTime().toInstant(ZoneOffset.UTC));
    }

    /**
     * 创建用户：目标应用必须存在且启用；密码只保存 BCrypt 哈希；
     * 邮箱独立 nonce 加密；用户名在应用内唯一。
     *
     * @param appId       归属应用
     * @param usernameRaw 登录名（将按统一规则规范化）
     * @param password    初始密码明文（只用于生成哈希，不落审计）
     * @param displayName 显示名称（可空）
     * @param avatarBase64 头像 Data URL Base64（可空）
     * @param email       邮箱（可空）
     * @param gender      性别（可空，默认未知）
     * @param status      初始状态（启用或禁用）
     * @return 已创建用户
     */
    @Transactional
    public SysUser create(long appId, String usernameRaw, String password, String displayName,
                          String avatarBase64, String email, UserGender gender, UserStatus status) {
        String username = InputNormalizer.normalizeUsername(usernameRaw);
        InputNormalizer.validatePassword(password);
        if (status != UserStatus.ACTIVE && status != UserStatus.DISABLED) {
            throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
        }
        SysApplication app = requireApp(appId);
        if (app.getStatus() != ApplicationStatus.ACTIVE) {
            throw new BusinessException(40302, "业务应用已禁用", HttpStatus.FORBIDDEN);
        }

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setDisplayName(InputNormalizer.cleanText(displayName, 100));
        user.setPasswordHash(passwordHasher.hash(password));
        user.setAppId(appId);
        user.setAvatarBase64(AvatarDataUrlValidator.normalize(avatarBase64));
        user.setGender(gender == null ? UserGender.UNKNOWN : gender);
        user.setStatus(status);
        applyPii(user, email);
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        auditRecorder.recordSuccess(AuditEventType.CREATE, appId, AuditTargetType.USER, String.valueOf(user.getId()),
                null, Map.of("username", username, "status", status.code()));
        return user;
    }

    /**
     * 更新用户基本信息：只允许显示名称、头像、邮箱、性别；
     * 不接受用户名、所属应用、状态、角色与权限。
     *
     * @param appId       路径应用 ID
     * @param userId      用户 ID
     * @param displayName 显示名称（null 表示不变）
     * @param avatarBase64 头像 Data URL Base64（null 不变，空串清空）
     * @param email       邮箱（null 不变，空串清空）
     * @param gender      性别（null 表示不变）
     * @return 更新后用户
     */
    @Transactional
    public SysUser update(long appId, long userId, String displayName, String avatarBase64, String email,
                          UserGender gender) {
        SysUser user = requireUserInApp(appId, userId);
        if (displayName != null) {
            user.setDisplayName(InputNormalizer.cleanText(displayName, 100));
        }
        if (avatarBase64 != null) {
            user.setAvatarBase64(AvatarDataUrlValidator.normalize(avatarBase64));
        }
        if (email != null) {
            setEmail(user, email);
        }
        if (gender != null) {
            user.setGender(gender);
        }
        userMapper.updateById(user);
        auditRecorder.recordSuccess(AuditEventType.UPDATE, user.getAppId(), AuditTargetType.USER, String.valueOf(userId), null,
                Map.of("displayName", user.getDisplayName() == null ? "" : user.getDisplayName()));
        return user;
    }

    /**
     * 删除用户并撤销全部会话。
     *
     * @param appId  路径应用 ID
     * @param userId 用户 ID
     */
    @Transactional
    public void delete(long appId, long userId) {
        SysUser user = requireUserInApp(appId, userId);
        protectAdminAppUser(user, "删除");
        userMapper.deleteById(userId);
        userRoleMapper.delete(Wrappers.<SysUserRole>lambdaQuery().eq(SysUserRole::getUserId, userId));
        sessionService.revokeAllForUser(userId);
        auditRecorder.recordSuccess(AuditEventType.DELETE, user.getAppId(), AuditTargetType.USER, String.valueOf(userId), null,
                Map.of("username", user.getUsername()));
    }

    /**
     * 重置密码并撤销全部现有会话。
     *
     * @param appId       路径应用 ID
     * @param userId      用户 ID
     * @param newPassword 新密码明文
     */
    @Transactional
    public void resetPassword(long appId, long userId, String newPassword) {
        InputNormalizer.validatePassword(newPassword);
        SysUser user = requireUserInApp(appId, userId);
        user.setPasswordHash(passwordHasher.hash(newPassword));
        userMapper.updateById(user);
        sessionService.revokeAllForUser(userId);
        auditRecorder.recordSuccess(AuditEventType.CREDENTIAL_RESET, user.getAppId(), AuditTargetType.USER, String.valueOf(userId),
                null, null);
    }

    /**
     * 启用/禁用用户：禁用撤销全部会话。
     *
     * @param appId  路径应用 ID
     * @param userId 用户 ID
     * @param status 目标状态（仅启用/禁用）
     */
    @Transactional
    public void updateStatus(long appId, long userId, UserStatus status) {
        if (status != UserStatus.ACTIVE && status != UserStatus.DISABLED) {
            throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
        }
        SysUser user = requireUserInApp(appId, userId);
        if (status == UserStatus.DISABLED) {
            protectAdminAppUser(user, "禁用");
        }
        if (user.getStatus() == status) {
            return;
        }
        UserStatus before = user.getStatus();
        user.setStatus(status);
        userMapper.updateById(user);
        if (status == UserStatus.DISABLED) {
            sessionService.revokeAllForUser(userId);
        }
        auditRecorder.recordSuccess(AuditEventType.STATUS_CHANGED, user.getAppId(), AuditTargetType.USER, String.valueOf(userId),
                Map.of("status", before.code()), Map.of("status", status.code()));
    }

    /**
     * 查询用户在所属应用中的全部角色。
     *
     * @param appId  路径应用 ID
     * @param userId 用户 ID
     * @return 角色列表
     */
    public UserRolesView rolesOf(long appId, long userId) {
        UserRolesSnapshot snapshot = loadUserRoles(appId, userId);
        return new UserRolesView(snapshot.roles().stream().map(this::toRoleRef).toList());
    }

    /**
     * 加载用户角色快照（实体形式，供内部使用）。
     */
    private UserRolesSnapshot loadUserRoles(long appId, long userId) {
        requireUserInApp(appId, userId);
        List<Long> roleIds = userRoleMapper.selectList(Wrappers.<SysUserRole>lambdaQuery()
                        .eq(SysUserRole::getUserId, userId)).stream()
                .map(SysUserRole::getRoleId)
                .toList();
        List<SysRole> roles = roleIds.isEmpty() ? List.of()
                : roleMapper.selectBatchIds(roleIds).stream()
                        .filter(role -> Long.valueOf(appId).equals(role.getAppId()))
                        .toList();
        return new UserRolesSnapshot(roles);
    }

    /**
     * 角色实体转简要视图。
     */
    private RoleRef toRoleRef(SysRole role) {
        return new RoleRef(role.getId(), role.getRoleCode(), role.getRoleName());
    }

    /**
     * 全量设置用户角色：跨应用角色拒绝；
     * 单用户最多 100 个角色、最终去重权限最多 5000 个。
     *
     * @param appId          路径应用 ID
     * @param userId         用户 ID
     * @param roleIds 目标角色 ID 全集
     */
    @Transactional
    public void setRoles(long appId, long userId, List<Long> roleIds) {
        SysUser user = requireUserInApp(appId, userId);
        List<Long> distinctIds = roleIds == null ? List.of() : roleIds.stream().distinct().toList();
        if (distinctIds.size() > MAX_ROLES_PER_USER) {
            throw new BusinessException(40004, "授权数量超过上限", HttpStatus.BAD_REQUEST);
        }
        List<SysRole> roles = distinctIds.isEmpty() ? List.of()
                : roleMapper.selectBatchIds(distinctIds);
        if (roles.size() != distinctIds.size() || roles.stream()
                .anyMatch(role -> !Long.valueOf(appId).equals(role.getAppId()))) {
            throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
        }
        if (isInitialAdmin(user) && roles.stream().noneMatch(role ->
                SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_CODE.equals(role.getRoleCode()))) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        if (!distinctIds.isEmpty() && countDistinctPermissions(distinctIds) > MAX_PERMISSIONS_PER_USER) {
            throw new BusinessException(40004, "授权数量超过上限", HttpStatus.BAD_REQUEST);
        }
        userRoleMapper.delete(Wrappers.<SysUserRole>lambdaQuery().eq(SysUserRole::getUserId, userId));
        if (!distinctIds.isEmpty()) {
            List<SysUserRole> userRoles = distinctIds.stream().map(roleId -> {
                SysUserRole userRole = new SysUserRole();
                userRole.setUserId(userId);
                userRole.setRoleId(roleId);
                return userRole;
            }).toList();
            Db.saveBatch(userRoles);
        }
        auditRecorder.recordSuccess(AuditEventType.UPDATE, appId, AuditTargetType.USER, String.valueOf(userId),
                null, Map.of("roleIds", distinctIds));
    }

    /**
     * 移除用户单个角色。
     *
     * @param appId  路径应用 ID
     * @param userId 用户 ID
     * @param roleId 角色 ID
     */
    @Transactional
    public void removeRole(long appId, long userId, long roleId) {
        SysUser user = requireUserInApp(appId, userId);
        SysRole role = roleMapper.selectById(roleId);
        if (role == null || !Long.valueOf(appId).equals(role.getAppId())) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
        if (isInitialAdmin(user)
                && SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_CODE.equals(role.getRoleCode())) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        int removed = userRoleMapper.delete(Wrappers.<SysUserRole>lambdaQuery()
                .eq(SysUserRole::getUserId, userId)
                .eq(SysUserRole::getRoleId, roleId));
        if (removed > 0) {
            auditRecorder.recordSuccess(AuditEventType.UPDATE, appId, AuditTargetType.USER, String.valueOf(userId), null,
                    Map.of("roleId", roleId));
        }
    }

    /**
     * 用户脱敏邮箱：保留首字符，其余以星号代替。
     *
     * @param user 用户实体
     * @return 脱敏邮箱；未设置返回 null
     */
    public String maskedEmail(SysUser user) {
        return mask(piiCipher.decrypt(user.getEmailNonce(), user.getEmailCiphertext()));
    }

    /**
     * 统计一组角色去重后的权限数量（应用边界已由角色归属保证）。
     */
    private long countDistinctPermissions(List<Long> roleIds) {
        Set<Long> permissionIds = rolePermissionMapper.selectList(Wrappers.<SysRolePermission>lambdaQuery()
                        .in(SysRolePermission::getRoleId, roleIds)).stream()
                .map(SysRolePermission::getPermissionId)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        return permissionIds.isEmpty() ? 0
                : permissionMapper.selectCount(Wrappers.<SysPermission>lambdaQuery()
                        .in(SysPermission::getId, permissionIds));
    }

    /**
     * 设置邮箱：空串清空，非空独立 nonce 加密。
     */
    private void setEmail(SysUser user, String email) {
        if (email.isBlank()) {
            user.setEmailCiphertext(null);
            user.setEmailNonce(null);
        } else {
            user.setEmailNonce(piiCipher.randomNonce());
            user.setEmailCiphertext(piiCipher.encrypt(email.trim(), user.getEmailNonce()));
        }
    }

    /**
     * 创建时应用 PII：邮箱空值跳过，非空成对写入密文与 nonce。
     */
    private void applyPii(SysUser user, String email) {
        if (email != null && !email.isBlank()) {
            setEmail(user, email);
        }
    }

    private SysApplication requireApp(long appId) {
        SysApplication app = applicationMapper.selectById(appId);
        if (app == null) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
        return app;
    }

    private SysUser requireUser(long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
        return user;
    }

    /**
     * 校验用户存在且归属路径应用；跨应用访问按不存在处理。
     */
    private SysUser requireUserInApp(long appId, long userId) {
        SysUser user = requireUser(userId);
        if (!Long.valueOf(appId).equals(user.getAppId())) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
        return user;
    }

    /**
     * 保留管理应用下的账号不允许禁用/删除，防止系统失去全部管理员。
     */
    private void protectAdminAppUser(SysUser user, String action) {
        SysApplication app = applicationMapper.selectById(user.getAppId());
        if (app != null && SystemInitializationService.ADMIN_APP_CODE.equals(app.getAppCode())) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
    }

    /** 判断是否为初始化时创建的保留管理员。 */
    private boolean isInitialAdmin(SysUser user) {
        if (!SystemInitializationService.INITIAL_ADMIN_USERNAME.equals(user.getUsername())) {
            return false;
        }
        SysApplication app = applicationMapper.selectById(user.getAppId());
        return app != null && SystemInitializationService.ADMIN_APP_CODE.equals(app.getAppCode());
    }

    private String mask(String value) {
        if (value == null) {
            return null;
        }
        if (value.length() == 1) {
            return "*";
        }
        return value.charAt(0) + "***";
    }

    /**
     * 用户角色快照。
     *
     * @param roles 角色实体列表
     */
    public record UserRolesSnapshot(List<SysRole> roles) {
    }

    /**
     * 用户对外视图：邮箱只含脱敏值，性别使用稳定数字码。
     *
     * @param id                用户 ID
     * @param username          登录名
     * @param displayName       显示名称
     * @param appId             归属应用 ID
     * @param appName           归属应用名称
     * @param avatarBase64      头像 Data URL Base64
     * @param email             脱敏邮箱
     * @param gender            性别：0-未知，1-男，2-女
     * @param status           状态数字码
     * @param createTime       创建时间（UTC）
     * @param updateTime       更新时间（UTC）
     */
    public record UserView(
            Long id,
            String username,
            String displayName,
            Long appId,
            String appName,
            String avatarBase64,
            String email,
            int gender,
            int status,
            java.time.Instant createTime,
            java.time.Instant updateTime
    ) {
    }

    /**
     * 用户角色对外视图。
     *
     * @param roles 角色简要信息
     */
    public record UserRolesView(List<RoleRef> roles) {
    }

    /**
     * 角色简要信息。
     *
     * @param id       角色 ID
     * @param roleCode 角色编码
     * @param roleName 角色名称
     */
    public record RoleRef(Long id, String roleCode, String roleName) {
    }
}
