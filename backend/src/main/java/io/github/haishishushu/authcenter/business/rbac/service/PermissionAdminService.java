package io.github.haishishushu.authcenter.business.rbac.service;

import java.util.Map;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import io.github.haishishushu.authcenter.business.audit.service.AuditEventRecorder;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditEventType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditTargetType;
import io.github.haishishushu.authcenter.business.rbac.entity.SysApplication;
import io.github.haishishushu.authcenter.business.rbac.entity.SysPermission;
import io.github.haishishushu.authcenter.business.rbac.entity.SysRolePermission;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysApplicationMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysPermissionMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRolePermissionMapper;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.util.InputNormalizer;
import io.github.haishishushu.authcenter.business.support.web.PageView;
import lombok.RequiredArgsConstructor;

/**
 * 权限管理服务：权限标识应用内唯一且符合小写冒号分段规范；
 * 删除前必须解除角色关联。
 */
@Service
@RequiredArgsConstructor
public class PermissionAdminService {

    private final SysPermissionMapper permissionMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysApplicationMapper applicationMapper;
    private final AuditEventRecorder auditRecorder;

    /**
     * 分页查询应用内权限，支持按名称、标识、模块、描述模糊查询。
     *
     * @param appId          应用 ID
     * @param permissionName 权限名称模糊条件（可空）
     * @param permissionCode 权限标识模糊条件（可空）
     * @param module         所属模块模糊条件（可空）
     * @param description    描述模糊条件（可空）
     * @param page           页码
     * @param pageSize       每页条数
     * @return 分页权限视图
     */
    public PageView<PermissionView> page(
            long appId, String permissionName, String permissionCode, String module, String description,
            long page, long pageSize) {
        return PageView.of(permissionMapper.selectPage(new Page<>(page, pageSize),
                Wrappers.<SysPermission>lambdaQuery()
                        .eq(SysPermission::getAppId, appId)
                        .like(permissionName != null && !permissionName.isBlank(),
                                SysPermission::getPermissionName, permissionName)
                        .like(permissionCode != null && !permissionCode.isBlank(),
                                SysPermission::getPermissionCode, permissionCode)
                        .like(module != null && !module.isBlank(), SysPermission::getModule, module)
                        .like(description != null && !description.isBlank(),
                                SysPermission::getDescription, description)
                        .orderByDesc(SysPermission::getId)),
                PermissionAdminService::toView);
    }

    /**
     * 查询当前应用内单个权限，避免跨应用读取。
     *
     * @param appId        应用 ID
     * @param permissionId 权限 ID
     * @return 权限详情
     */
    public PermissionView detail(long appId, long permissionId) {
        return toView(requirePermissionInApp(appId, permissionId));
    }

    /**
     * 实体转对外视图。
     *
     * @param permission 权限实体
     * @return 权限视图
     */
    public static PermissionView toView(SysPermission permission) {
        return new PermissionView(
                permission.getId(),
                permission.getAppId(),
                permission.getPermissionCode(),
                permission.getPermissionName(),
                permission.getModule(),
                permission.getDescription(),
                Integer.valueOf(PermissionCatalogSyncService.CATALOG_MANAGED)
                        .equals(permission.getCatalogManaged()),
                Integer.valueOf(PermissionCatalogSyncService.CATALOG_PENDING_REMOVAL)
                        .equals(permission.getCatalogState()) ? "PENDING_REMOVAL" : "ACTIVE",
                permission.getCreateTime() == null ? null
                        : permission.getCreateTime().toInstant(java.time.ZoneOffset.UTC),
                permission.getUpdateTime() == null ? null
                        : permission.getUpdateTime().toInstant(java.time.ZoneOffset.UTC));
    }

    /**
     * 在应用内创建权限。
     *
     * @param appId            应用 ID
     * @param permissionCodeRaw 权限标识（规范化为小写冒号分段）
     * @param permissionName   权限名称
     * @param module           所属模块
     * @param description      描述（可空）
     * @return 已创建权限
     */
    @Transactional
    public SysPermission create(long appId, String permissionCodeRaw, String permissionName,
                                String module, String description) {
        requireApp(appId);
        SysPermission permission = new SysPermission();
        permission.setAppId(appId);
        permission.setPermissionCode(InputNormalizer.normalizePermissionCode(permissionCodeRaw));
        permission.setPermissionName(InputNormalizer.requireText(permissionName, 50));
        permission.setModule(InputNormalizer.requireText(module, 50));
        permission.setDescription(InputNormalizer.cleanText(description, 200));
        try {
            permissionMapper.insert(permission);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        auditRecorder.recordSuccess(AuditEventType.CREATE, appId, AuditTargetType.PERMISSION,
                String.valueOf(permission.getId()), null, Map.of("permissionCode", permission.getPermissionCode()));
        return permission;
    }

    /**
     * 更新权限信息。
     *
     * @param appId             应用 ID
     * @param permissionId      权限 ID
     * @param permissionCodeRaw 新权限标识（null 不变）
     * @param permissionName    新名称（null 不变）
     * @param module            新模块（null 不变）
     * @param description       新描述（null 不变）
     * @return 更新后权限
     */
    @Transactional
    public SysPermission update(long appId, long permissionId, String permissionCodeRaw,
                                String permissionName, String module, String description) {
        SysPermission permission = requirePermissionInApp(appId, permissionId);
        if (permissionCodeRaw != null) {
            String normalized = InputNormalizer.normalizePermissionCode(permissionCodeRaw);
            if (!normalized.equals(permission.getPermissionCode())) {
                permission.setPermissionCode(normalized);
            }
        }
        if (permissionName != null) {
            permission.setPermissionName(InputNormalizer.requireText(permissionName, 50));
        }
        if (module != null) {
            permission.setModule(InputNormalizer.requireText(module, 50));
        }
        if (description != null) {
            permission.setDescription(InputNormalizer.cleanText(description, 200));
        }
        try {
            permissionMapper.updateById(permission);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        auditRecorder.recordSuccess(AuditEventType.UPDATE, appId, AuditTargetType.PERMISSION,
                String.valueOf(permissionId), null, null);
        return permission;
    }

    /**
     * 删除权限：仍被角色关联时拒绝。
     *
     * @param appId        应用 ID
     * @param permissionId 权限 ID
     */
    @Transactional
    public void delete(long appId, long permissionId) {
        SysPermission permission = requirePermissionInApp(appId, permissionId);
        if (rolePermissionMapper.selectCount(Wrappers.<SysRolePermission>lambdaQuery()
                .eq(SysRolePermission::getPermissionId, permissionId)) > 0) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        permissionMapper.deleteById(permissionId);
        auditRecorder.recordSuccess(AuditEventType.DELETE, appId, AuditTargetType.PERMISSION,
                String.valueOf(permissionId), null, Map.of("permissionCode", permission.getPermissionCode()));
    }

    private void requireApp(long appId) {
        SysApplication app = applicationMapper.selectById(appId);
        if (app == null) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
    }

    private SysPermission requirePermissionInApp(long appId, long permissionId) {
        SysPermission permission = permissionMapper.selectById(permissionId);
        if (permission == null || !Long.valueOf(appId).equals(permission.getAppId())) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
        return permission;
    }

    /**
     * 权限对外视图。
     *
     * @param id             权限 ID
     * @param appId          所属应用 ID
     * @param permissionCode 权限标识
     * @param permissionName 权限名称
     * @param module         所属模块
     * @param description    描述
     * @param catalogManaged 是否由服务目录托管
     * @param catalogState   目录状态
     * @param createTime     创建时间（UTC）
     * @param updateTime     更新时间（UTC）
     */
    public record PermissionView(
            Long id,
            Long appId,
            String permissionCode,
            String permissionName,
            String module,
            String description,
            boolean catalogManaged,
            String catalogState,
            java.time.Instant createTime,
            java.time.Instant updateTime
    ) {
    }
}
