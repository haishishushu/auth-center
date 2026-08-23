package io.github.haishishushu.authcenter.business.rbac.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;

import io.github.haishishushu.authcenter.business.rbac.entity.SysPermission;
import io.github.haishishushu.authcenter.business.rbac.entity.SysRole;
import io.github.haishishushu.authcenter.business.rbac.entity.SysRolePermission;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUserRole;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysPermissionMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRoleMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRolePermissionMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserRoleMapper;
import io.github.haishishushu.authcenter.business.support.security.RequestAuthContext.AuthenticatedPrincipal;
import lombok.RequiredArgsConstructor;

/**
 * 权限决策服务：基于“当前 JWT 主体 + API Key 应用边界”计算角色与权限，
 * 全部查询批量执行避免 N+1；未分配角色时全部判定为无权限。
 */
@Service
@RequiredArgsConstructor
public class PermissionDecisionService {

    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysPermissionMapper permissionMapper;

    /**
     * 判断主体是否拥有指定权限。
     *
     * @param principal  已验证主体
     * @param permission 权限标识
     * @return 决策结果
     */
    public boolean checkPermission(AuthenticatedPrincipal principal, String permission) {
        Snapshot snapshot = snapshot(principal);
        return snapshot.permissions().contains(permission);
    }

    /**
     * 判断主体是否拥有指定角色。
     *
     * @param principal 已验证主体
     * @param roleCode  角色编码
     * @return 决策结果
     */
    public boolean checkRole(AuthenticatedPrincipal principal, String roleCode) {
        Snapshot snapshot = snapshot(principal);
        return snapshot.roles().contains(roleCode);
    }

    /**
     * 返回主体全部角色与权限。
     *
     * @param principal 已验证主体
     * @return 决策快照
     */
    public Snapshot userPermissions(AuthenticatedPrincipal principal) {
        return snapshot(principal);
    }

    /**
     * 批量校验权限（去重后执行）。
     *
     * @param principal   已验证主体
     * @param permissions 权限标识集合
     * @return 每个权限的校验结果
     */
    public Map<String, Boolean> checkBatch(AuthenticatedPrincipal principal, List<String> permissions) {
        Snapshot snapshot = snapshot(principal);
        Map<String, Boolean> results = new LinkedHashMap<>();
        permissions.stream().distinct().forEach(permission ->
                results.put(permission, snapshot.permissions().contains(permission)));
        return results;
    }

    /**
     * 计算主体授权快照：用户角色 → 角色权限，全部限定在应用边界内。
     */
    private Snapshot snapshot(AuthenticatedPrincipal principal) {
        List<SysUserRole> userRoles = userRoleMapper.selectList(Wrappers.<SysUserRole>lambdaQuery()
                .eq(SysUserRole::getUserId, principal.userId()));
        if (userRoles.isEmpty()) {
            return new Snapshot(List.of(), Set.of());
        }
        List<Long> roleIds = userRoles.stream().map(SysUserRole::getRoleId).toList();

        // 角色必须属于主体应用，跨应用角色在写入层已被禁止，读取层再校验一次。
        List<SysRole> roles = roleMapper.selectBatchIds(roleIds).stream()
                .filter(role -> Long.valueOf(principal.appId()).equals(role.getAppId()))
                .toList();
        if (roles.isEmpty()) {
            return new Snapshot(List.of(), Set.of());
        }
        List<String> roleCodes = roles.stream().map(SysRole::getRoleCode).toList();
        List<Long> effectiveRoleIds = roles.stream().map(SysRole::getId).toList();

        List<SysRolePermission> rolePermissions = rolePermissionMapper.selectList(
                Wrappers.<SysRolePermission>lambdaQuery()
                        .in(SysRolePermission::getRoleId, effectiveRoleIds));
        if (rolePermissions.isEmpty()) {
            return new Snapshot(roleCodes, Set.of());
        }
        List<Long> permissionIds = rolePermissions.stream()
                .map(SysRolePermission::getPermissionId)
                .distinct()
                .toList();

        Set<String> permissionCodes = permissionMapper.selectBatchIds(permissionIds).stream()
                .filter(permission -> Long.valueOf(principal.appId()).equals(permission.getAppId()))
                .filter(permission -> !Integer.valueOf(PermissionCatalogSyncService.CATALOG_PENDING_REMOVAL)
                        .equals(permission.getCatalogState()))
                .map(SysPermission::getPermissionCode)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return new Snapshot(roleCodes, Collections.unmodifiableSet(permissionCodes));
    }

    /**
     * 授权快照：应用内角色编码与去重权限标识。
     *
     * @param roles      角色编码列表
     * @param permissions 权限标识集合
     */
    public record Snapshot(List<String> roles, Set<String> permissions) {
    }
}
