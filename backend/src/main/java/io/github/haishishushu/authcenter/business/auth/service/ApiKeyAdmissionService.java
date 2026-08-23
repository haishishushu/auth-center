package io.github.haishishushu.authcenter.business.auth.service;

import java.time.Duration;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;

import io.github.haishishushu.authcenter.business.auth.entity.SysApiKey;
import io.github.haishishushu.authcenter.business.auth.mapper.SysApiKeyMapper;
import io.github.haishishushu.authcenter.business.auth.model.ApiKeyAdmission;
import io.github.haishishushu.authcenter.business.rbac.entity.SysApplication;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysApplicationMapper;
import io.github.haishishushu.authcenter.business.auth.model.enums.ApiKeyStatus;
import io.github.haishishushu.authcenter.business.support.cache.RedisKeys;
import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * API Key 三级准入：外形校验（不访问存储）→ 每请求一次 SHA-256 →
 * L1 Caffeine（TTL 3 秒、容量上限、天然 single-flight）→ L2 Redis
 * （正向 5 分钟 ±10% 抖动、负缓存 10 秒、禁用/物理删除墓碑 24 小时、
 * 应用级 auth:app-deny 标记）→ L3 MySQL 按 key_hash 唯一索引回源并回填。
 * Redis 故障按 fail-close 处理；任何拒绝统一返回 401，不暴露具体原因。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApiKeyAdmissionService {

    /** L2 缓存正向值前缀。 */
    private static final String POSITIVE_PREFIX = "A";

    /** L2 禁用/物理删除拒绝墓碑值。 */
    static final String DENY_TOMBSTONE = "DENY";

    /** L2 不存在 Key 的负缓存值。 */
    static final String NEGATIVE_VALUE = "NOT_FOUND";

    private final ApiKeyGenerator apiKeyGenerator;
    private final SysApiKeyMapper apiKeyMapper;
    private final SysApplicationMapper applicationMapper;
    private final StringRedisTemplate redisTemplate;
    private final AuthCenterProperties properties;

    /** L1 进程内缓存：缓存字符串协议值与 L2 一致，miss 时合并并发回源。 */
    private final LoadingCache<String, String> l1Cache = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofSeconds(3))
            .build(this::loadThroughL2AndDatabase);

    /**
     * 执行准入；Key、所属应用与状态全部通过才返回可信上下文。
     *
     * @param rawKey 请求头中的完整 API Key
     * @return 可信应用身份
     */
    public ApiKeyAdmission admit(String rawKey) {
        if (!apiKeyGenerator.isWellFormed(rawKey)) {
            throw denied();
        }
        String keyHash = RedisKeys.sha256Hex(rawKey);
        String cached = l1Cache.get(keyHash);
        if (cached == null) {
            throw denied();
        }
        if (DENY_TOMBSTONE.equals(cached) || NEGATIVE_VALUE.equals(cached)) {
            throw denied();
        }
        ApiKeyAdmission admission = parsePositive(keyHash, cached);
        if (admission == null) {
            throw denied();
        }
        // Key 缓存命中后仍需检查应用级拒绝标记（应用禁用独立缓存，避免遍历改写全部 Key）。
        if (isAppDenied(admission.appId())) {
            throw denied();
        }
        return admission;
    }

    /**
     * 管理端禁用或物理删除 Key 时失效准入缓存：先写 Redis 拒绝墓碑，再清 L1。
     *
     * @param keyHash Key 指纹
     */
    public void evictByKeyHash(String keyHash) {
        try {
            redisTemplate.opsForValue().set(RedisKeys.apiKey(keyHash), DENY_TOMBSTONE,
                    properties.getApiKey().getTombstoneTtl());
        } catch (RedisConnectionFailureException exception) {
            log.error("Redis 不可用，安全收紧操作按 fail-close 拒绝完成（keyHash 缓存未写入）");
            throw new BusinessException(50000, "系统内部错误",
                    org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR);
        }
        l1Cache.invalidate(keyHash);
    }

    /**
     * 管理端启用 Key 后清理准入缓存：删除 Redis 记录并失效 L1，
     * 下次请求按 MySQL 权威状态回源重建（安全放宽操作，先提交 MySQL 再调用）。
     *
     * @param keyHash Key 指纹
     */
    public void clearCache(String keyHash) {
        try {
            redisTemplate.delete(RedisKeys.apiKey(keyHash));
        } catch (RedisConnectionFailureException exception) {
            log.warn("Redis 不可用，启用后的缓存清理跳过；缓存到期后按数据库回源");
        }
        l1Cache.invalidate(keyHash);
    }

    /**
     * 管理端禁用应用时写入应用级拒绝标记；重新启用时删除。
     *
     * @param appId      应用 ID
     * @param denyPolicy true 写入拒绝标记，false 删除
     */
    public void setAppDeny(long appId, boolean denyPolicy) {
        try {
            if (denyPolicy) {
                // 带有限 TTL：若禁用应用的事务最终回滚，拒绝标记最迟随 TTL
                // 过期自愈，避免数据库仍为 ACTIVE 而 Redis 拒绝标记永久残留。
                redisTemplate.opsForValue().set(RedisKeys.appDeny(appId), "DENY",
                        properties.getApiKey().getTombstoneTtl());
            } else {
                redisTemplate.delete(RedisKeys.appDeny(appId));
            }
        } catch (RedisConnectionFailureException exception) {
            log.error("Redis 不可用，应用级拒绝标记写入失败");
            throw new BusinessException(50000, "系统内部错误",
                    org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * 查询应用级拒绝标记；Redis 故障按 fail-close 拒绝。
     */
    private boolean isAppDenied(long appId) {
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(RedisKeys.appDeny(appId)));
        } catch (RedisConnectionFailureException exception) {
            log.warn("Redis 不可用，API Key 准入按 fail-close 拒绝");
            throw denied();
        }
    }

    /**
     * L2 与 MySQL 串联回源：L1 未命中路径；同一 keyHash 的并发请求由
     * Caffeine 合并为一次加载，避免并发穿透数据库。
     */
    private String loadThroughL2AndDatabase(String keyHash) {
        String cacheKey = RedisKeys.apiKey(keyHash);
        String l2Value;
        try {
            l2Value = redisTemplate.opsForValue().get(cacheKey);
        } catch (DataAccessException exception) {
            log.warn("Redis 不可用，API Key 准入回源 MySQL");
            return loadFromDatabase(keyHash, null);
        }
        if (l2Value != null) {
            return l2Value;
        }
        return loadFromDatabase(keyHash, cacheKey);
    }

    /**
     * L3 MySQL 回源并依次回填 L2 与 L1（由 Caffeine 写入）。
     */
    private String loadFromDatabase(String keyHash, String cacheKey) {
        SysApiKey key = apiKeyMapper.selectOne(Wrappers.<SysApiKey>lambdaQuery()
                .eq(SysApiKey::getKeyHash, keyHash));
        if (key == null) {
            writeL2(cacheKey, NEGATIVE_VALUE, properties.getApiKey().getNegativeTtl());
            return NEGATIVE_VALUE;
        }
        SysApplication app = applicationMapper.selectById(key.getAppId());
        boolean usable = key.getStatus() == ApiKeyStatus.ACTIVE
                && app != null
                && app.getStatus() == io.github.haishishushu.authcenter.business.rbac.model.enums.ApplicationStatus.ACTIVE;
        if (!usable) {
            writeL2(cacheKey, DENY_TOMBSTONE, properties.getApiKey().getTombstoneTtl());
            return DENY_TOMBSTONE;
        }
        String positive = positiveValue(key, app);
        writeL2(cacheKey, positive, jitteredL2Ttl());
        return positive;
    }

    /**
     * 写 L2；写失败不影响本次回源结果，仅记录告警。
     */
    private void writeL2(String cacheKey, String value, Duration ttl) {
        if (cacheKey == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(cacheKey, value, ttl);
        } catch (DataAccessException exception) {
            log.warn("Redis 写入失败，缓存回填跳过：{}", exception.getMessage());
        }
    }

    /**
     * L2 正向 TTL 基础值上叠加正负 10% 随机抖动，避免大量 Key 同时失效。
     */
    private Duration jitteredL2Ttl() {
        long baseMillis = properties.getApiKey().getL2Ttl().toMillis();
        long jitter = Math.round(baseMillis * 0.1);
        long actual = baseMillis + ThreadLocalRandom.current().nextLong(-jitter, jitter + 1);
        return Duration.ofMillis(Math.max(actual, 1000));
    }

    /**
     * 组装 L2/L1 正向缓存值：A|keyId|appId|appCode|appStatus|scopes。
     */
    private String positiveValue(SysApiKey key, SysApplication app) {
        return String.join("|",
                POSITIVE_PREFIX,
                String.valueOf(key.getId()),
                String.valueOf(key.getAppId()),
                app.getAppCode(),
                String.valueOf(app.getStatus().code()),
                parseScopes(key.getScopes()));
    }

    /**
     * 解析正向缓存值为可信上下文；格式异常按拒绝处理。
     */
    private ApiKeyAdmission parsePositive(String keyHash, String value) {
        String[] parts = value.split("\\|");
        if (parts.length < 6 || !POSITIVE_PREFIX.equals(parts[0])) {
            log.warn("API Key 缓存值格式异常，keyHash={}", keyHash);
            return null;
        }
        try {
            return new ApiKeyAdmission(
                    parts[1],
                    Long.parseLong(parts[2]),
                    parts[3],
                    Integer.parseInt(parts[4]),
                    Set.of(parts[5].split(",")));
        } catch (RuntimeException exception) {
            return null;
        }
    }

    /**
     * scopes JSON 数组文本解析为逗号分隔值；空 scopes 返回空串。
     */
    private String parseScopes(String scopesJson) {
        if (scopesJson == null || scopesJson.isBlank()) {
            return "";
        }
        return Arrays.stream(scopesJson.replace("[", "").replace("]", "").replace("\"", "").split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.joining(","));
    }

    private BusinessException denied() {
        return new BusinessException(40101, "凭证无效",
                org.springframework.http.HttpStatus.UNAUTHORIZED);
    }
}
