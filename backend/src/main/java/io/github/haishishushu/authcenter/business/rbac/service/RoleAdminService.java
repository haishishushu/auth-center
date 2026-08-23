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
import io.github.haishishushu.authcenter.business.rbac.entity.SysApplication;
import io.github.haishishushu.authcenter.business.rbac.entity.SysPermission;
import io.github.haishishushu.authcenter.business.rbac.entity.SysRole;
import io.github.haishishushu.authcenter.business.rbac.entity.SysRolePermission;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUserRole;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysApplicationMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysPermissionMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRoleMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRolePermissionMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserRoleMapper;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.util.InputNormalizer;
import io.github.haishishushu.authcenter.business.support.web.PageView;
import lombok.RequiredArgsConstructor;

/**
 * 角色管理服务：角色编码应用内唯一；删除前必须解除用户与权限关联。
 */
@Service
@RequiredArgsConstructor
public class RoleAdminService {

    /** 单角色权限数量上限。 */
    public static final int MAX_PERMISSIONS_PER_ROLE = 1000;

    private final SysRoleMapper roleMapper;
    private final SysApplicationMapper applicationMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final AuditEventRecorder auditRecorder;

    /**
     * 分页查询应用内角色。
     *
     * @param appId    应用 ID
     * @param roleName    角色名称模糊条件（可空）
     * @param roleCode    角色编码模糊条件（可空）
     * @param description 描述模糊条件（可空）
     * @param page        页码
     * @param pageSize    每页条数
     * @return 分页角色视图
     */
    public PageView<RoleView> page(
            long appId, String roleName, String roleCode, String description, long page, long pageSize) {
        return PageView.of(roleMapper.selectPage(new Page<>(page, pageSize),
                Wrappers.<SysRole>lambdaQuery()
                        .eq(SysRole::getAppId, appId)
                        .like(roleName != null && !roleName.isBlank(), SysRole::getRoleName, roleName)
                        .like(roleCode != null && !roleCode.isBlank(), SysRole::getRoleCode, roleCode)
                        .like(description != null && !description.isBlank(), SysRole::getDescription, description)
                        .orderByDesc(SysRole::getId)),
                this::toView);
    }

    /**
     * 查询当前应用内单个角色，避免跨应用读取。
     *
     * @param appId  应用 ID
     * @param roleId 角色 ID
     * @return 角色详情
     */
    public RoleView detail(long appId, long roleId) {
        return toView(requireRoleInApp(appId, roleId));
    }

    /**
     * 实体转对外视图。
     *
     * @param role 角色实体
     * @return 角色视图
     */
    public RoleView toView(SysRole role) {
        return new RoleView(
                role.getId(),
                role.getAppId(),
                role.getRoleCode(),
                role.getRoleName(),
                role.getDescription(),
                role.getCreateTime() == null ? null : role.getCreateTime().toInstant(ZoneOffset.UTC),
                role.getUpdateTime() == null ? null : role.getUpdateTime().toInstant(ZoneOffset.UTC));
    }

    /**
     * 在应用内创建角色。
     *
     * @param appId       应用 ID
     * @param roleCodeRaw 角色编码（规范化为大写）
     * @param roleName    角色名称
     * @param description 描述（可空）
     * @return 已创建角色
     */
    @Transactional
    public SysRole create(long appId, String roleCodeRaw, String roleName, String description) {
        requireApp(appId);
        String roleCode = InputNormalizer.normalizeUpperCode(roleCodeRaw);
        rejectReservedRoleCode(roleCode);
        SysRole role = new SysRole();
        role.setAppId(appId);
        role.setRoleCode(roleCode);
        role.setRoleName(InputNormalizer.requireText(roleName, 50));
        role.setDescription(InputNormalizer.cleanText(description, 200));
        try {
            roleMapper.insert(role);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        auditRecorder.recordSuccess(AuditEventType.CREATE, appId, AuditTargetType.ROLE, String.valueOf(role.getId()), null,
                Map.of("roleCode", role.getRoleCode()));
        return role;
    }

    /**
     * 更新角色信息。
     *
     * @param appId       应用 ID
     * @param roleId      角色 ID
     * @param roleCodeRaw 新角色编码（null 不变）
     * @param roleName    新名称（null 不变）
     * @param description 新描述（null 不变）
     * @return 更新后角色
     */
    @Transactional
    public SysRole update(long appId, long roleId, String roleCodeRaw, String roleName, String description) {
        SysRole role = requireRoleInApp(appId, roleId);
        rejectReservedRole(role);
        if (roleCodeRaw != null) {
            String normalized = InputNormalizer.normalizeUpperCode(roleCodeRaw);
            rejectReservedRoleCode(normalized);
            if (!normalized.equals(role.getRoleCode())) {
                role.setRoleCode(normalized);
            }
        }
        if (roleName != null) {
            role.setRoleName(InputNormalizer.requireText(roleName, 50));
        }
        if (description != null) {
            role.setDescription(InputNormalizer.cleanText(description, 200));
        }
        try {
            roleMapper.updateById(role);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        auditRecorder.recordSuccess(AuditEventType.UPDATE, appId, AuditTargetType.ROLE, String.valueOf(roleId), null,
                Map.of("roleCode", role.getRoleCode()));
        return role;
    }

    /**
     * 删除角色：仍关联用户或权限时拒绝，防止授权悬空。
     *
     * @param appId  应用 ID
     * @param roleId 角色 ID
     */
    @Transactional
    public void delete(long appId, long roleId) {
        SysRole role = requireRoleInApp(appId, roleId);
        rejectReservedRole(role);
        if (userRoleMapper.selectCount(Wrappers.<SysUserRole>lambdaQuery()
                .eq(SysUserRole::getRoleId, roleId)) > 0
                || rolePermissionMapper.selectCount(Wrappers.<SysRolePermission>lambdaQuery()
                        .eq(SysRolePermission::getRoleId, roleId)) > 0) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        roleMapper.deleteById(roleId);
        auditRecorder.recordSuccess(AuditEventType.DELETE, appId, AuditTargetType.ROLE, String.valueOf(roleId), null,
                Map.of("roleCode", role.getRoleCode()));
    }

    /**
     * 查询角色拥有的全部权限。
     *
     * @param appId  应用 ID
     * @param roleId 角色 ID
     * @return 权限视图列表
    */
    public RolePermissionsView permissionsOf(long appId, long roleId) {
        return new RolePermissionsView(loadRolePermissions(appId, roleId).stream()
                .map(PermissionAdminService::toView).toList());
    }

    /**
     * 加载角色权限快照（实体形式，供内部使用）。
     */
    private List<SysPermission> loadRolePermissions(long appId, long roleId) {
        requireRoleInApp(appId, roleId);
        List<Long> permissionIds = rolePermissionMapper.selectList(Wrappers.<SysRolePermission>lambdaQuery()
                        .eq(SysRolePermission::getRoleId, roleId)).stream()
                .map(SysRolePermission::getPermissionId)
                .toList();
        List<SysPermission> permissions = permissionIds.isEmpty() ? List.of()
                : permissionMapper.selectBatchIds(permissionIds).stream()
                        .filter(permission -> Long.valueOf(appId).equals(permission.getAppId()))
                        .toList();
        return permissions;
    }

    /**
     * 全量设置角色权限：权限必须属于同一应用；单角色最多 1000 个权限。
     *
     * @param appId           应用 ID
     * @param roleId          角色 ID
     * @param permissionIds   目标权限 ID 全集
     */
    @Transactional
    public void setPermissions(long appId, long roleId, List<Long> permissionIds) {
        requireRoleInApp(appId, roleId);
        List<Long> distinctIds = permissionIds == null ? List.of() : permissionIds.stream().distinct().toList();
        if (distinctIds.size() > MAX_PERMISSIONS_PER_ROLE) {
            throw new BusinessException(40004, "授权数量超过上限", HttpStatus.BAD_REQUEST);
        }
        if (!distinctIds.isEmpty()) {
            List<SysPermission> permissions = permissionMapper.selectBatchIds(distinctIds);
            if (permissions.size() != distinctIds.size() || permissions.stream()
                    .anyMatch(permission -> !Long.valueOf(appId).equals(permission.getAppId())
                            || Integer.valueOf(PermissionCatalogSyncService.CATALOG_PENDING_REMOVAL)
                                    .equals(permission.getCatalogState()))) {
                throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
            }
        }
        rolePermissionMapper.delete(Wrappers.<SysRolePermission>lambdaQuery()
                .eq(SysRolePermission::getRoleId, roleId));
        if (!distinctIds.isEmpty()) {
            List<SysRolePermission> rolePermissions = distinctIds.stream().map(permissionId -> {
                SysRolePermission rolePermission = new SysRolePermission();
                rolePermission.setRoleId(roleId);
                rolePermission.setPermissionId(permissionId);
                return rolePermission;
            }).toList();
            Db.saveBatch(rolePermissions);
        }
        auditRecorder.recordSuccess(AuditEventType.UPDATE, appId, AuditTargetType.ROLE, String.valueOf(roleId),
                null,
                Map.of("permissionIds", distinctIds));
    }

    /**
     * 移除角色单个权限。
     *
     * @param appId        应用 ID
     * @param roleId       角色 ID
     * @param permissionId 权限 ID
     */
    @Transactional
    public void removePermission(long appId, long roleId, long permissionId) {
        SysRole role = requireRoleInApp(appId, roleId);
        SysPermission permission = permissionMapper.selectById(permissionId);
        if (permission == null || !Long.valueOf(appId).equals(permission.getAppId())) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
        int removed = rolePermissionMapper.delete(Wrappers.<SysRolePermission>lambdaQuery()
                .eq(SysRolePermission::getRoleId, roleId)
                .eq(SysRolePermission::getPermissionId, permissionId));
        if (removed > 0) {
            auditRecorder.recordSuccess(AuditEventType.UPDATE, appId, AuditTargetType.ROLE, String.valueOf(roleId),
                    null, Map.of("permissionId", permissionId));
        }
    }

    private void requireApp(long appId) {
        SysApplication app = applicationMapper.selectById(appId);
        if (app == null) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
    }

    private SysRole requireRoleInApp(long appId, long roleId) {
        SysRole role = roleMapper.selectById(roleId);
        if (role == null || !Long.valueOf(appId).equals(role.getAppId())) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
        return role;
    }

    /** 系统保留角色不允许通过管理接口创建副本、改名改码或删除。 */
    private void rejectReservedRole(SysRole role) {
        rejectReservedRoleCode(role.getRoleCode());
    }

    private void rejectReservedRoleCode(String roleCode) {
        if (SystemInitializationService.SYSTEM_SUPER_ADMIN_ROLE_CODE.equals(roleCode)) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
    }

    /**
     * 角色对外视图。
     *
     * @param id          角色 ID
     * @param appId       所属应用 ID
     * @param roleCode    角色编码
     * @param roleName    角色名称
     * @param description 描述
     * @param createTime  创建时间（UTC）
     * @param updateTime  更新时间（UTC）
     */
    public record RoleView(
            Long id,
            Long appId,
            String roleCode,
            String roleName,
            String description,
            java.time.Instant createTime,
            java.time.Instant updateTime
    ) {
    }

    /**
     * 角色权限对外视图。
     *
     * @param permissions 权限视图列表
     */
    public record RolePermissionsView(List<PermissionAdminService.PermissionView> permissions) {
    }
}
