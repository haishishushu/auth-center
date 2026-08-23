package io.github.haishishushu.authcenter.business.auth.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.haishishushu.authcenter.business.audit.service.AuditEventRecorder;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditEventType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditTargetType;
import io.github.haishishushu.authcenter.business.auth.entity.SysApiKey;
import io.github.haishishushu.authcenter.business.auth.mapper.SysApiKeyMapper;
import io.github.haishishushu.authcenter.business.auth.model.ApiKeyScopes;
import io.github.haishishushu.authcenter.business.auth.model.enums.ApiKeyStatus;
import io.github.haishishushu.authcenter.business.rbac.entity.SysApplication;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysApplicationMapper;
import io.github.haishishushu.authcenter.business.rbac.model.enums.ApplicationStatus;
import io.github.haishishushu.authcenter.business.rbac.service.SystemInitializationService;
import io.github.haishishushu.authcenter.business.support.cache.RedisKeys;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.util.InputNormalizer;
import io.github.haishishushu.authcenter.business.support.web.PageView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * API Key 管理服务：新建 Key 立即启用；更新操作会在原记录上重新生成密钥，
 * 旧密钥立即失效。删除前先写 Redis
 * 拒绝墓碑以避免旧密钥继续被缓存放行。普通应用 Key 禁止 ADMIN_API scope，
 * 该 scope 只能通过系统初始化授予保留管理应用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApiKeyAdminService {

    private final SysApiKeyMapper apiKeyMapper;
    private final SysApplicationMapper applicationMapper;
    private final ApiKeyGenerator apiKeyGenerator;
    private final ApiKeyAdmissionService admissionService;
    private final AuditEventRecorder auditRecorder;
    private final ObjectMapper objectMapper;

    /**
     * 分页查询应用 API Key：只返回元数据与脱敏提示，永不返回明文。
     *
     * @param appId    应用 ID
     * @param name     名称模糊筛选（可空）
     * @param status   状态筛选（可空）
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页 Key 视图
     */
    public PageView<ApiKeyView> page(long appId, String name, ApiKeyStatus status, long page, long pageSize) {
        return PageView.of(apiKeyMapper.selectPage(new Page<>(page, pageSize),
                Wrappers.<SysApiKey>lambdaQuery()
                        .eq(SysApiKey::getAppId, appId)
                        .like(name != null && !name.isBlank(), SysApiKey::getName, name)
                        .eq(status != null, SysApiKey::getStatus, status)
                        .orderByDesc(SysApiKey::getCreateTime)),
                this::toView);
    }

    /**
     * 实体转对外视图：永不携带 key_hash 或明文。
     *
     * @param key Key 实体
     * @return Key 视图
     */
    public ApiKeyView toView(SysApiKey key) {
        return new ApiKeyView(
                keyId(key),
                key.getName(),
                key.getKeyHint(),
                key.getStatus().code(),
                parseScopes(key.getScopes()),
                toInstant(key.getLastUsedAt()),
                toInstant(key.getActivatedAt()),
                toInstant(key.getCreateTime()),
                toInstant(key.getUpdateTime()));
    }

    /**
     * 创建并立即启用 API Key；明文只在返回值出现一次。
     *
     * @param appId  目标应用
     * @param name   用途名称
     * @param scopes 授权范围（禁止 ADMIN_API）
     * @return 新 Key 与一次性明文
     */
    @Transactional
    public CreatedKey create(long appId, String name, Set<String> scopes) {
        SysApplication app = requireActiveApp(appId);
        if (SystemInitializationService.ADMIN_APP_CODE.equals(app.getAppCode())) {
            throw new BusinessException(40301, "访问被拒绝", HttpStatus.FORBIDDEN);
        }
        String rawKey = apiKeyGenerator.generate();
        SysApiKey entity = new SysApiKey();
        entity.setAppId(appId);
        entity.setName(InputNormalizer.requireText(name, 100));
        entity.setKeyHash(RedisKeys.sha256Hex(rawKey));
        entity.setKeyHint(apiKeyGenerator.hintOf(rawKey));
        entity.setStatus(ApiKeyStatus.ACTIVE);
        entity.setScopes(toScopesJson(normalizeScopes(scopes)));
        entity.setActivatedAt(now());
        entity.setVersion(1L);
        apiKeyMapper.insert(entity);
        auditRecorder.recordSuccess(AuditEventType.CREATE, appId, AuditTargetType.API_KEY, keyId(entity), null,
                Map.of("name", entity.getName(), "keyHint", entity.getKeyHint()));
        return new CreatedKey(entity, rawKey);
    }

    /**
     * 查询单个 Key 元数据。
     *
     * @param appId  应用 ID
     * @param keyId Key 自增 ID
     * @return Key 视图
     */
    public ApiKeyView detail(long appId, String keyId) {
        return toView(requireKeyInApp(appId, keyId));
    }

    /**
     * 编辑 API Key 元数据。授权范围变更后主动清理准入缓存，保证收回范围立即生效。
     * 完整 Key 不参与本操作，也不会在任何响应中返回。
     *
     * @param appId  应用 ID
     * @param keyId  Key ID
     * @param name   新名称
     * @param scopes 新授权范围
     * @return 更新后的脱敏 Key 视图
     */
    @Transactional
    public ApiKeyView update(long appId, String keyId, String name, Set<String> scopes) {
        SysApiKey key = requireKeyInApp(appId, keyId);
        SysApplication app = requireActiveApp(appId);
        if (SystemInitializationService.ADMIN_APP_CODE.equals(app.getAppCode())) {
            throw new BusinessException(40301, "保留管理应用的 API Key 不允许编辑", HttpStatus.FORBIDDEN);
        }
        key.setName(InputNormalizer.requireText(name, 100));
        key.setScopes(toScopesJson(normalizeScopes(scopes)));
        if (apiKeyMapper.updateById(key) == 0) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        // 范围缩减同样需要立即收紧，不能继续沿用 Redis 中的旧准入结果；
        // 清理必须等事务提交后执行，避免并发请求在"缓存已删、事务未提交"
        // 窗口内回源 MySQL 读到旧已提交值并回填 L2。
        runAfterCommit(() -> admissionService.clearCache(key.getKeyHash()));
        auditRecorder.recordSuccess(AuditEventType.UPDATE, appId, AuditTargetType.API_KEY, keyId,
                null, Map.of("name", key.getName(), "scopes", parseScopes(key.getScopes())));
        return toView(key);
    }

    /**
     * 启用或禁用 API Key。禁用先写 Redis 拒绝墓碑以立即收紧；启用时清理
     * 旧缓存，让后续请求按 MySQL 中的启用状态重新回源。
     *
     * @param appId    应用 ID
     * @param keyId Key 自增 ID
     * @param status   目标状态（仅 ACTIVE/DISABLED）
     */
    @Transactional
    public void updateStatus(long appId, String keyId, ApiKeyStatus status) {
        if (status != ApiKeyStatus.ACTIVE && status != ApiKeyStatus.DISABLED) {
            throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
        }
        SysApiKey key = requireKeyInApp(appId, keyId);
        ApiKeyStatus previousStatus = key.getStatus();
        if (previousStatus == status) {
            return;
        }
        if (status == ApiKeyStatus.DISABLED) {
            admissionService.evictByKeyHash(key.getKeyHash());
        }
        key.setStatus(status);
        if (status == ApiKeyStatus.ACTIVE) {
            key.setActivatedAt(now());
        }
        if (apiKeyMapper.updateById(key) == 0) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        if (status == ApiKeyStatus.ACTIVE) {
            // 启用属于安全放宽：同样延后到提交后清理，避免并发回源把旧的
            // DISABLED 状态写入长 TTL 的拒绝墓碑，造成已启用 Key 被误拒。
            runAfterCommit(() -> admissionService.clearCache(key.getKeyHash()));
        }
        auditRecorder.recordSuccess(AuditEventType.STATUS_CHANGED, appId, AuditTargetType.API_KEY, keyId,
                Map.of("status", previousStatus.code()), Map.of("status", status.code()));
    }

    /**
     * 重新生成原记录的完整 Key。旧 Key 先写拒绝墓碑，随后在同一记录中替换指纹，
     * 不会新增一条并存 Key；新明文只在本次响应返回。
     *
     * @param appId    应用 ID
     * @param keyId Key 自增 ID
     * @return 更新后的 Key 与一次性明文
     */
    @Transactional
    public CreatedKey regenerate(long appId, String keyId) {
        SysApiKey key = requireKeyInApp(appId, keyId);
        String oldKeyHash = key.getKeyHash();
        String rawKey = apiKeyGenerator.generate();

        // 安全收紧：先让旧 Key 在缓存层立即失效，再提交新的权威指纹。
        admissionService.evictByKeyHash(oldKeyHash);
        key.setKeyHash(RedisKeys.sha256Hex(rawKey));
        key.setKeyHint(apiKeyGenerator.hintOf(rawKey));
        key.setStatus(ApiKeyStatus.ACTIVE);
        key.setActivatedAt(now());
        if (apiKeyMapper.updateById(key) == 0) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        auditRecorder.recordSuccess(AuditEventType.CREDENTIAL_RESET, appId, AuditTargetType.API_KEY, keyId(key), null,
                Map.of("name", key.getName(), "keyHint", key.getKeyHint()));
        return new CreatedKey(key, rawKey);
    }

    /**
     * 物理删除 API Key；Redis 拒绝墓碑确保旧明文立即失效。
     *
     * @param appId    应用 ID
     * @param keyId Key 自增 ID
     */
    @Transactional
    public void delete(long appId, String keyId) {
        SysApiKey key = requireKeyInApp(appId, keyId);
        admissionService.evictByKeyHash(key.getKeyHash());
        if (apiKeyMapper.deleteById(key.getId()) == 0) {
            throw new BusinessException(40901, "资源状态冲突", HttpStatus.CONFLICT);
        }
        auditRecorder.recordSuccess(AuditEventType.DELETE, appId, AuditTargetType.API_KEY, keyId, null, null);
    }

    /**
     * 校验 scopes：普通应用 Key 只允许 AUTH/INTROSPECT/PERMISSION_CHECK/PERMISSION_SYNC，
     * 去重保序；空集合表示无额外限制之外的默认拒绝（准入仍要求 scope）。
     */
    private Set<String> normalizeScopes(Set<String> scopes) {
        Set<String> normalized = new LinkedHashSet<>();
        if (scopes != null) {
            for (String scope : scopes) {
                String trimmed = scope == null ? "" : scope.trim().toUpperCase(java.util.Locale.ROOT);
                if (trimmed.isEmpty() || ApiKeyScopes.ADMIN_API.equals(trimmed)) {
                    throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
                }
                if (!ApiKeyScopes.ALL.contains(trimmed)) {
                    throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
                }
                normalized.add(trimmed);
            }
        }
        return normalized;
    }

    private String toScopesJson(Set<String> scopes) {
        try {
            return objectMapper.writeValueAsString(scopes.toArray(new String[0]));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("scopes 序列化失败", exception);
        }
    }

    private SysApplication requireActiveApp(long appId) {
        SysApplication app = applicationMapper.selectById(appId);
        if (app == null) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
        // 禁用应用下不允许新建/编辑 Key，与准入层的应用级拒绝保持一致。
        if (app.getStatus() != ApplicationStatus.ACTIVE) {
            throw new BusinessException(40901, "应用已禁用", HttpStatus.CONFLICT);
        }
        return app;
    }

    /**
     * 事务提交后再执行缓存清理；无事务上下文（如单元测试）时立即执行。
     * 提交前清理会产生失效竞态：并发请求在"缓存已删、事务未提交"窗口内
     * 回源 MySQL 读到旧已提交值并回填缓存。
     */
    private void runAfterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    private SysApiKey requireKeyInApp(long appId, String keyId) {
        SysApiKey key;
        try {
            key = apiKeyMapper.selectById(Long.parseLong(keyId));
        } catch (NumberFormatException exception) {
            throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
        }
        if (key == null || !Long.valueOf(appId).equals(key.getAppId())) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
        return key;
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC);
    }

    /**
     * scopes JSON 数组文本解析为有序集合。
     */
    private List<String> parseScopes(String scopesJson) {
        if (scopesJson == null || scopesJson.isBlank()) {
            return List.of();
        }
        try {
            String[] scopes = objectMapper.readValue(scopesJson, String[].class);
            return scopes == null ? List.of() : List.of(scopes);
        } catch (JsonProcessingException exception) {
            log.warn("scopes 解析失败，按空集合处理");
            return List.of();
        }
    }

    private java.time.Instant toInstant(LocalDateTime time) {
        return time == null ? null : time.toInstant(ZoneOffset.UTC);
    }

    /**
     * Key 公开标识的十进制形式。
     *
     * @param key Key 实体
     * @return 数据库自增主键
     */
    public static String keyId(SysApiKey key) {
        return String.valueOf(key.getId());
    }

    /**
     * Key 对外视图：只含元数据与脱敏提示，永不携带指纹或明文。
     *
     * @param id             Key 自增主键
     * @param name           用途名称
     * @param keyHint        脱敏提示
     * @param status         状态数字码
     * @param scopes         授权范围
     * @param lastUsedAt     最近使用时间
     * @param activatedAt    启用时间
     * @param createTime     创建时间
     * @param updateTime     更新时间
     */
    public record ApiKeyView(
            String id,
            String name,
            String keyHint,
            int status,
            List<String> scopes,
            java.time.Instant lastUsedAt,
            java.time.Instant activatedAt,
            java.time.Instant createTime,
            java.time.Instant updateTime
    ) {
    }

    /**
     * 创建或重新生成响应视图：完整明文只允许出现一次。
     *
     * @param id        新 Key 自增主键
     * @param apiKey    完整明文，仅本次响应返回
     * @param keyHint   脱敏提示
     * @param status    新 Key 状态（固定启用）
     * @param createdAt 创建时间
     */
    public record CreatedKeyView(
            String id,
            String apiKey,
            String keyHint,
            int status,
            java.time.Instant createdAt
    ) {
    }

    /**
     * 创建或重新生成结果：实体与仅返回一次的完整明文。
     *
     * @param entity 新 Key 实体（状态 ACTIVE）
     * @param rawKey 完整明文，只允许本次响应返回
     */
    public record CreatedKey(SysApiKey entity, String rawKey) {

        /**
         * 转为一次性响应视图。
         *
         * @return 创建响应视图
         */
        public CreatedKeyView toView() {
            return new CreatedKeyView(
                    keyId(entity),
                    rawKey,
                    entity.getKeyHint(),
                    entity.getStatus().code(),
                    entity.getCreateTime() == null ? null
                            : entity.getCreateTime().toInstant(ZoneOffset.UTC));
        }
    }
}
