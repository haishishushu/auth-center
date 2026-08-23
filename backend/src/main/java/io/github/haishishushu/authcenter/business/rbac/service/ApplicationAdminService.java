package io.github.haishishushu.authcenter.business.rbac.service;

import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import io.github.haishishushu.authcenter.business.audit.service.AuditEventRecorder;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditEventType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditTargetType;
import io.github.haishishushu.authcenter.business.auth.entity.SysApiKey;
import io.github.haishishushu.authcenter.business.auth.mapper.SysApiKeyMapper;
import io.github.haishishushu.authcenter.business.auth.service.ApiKeyAdmissionService;
import io.github.haishishushu.authcenter.business.auth.service.SessionService;
import io.github.haishishushu.authcenter.business.rbac.entity.SysApplication;
import io.github.haishishushu.authcenter.business.rbac.entity.SysPermission;
import io.github.haishishushu.authcenter.business.rbac.entity.SysPermissionCatalogSync;
import io.github.haishishushu.authcenter.business.rbac.entity.SysRole;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUser;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysApplicationMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysPermissionMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysPermissionCatalogSyncMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRoleMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserMapper;
import io.github.haishishushu.authcenter.business.rbac.model.enums.ApplicationStatus;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.util.InputNormalizer;
import io.github.haishishushu.authcenter.business.support.web.PageView;
import io.github.haishishushu.authcenter.business.rbac.service.PermissionCatalogSyncService.CatalogStatusView;
import lombok.RequiredArgsConstructor;

/**
 * 业务应用管理服务：应用是授权边界，appCode 全局唯一且创建后不可修改。
 * 禁用应用属于安全收紧：先写 Redis 应用级拒绝标记（Redis 不可用即拒绝
 * 操作），再提交 MySQL，并撤销该应用全部用户会话；重新启用属于安全
 * 放宽：先提交 MySQL 再删除拒绝标记。保留管理应用禁止禁用与删除。
 */
@Service
@RequiredArgsConstructor
public class ApplicationAdminService {

    private final SysApplicationMapper applicationMapper;
    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysPermissionCatalogSyncMapper catalogSyncMapper;
    private final SysApiKeyMapper apiKeyMapper;
    private final ApiKeyAdmissionService apiKeyAdmissionService;
    private final SessionService sessionService;
    private final AuditEventRecorder auditRecorder;

    /**
     * 分页查询业务应用。
     *
     * @param appName  名称模糊筛选（可空）
     * @param appCode  编码精确筛选（可空，将规范化为大写）
     * @param status   状态筛选（可空）
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页应用视图
     */
    public PageView<AppView> page(String appName, String appCode, ApplicationStatus status,
                                  long page, long pageSize) {
        // 条件参数需先规范化求值，避免可空筛选触发 NPE。
        String normalizedCode = appCode == null || appCode.isBlank() ? null
                : appCode.trim().toUpperCase(java.util.Locale.ROOT);
        Page<SysApplication> entityPage = applicationMapper.selectPage(new Page<>(page, pageSize),
                Wrappers.<SysApplication>lambdaQuery()
                        .like(appName != null && !appName.isBlank(), SysApplication::getAppName, appName)
                        .eq(normalizedCode != null, SysApplication::getAppCode, normalizedCode)
                        .eq(status != null, SysApplication::getStatus, status)
                        .orderByDesc(SysApplication::getId));
        List<Long> appIds = entityPage.getRecords().stream().map(SysApplication::getId).toList();
        Map<Long, SysPermissionCatalogSync> syncStates = appIds.isEmpty() ? Map.of()
                : catalogSyncMapper.selectList(Wrappers.<SysPermissionCatalogSync>lambdaQuery()
                                .in(SysPermissionCatalogSync::getAppId, appIds)).stream()
                        .collect(Collectors.toMap(SysPermissionCatalogSync::getAppId, Function.identity()));
        return new PageView<>(entityPage.getRecords().stream()
                .map(app -> toView(app, syncStates.get(app.getId())))
                .toList(), entityPage.getCurrent(), entityPage.getSize(), entityPage.getTotal());
    }

    /**
     * 实体转对外视图。
     *
     * @param app 应用实体
     * @return 应用视图
     */
    public static AppView toView(SysApplication app) {
        return toView(app, null);
    }

    /** 实体与目录同步状态转对外视图。 */
    public static AppView toView(SysApplication app, SysPermissionCatalogSync syncState) {
        return new AppView(
                app.getId(),
                app.getAppCode(),
                app.getAppName(),
                app.getStatus().code(),
                app.getDescription(),
                app.getCreateTime() == null ? null : app.getCreateTime().toInstant(ZoneOffset.UTC),
                app.getUpdateTime() == null ? null : app.getUpdateTime().toInstant(ZoneOffset.UTC),
                PermissionCatalogSyncService.toStatusView(syncState));
    }

    /**
     * 查询应用详情。
     *
     * @param appId 应用 ID
     * @return 应用视图
     */
    public AppView detail(long appId) {
        return toView(requireApp(appId), findSyncState(appId));
    }

    /**
     * 创建业务应用：appCode 规范化为大写且全局唯一。
     *
     * @param appCodeRaw 应用编码
     * @param appName    应用名称
     * @param description 描述（可空）
     * @return 已创建应用
     */
    @Transactional
    public SysApplication create(String appCodeRaw, String appName, String description) {
        String appCode = InputNormalizer.normalizeUpperCode(appCodeRaw);
        SysApplication app = new SysApplication();
        app.setAppCode(appCode);
        app.setAppName(InputNormalizer.requireText(appName, 100));
        app.setStatus(ApplicationStatus.ACTIVE);
        app.setDescription(InputNormalizer.cleanText(description, 200));
        try {
            applicationMapper.insert(app);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        auditRecorder.recordSuccess(AuditEventType.CREATE, app.getId(), AuditTargetType.APPLICATION, appCode, null,
                Map.of("appName", app.getAppName()));
        return app;
    }

    /** 创建应用并返回不泄漏持久化实体的管理端视图。 */
    @Transactional
    public AppView createView(String appCodeRaw, String appName, String description) {
        SysApplication app = create(appCodeRaw, appName, description);
        // create_time / update_time 由 MySQL 生成，重新查询后再返回完整时间字段。
        return detail(app.getId());
    }

    /**
     * 更新应用基本信息：只允许名称与描述，编码不可修改。
     *
     * @param appId       应用 ID
     * @param appName     应用名称（null 表示不变）
     * @param description 描述（null 表示不变）
     * @return 更新后应用
     */
    @Transactional
    public SysApplication update(long appId, String appName, String description) {
        SysApplication app = requireApp(appId);
        if (appName != null) {
            app.setAppName(InputNormalizer.requireText(appName, 100));
        }
        if (description != null) {
            app.setDescription(InputNormalizer.cleanText(description, 200));
        }
        applicationMapper.updateById(app);
        auditRecorder.recordSuccess(AuditEventType.UPDATE, appId, AuditTargetType.APPLICATION, app.getAppCode(), null,
                Map.of("appName", app.getAppName()));
        return app;
    }

    /** 更新应用并返回包含权限同步状态的管理端视图。 */
    @Transactional
    public AppView updateView(long appId, String appName, String description) {
        update(appId, appName, description);
        return detail(appId);
    }

    /**
     * 启用/禁用应用：禁用使全部 API Key 立即失效并撤销全部会话；
     * 保留管理应用不允许禁用。
     *
     * @param appId  应用 ID
     * @param status 目标状态（仅启用/禁用）
     */
    @Transactional
    public void updateStatus(long appId, ApplicationStatus status) {
        if (status != ApplicationStatus.ACTIVE && status != ApplicationStatus.DISABLED) {
            throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
        }
        SysApplication app = requireApp(appId);
        if (status == ApplicationStatus.DISABLED && isReservedAdminApp(app)) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        if (app.getStatus() == status) {
            return;
        }
        ApplicationStatus before = app.getStatus();
        if (status == ApplicationStatus.DISABLED) {
            // 安全收紧：先写应用级拒绝标记（Redis 不可用直接失败），再提交 MySQL。
            apiKeyAdmissionService.setAppDeny(appId, true);
            app.setStatus(status);
            applicationMapper.updateById(app);
            sessionService.revokeAllForApp(appId);
        } else {
            // 安全放宽：先提交 MySQL，再删除拒绝标记。
            app.setStatus(status);
            applicationMapper.updateById(app);
            apiKeyAdmissionService.setAppDeny(appId, false);
        }
        auditRecorder.recordSuccess(AuditEventType.STATUS_CHANGED, appId, AuditTargetType.APPLICATION, app.getAppCode(),
                Map.of("status", before.code()), Map.of("status", status.code()));
    }

    /**
     * 物理删除应用：存在用户、角色、权限或 API Key 时禁止删除。
     *
     * @param appId 应用 ID
     */
    @Transactional
    public void delete(long appId) {
        SysApplication app = requireApp(appId);
        if (isReservedAdminApp(app)) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        if (hasAssociatedData(appId)) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        applicationMapper.deleteById(appId);
        catalogSyncMapper.delete(Wrappers.<SysPermissionCatalogSync>lambdaQuery()
                .eq(SysPermissionCatalogSync::getAppId, appId));
        auditRecorder.recordSuccess(AuditEventType.DELETE, appId, AuditTargetType.APPLICATION, app.getAppCode(),
                null, Map.of("deleted", true));
    }

    /**
     * 应用是否仍被用户、角色、权限或 API Key 引用。
     */
    private boolean hasAssociatedData(long appId) {
        return userMapper.selectCount(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getAppId, appId)) > 0
                || roleMapper.selectCount(Wrappers.<SysRole>lambdaQuery()
                        .eq(SysRole::getAppId, appId)) > 0
                || permissionMapper.selectCount(Wrappers.<SysPermission>lambdaQuery()
                        .eq(SysPermission::getAppId, appId)) > 0
                || apiKeyMapper.selectCount(Wrappers.<SysApiKey>lambdaQuery()
                        .eq(SysApiKey::getAppId, appId)) > 0;
    }

    private boolean isReservedAdminApp(SysApplication app) {
        return SystemInitializationService.ADMIN_APP_CODE.equals(app.getAppCode());
    }

    /** 按应用 ID 查询权限目录同步状态，app_id 在表内保持唯一。 */
    private SysPermissionCatalogSync findSyncState(long appId) {
        return catalogSyncMapper.selectOne(Wrappers.<SysPermissionCatalogSync>lambdaQuery()
                .eq(SysPermissionCatalogSync::getAppId, appId));
    }

    private SysApplication requireApp(long appId) {
        SysApplication app = applicationMapper.selectById(appId);
        if (app == null) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
        return app;
    }

    /**
     * 应用对外视图。
     *
     * @param id            应用 ID
     * @param appCode       应用编码
     * @param appName       应用名称
     * @param status        状态数字码
     * @param description   描述
     * @param createTime    创建时间（UTC）
     * @param updateTime    更新时间（UTC）
     * @param permissionSync 权限目录同步状态
     */
    public record AppView(
            Long id,
            String appCode,
            String appName,
            int status,
            String description,
            java.time.Instant createTime,
            java.time.Instant updateTime,
            CatalogStatusView permissionSync
    ) {
    }
}
