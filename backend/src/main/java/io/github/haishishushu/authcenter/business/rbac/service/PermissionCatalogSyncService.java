package io.github.haishishushu.authcenter.business.rbac.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.toolkit.Db;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.haishishushu.authcenter.business.audit.service.AuditEventRecorder;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditEventType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditTargetType;
import io.github.haishishushu.authcenter.business.rbac.entity.SysApplication;
import io.github.haishishushu.authcenter.business.rbac.entity.SysPermission;
import io.github.haishishushu.authcenter.business.rbac.entity.SysPermissionCatalogSync;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysApplicationMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysPermissionCatalogSyncMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysPermissionMapper;
import io.github.haishishushu.authcenter.business.support.cache.RedisKeys;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.util.InputNormalizer;
import lombok.RequiredArgsConstructor;

/**
 * 权限目录同步服务。第三方服务上传完整权限清单，中台按权限编码幂等新增、
 * 更新；清单中消失的托管权限进入待下线状态，不直接删除。
 */
@Service
@RequiredArgsConstructor
public class PermissionCatalogSyncService {

    public static final int SYNC_SUCCESS = 1;
    public static final int SYNC_FAILED = 2;
    public static final int CATALOG_MANAGED = 1;
    public static final int CATALOG_ACTIVE = 1;
    public static final int CATALOG_PENDING_REMOVAL = 2;

    private static final TypeReference<List<CatalogItem>> CATALOG_TYPE = new TypeReference<>() { };

    private final SysPermissionMapper permissionMapper;
    private final SysPermissionCatalogSyncMapper catalogSyncMapper;
    private final SysApplicationMapper applicationMapper;
    private final AuditEventRecorder auditRecorder;
    private final ObjectMapper objectMapper;

    /** 同步调用应用自己的完整权限目录。 */
    @Transactional
    public SyncResult sync(long appId, String serviceVersion, List<CatalogItem> items) {
        return synchronize(appId, serviceVersion, items, false);
    }

    /** 使用最近一次成功快照在中台内部重新处理，不调用第三方服务。 */
    @Transactional
    public SyncResult reprocess(long appId) {
        requireApp(appId);
        SysPermissionCatalogSync state = findState(appId);
        if (state == null || state.getCatalogPayload() == null || state.getServiceVersion() == null) {
            throw new BusinessException(40901, "尚无可重新处理的权限目录", HttpStatus.CONFLICT);
        }
        List<CatalogItem> items = readSnapshotItems(appId, state);
        return synchronize(appId, state.getServiceVersion(), items, true);
    }

    /**
     * 读取最近成功快照。早期演示数据保存的是 demo-seed 占位对象，
     * 这类数据可从当前有效的目录托管权限安全恢复，并在本次重处理后写回标准数组快照。
     */
    private List<CatalogItem> readSnapshotItems(long appId, SysPermissionCatalogSync state) {
        try {
            JsonNode payload = objectMapper.readTree(state.getCatalogPayload());
            if (payload != null && payload.isArray()) {
                return objectMapper.convertValue(payload, CATALOG_TYPE);
            }
            if (isLegacyDemoSnapshot(payload)) {
                return rebuildLegacyDemoSnapshot(appId, state);
            }
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw invalidSnapshot(exception);
        }
        throw invalidSnapshot(null);
    }

    private boolean isLegacyDemoSnapshot(JsonNode payload) {
        return payload != null && payload.isObject()
                && "demo-seed".equals(payload.path("source").asText());
    }

    private List<CatalogItem> rebuildLegacyDemoSnapshot(long appId, SysPermissionCatalogSync state) {
        List<CatalogItem> items = permissionMapper.selectList(
                        Wrappers.<SysPermission>lambdaQuery()
                                .eq(SysPermission::getAppId, appId)
                                .eq(SysPermission::getCatalogManaged, CATALOG_MANAGED)
                                .eq(SysPermission::getCatalogState, CATALOG_ACTIVE)
                                .orderByAsc(SysPermission::getPermissionCode))
                .stream()
                .map(permission -> new CatalogItem(
                        permission.getPermissionCode(),
                        permission.getPermissionName(),
                        permission.getModule(),
                        permission.getDescription()))
                .toList();
        if (items.isEmpty() || items.size() != valueOrZero(state.getPermissionCount())) {
            throw invalidSnapshot(null);
        }
        return items;
    }

    private BusinessException invalidSnapshot(Exception cause) {
        BusinessException exception = new BusinessException(
                40903,
                "最近成功快照格式无效，请由业务服务重新上传权限目录",
                HttpStatus.CONFLICT);
        if (cause != null) {
            exception.initCause(cause);
        }
        return exception;
    }

    /** 查询单个应用的同步状态；从未同步时返回 NEVER。 */
    public CatalogStatusView status(long appId) {
        requireApp(appId);
        return toStatusView(findState(appId));
    }

    /**
     * 在主同步事务回滚后独立记录失败状态。失败不会覆盖最近成功目录，
     * 因而运行中的服务仍可继续使用旧权限数据。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(long appId, String attemptedVersion, RuntimeException exception) {
        SysPermissionCatalogSync state = findState(appId);
        boolean creating = state == null;
        if (creating) {
            state = new SysPermissionCatalogSync();
            state.setAppId(appId);
            state.setPermissionCount(0);
            state.setPendingRemovalCount(0);
            state.setVersion(1L);
        } else {
            state.setVersion(state.getVersion() + 1);
        }
        state.setSyncStatus(SYNC_FAILED);
        state.setLastAttemptVersion(safeAttemptVersion(attemptedVersion));
        state.setLastAttemptAt(LocalDateTime.now(ZoneOffset.UTC));
        state.setLastError(safeFailureSummary(exception));
        if (creating) {
            catalogSyncMapper.insert(state);
        } else {
            catalogSyncMapper.updateById(state);
        }
    }

    /** 把持久化状态转换为稳定的管理端视图。 */
    public static CatalogStatusView toStatusView(SysPermissionCatalogSync state) {
        if (state == null) {
            return new CatalogStatusView("NEVER", null, null, 0, 0,
                    null, null, null, null);
        }
        return new CatalogStatusView(
                state.getSyncStatus() == SYNC_SUCCESS ? "SUCCESS" : "FAILED",
                state.getServiceVersion(),
                state.getCatalogHash(),
                valueOrZero(state.getPermissionCount()),
                valueOrZero(state.getPendingRemovalCount()),
                state.getLastAttemptVersion(),
                toInstant(state.getLastAttemptAt()),
                toInstant(state.getLastSuccessAt()),
                state.getLastError());
    }

    private SyncResult synchronize(long appId, String serviceVersionRaw, List<CatalogItem> items,
                                   boolean force) {
        requireApp(appId);
        String serviceVersion = InputNormalizer.requireText(serviceVersionRaw, 64);
        LinkedHashMap<String, CatalogItem> normalizedItems = normalize(items);
        List<CatalogItem> canonicalItems = normalizedItems.values().stream()
                .sorted(java.util.Comparator.comparing(CatalogItem::permissionCode))
                .toList();
        String payload = writeCatalog(canonicalItems);
        String catalogHash = RedisKeys.sha256Hex(payload);

        SysPermissionCatalogSync previousState = findState(appId);
        if (!force && previousState != null
                && Objects.equals(serviceVersion, previousState.getServiceVersion())
                && previousState.getCatalogHash() != null
                && !Objects.equals(catalogHash, previousState.getCatalogHash())) {
            throw new BusinessException(40902,
                    "同一服务版本的权限目录内容不可变，请提升 serviceVersion",
                    HttpStatus.CONFLICT);
        }

        List<String> permissionCodes = canonicalItems.stream().map(CatalogItem::permissionCode).toList();
        Map<String, SysPermission> existing = permissionMapper
                .selectByCodes(appId, permissionCodes)
                .stream()
                .collect(Collectors.toMap(SysPermission::getPermissionCode, Function.identity()));

        int updated = 0;
        int reactivated = 0;
        int unchanged = 0;
        List<SysPermission> newPermissions = new java.util.ArrayList<>(canonicalItems.size());
        for (CatalogItem item : canonicalItems) {
            SysPermission permission = existing.get(item.permissionCode());
            if (permission == null) {
                newPermissions.add(toEntity(appId, item));
                continue;
            }
            boolean wasPending = Integer.valueOf(CATALOG_PENDING_REMOVAL).equals(permission.getCatalogState());
            boolean changed = metadataChanged(permission, item);
            applyMetadata(permission, item);
            if (changed) {
                permissionMapper.updateById(permission);
                updated++;
                if (wasPending) {
                    reactivated++;
                }
            } else {
                unchanged++;
            }
        }
        int created = newPermissions.size();
        if (!newPermissions.isEmpty()) {
            Db.saveBatch(newPermissions);
        }

        int newlyPending = permissionMapper.markMissingCatalogPermissionsPending(appId, permissionCodes);
        int pendingTotal = Math.toIntExact(permissionMapper.selectCount(
                Wrappers.<SysPermission>lambdaQuery()
                        .eq(SysPermission::getAppId, appId)
                        .eq(SysPermission::getCatalogManaged, CATALOG_MANAGED)
                        .eq(SysPermission::getCatalogState, CATALOG_PENDING_REMOVAL)));
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        saveSuccessState(previousState, appId, serviceVersion, catalogHash, payload,
                canonicalItems.size(), pendingTotal, now);

        SyncResult result = new SyncResult(serviceVersion, catalogHash, canonicalItems.size(),
                created, updated, reactivated, unchanged, newlyPending, pendingTotal,
                now.toInstant(ZoneOffset.UTC));
        auditRecorder.recordSuccess(AuditEventType.PERMISSION_CATALOG_SYNC, appId, AuditTargetType.PERMISSION_CATALOG,
                String.valueOf(appId), null, Map.of(
                        "serviceVersion", serviceVersion,
                        "catalogHash", catalogHash,
                        "received", result.received(),
                        "created", result.created(),
                        "updated", result.updated(),
                        "reactivated", result.reactivated(),
                        "newlyPendingRemoval", result.newlyPendingRemoval(),
                        "pendingRemovalTotal", result.pendingRemovalTotal()));
        return result;
    }

    private void saveSuccessState(SysPermissionCatalogSync state, long appId, String serviceVersion,
                                  String catalogHash, String payload, int permissionCount,
                                  int pendingRemovalCount, LocalDateTime now) {
        boolean creating = state == null;
        if (creating) {
            state = new SysPermissionCatalogSync();
            state.setAppId(appId);
            state.setVersion(1L);
        } else {
            state.setVersion(state.getVersion() + 1);
        }
        state.setSyncStatus(SYNC_SUCCESS);
        state.setServiceVersion(serviceVersion);
        state.setCatalogHash(catalogHash);
        state.setCatalogPayload(payload);
        state.setPermissionCount(permissionCount);
        state.setPendingRemovalCount(pendingRemovalCount);
        state.setLastAttemptVersion(serviceVersion);
        state.setLastAttemptAt(now);
        state.setLastSuccessAt(now);
        state.setLastError(null);
        if (creating) {
            catalogSyncMapper.insert(state);
        } else {
            catalogSyncMapper.updateById(state);
        }
    }

    private LinkedHashMap<String, CatalogItem> normalize(List<CatalogItem> items) {
        if (items == null || items.isEmpty() || items.size() > 500) {
            throw badRequest();
        }
        LinkedHashMap<String, CatalogItem> normalized = new LinkedHashMap<>();
        for (CatalogItem item : items) {
            if (item == null) {
                throw badRequest();
            }
            CatalogItem value = new CatalogItem(
                    InputNormalizer.normalizePermissionCode(item.permissionCode()),
                    InputNormalizer.requireText(item.permissionName(), 50),
                    InputNormalizer.requireText(item.module(), 50),
                    InputNormalizer.cleanText(item.description(), 200));
            if (normalized.putIfAbsent(value.permissionCode(), value) != null) {
                throw badRequest();
            }
        }
        return normalized;
    }

    private SysPermission toEntity(long appId, CatalogItem item) {
        SysPermission permission = new SysPermission();
        permission.setAppId(appId);
        permission.setPermissionCode(item.permissionCode());
        applyMetadata(permission, item);
        return permission;
    }

    private void applyMetadata(SysPermission permission, CatalogItem item) {
        permission.setPermissionName(item.permissionName());
        permission.setModule(item.module());
        permission.setDescription(item.description());
        permission.setCatalogManaged(CATALOG_MANAGED);
        permission.setCatalogState(CATALOG_ACTIVE);
    }

    private boolean metadataChanged(SysPermission permission, CatalogItem item) {
        return !Objects.equals(permission.getPermissionName(), item.permissionName())
                || !Objects.equals(permission.getModule(), item.module())
                || !Objects.equals(permission.getDescription(), item.description())
                || !Integer.valueOf(CATALOG_MANAGED).equals(permission.getCatalogManaged())
                || !Integer.valueOf(CATALOG_ACTIVE).equals(permission.getCatalogState());
    }

    private String writeCatalog(List<CatalogItem> items) {
        try {
            return objectMapper.writeValueAsString(items);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("权限目录无法序列化", exception);
        }
    }

    private void requireApp(long appId) {
        if (applicationMapper.selectById(appId) == null) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
    }

    /** app_id 是同步状态的业务唯一键，不能再按自增主键直接查询。 */
    private SysPermissionCatalogSync findState(long appId) {
        return catalogSyncMapper.selectOne(Wrappers.<SysPermissionCatalogSync>lambdaQuery()
                .eq(SysPermissionCatalogSync::getAppId, appId));
    }

    private static String safeAttemptVersion(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.substring(0, Math.min(trimmed.length(), 64));
    }

    private static String safeFailureSummary(RuntimeException exception) {
        if (exception instanceof BusinessException businessException) {
            return "同步失败，业务码=" + businessException.getCode();
        }
        return "同步处理失败，请查看服务端日志";
    }

    private static int valueOrZero(Integer value) {
        return value == null ? 0 : value;
    }

    private static java.time.Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }

    private BusinessException badRequest() {
        return new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
    }

    /** 第三方应用声明的单个权限。 */
    public record CatalogItem(String permissionCode, String permissionName,
                              String module, String description) {
    }

    /** 权限目录同步统计与服务端生成的稳定目录指纹。 */
    public record SyncResult(
            String serviceVersion,
            String catalogHash,
            int received,
            int created,
            int updated,
            int reactivated,
            int unchanged,
            int newlyPendingRemoval,
            int pendingRemovalTotal,
            java.time.Instant syncedAt
    ) {
    }

    /** 管理端可见的权限目录同步状态。 */
    public record CatalogStatusView(
            String status,
            String serviceVersion,
            String catalogHash,
            int permissionCount,
            int pendingRemovalCount,
            String lastAttemptVersion,
            java.time.Instant lastAttemptAt,
            java.time.Instant lastSuccessAt,
            String lastError
    ) {
    }
}
