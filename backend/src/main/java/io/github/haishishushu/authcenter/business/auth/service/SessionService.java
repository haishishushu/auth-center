package io.github.haishishushu.authcenter.business.auth.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;

import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;

import io.github.haishishushu.authcenter.business.auth.entity.SysUserSession;
import io.github.haishishushu.authcenter.business.auth.mapper.SysUserSessionMapper;
import io.github.haishishushu.authcenter.business.auth.model.enums.SessionStatus;
import io.github.haishishushu.authcenter.business.support.cache.RedisKeys;
import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.util.UuidCodec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 会话服务：MySQL 保存权威状态，Redis 缓存 ACTIVE 状态与拒绝墓碑。
 * 安全收紧（撤销）先提交 MySQL，再写 Redis 拒绝墓碑；Redis 不可用时
 * 会话验证按 fail-close 处理，恢复后缓存缺失可从 MySQL 回源。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionService {

    /** ACTIVE 会话缓存 TTL 上限，不得超过会话绝对有效期。 */
    private static final Duration ACTIVE_CACHE_TTL = Duration.ofSeconds(30);

    private final SysUserSessionMapper sessionMapper;
    private final StringRedisTemplate redisTemplate;
    private final AuthCenterProperties properties;

    /**
     * 登录成功后创建会话；7 天绝对有效期由登录时刻确定，刷新不得延长。
     *
     * @param userId 用户 ID
     * @param appId  登录应用 ID
     * @return 会话 sid 十六进制
     */
    public String createSession(long userId, long appId) {
        SysUserSession session = new SysUserSession();
        byte[] sid = UuidCodec.randomBytes();
        session.setSid(sid);
        session.setUserId(userId);
        session.setAppId(appId);
        session.setStatus(SessionStatus.ACTIVE);
        LocalDateTime expiresAt = LocalDateTime.ofInstant(
                java.time.Instant.now().plus(properties.getJwt().getSessionAbsoluteTtl()), ZoneOffset.UTC);
        session.setExpiresAt(expiresAt);
        sessionMapper.insert(session);

        String sidHex = HexFormat.of().formatHex(sid);
        cacheActive(sidHex, expiresAt);
        return sidHex;
    }

    /**
     * 第二层会话验证：会话必须存在、状态 ACTIVE 且未超过绝对有效期；
     * 缓存缺失按 MySQL 权威状态回源。Redis 故障按 fail-close 拒绝。
     *
     * @param sidHex 会话 ID 十六进制
     * @param userId 已验签 JWT sub
     * @return 通过验证的会话实体
     */
    public SysUserSession requireActiveSession(String sidHex, long userId) {
        String cacheKey = RedisKeys.session(sidHex);
        String cached;
        try {
            cached = redisTemplate.opsForValue().get(cacheKey);
        } catch (RedisConnectionFailureException exception) {
            log.warn("Redis 不可用，会话验证按 fail-close 拒绝");
            throw sessionInvalid();
        }
        if (cached != null) {
            if (SessionStatus.ACTIVE.name().equals(cached.split("\\|")[0])) {
                return verifyFromDatabase(sidHex, userId);
            }
            throw sessionInvalid();
        }
        return verifyFromDatabaseAndRefill(sidHex, userId);
    }

    /**
     * 撤销会话：先提交 MySQL 权威状态，再写 Redis 拒绝墓碑保留至绝对有效期；
     * 重复撤销保持幂等。
     *
     * @param sidHex 会话 ID 十六进制
     * @param status 目标终态（REVOKED 或 COMPROMISED）
     */
    public void revokeSession(String sidHex, SessionStatus status) {
        byte[] sid = HexFormat.of().parseHex(sidHex);
        SysUserSession session = sessionMapper.selectOne(Wrappers.<SysUserSession>lambdaQuery()
                .eq(SysUserSession::getSid, sid));
        if (session == null || session.getStatus() != SessionStatus.ACTIVE) {
            writeDenyTombstone(sidHex, session);
            return;
        }
        session.setStatus(status);
        session.setRevokedAt(LocalDateTime.ofInstant(java.time.Instant.now(), ZoneOffset.UTC));
        sessionMapper.updateById(session);
        writeDenyTombstone(sidHex, session);
    }

    /**
     * 撤销某用户全部 ACTIVE 会话（改密、禁用、删除用户时调用）。
     * 批量路径：一条 UPDATE 完成权威状态变更，墓碑按已加载实体逐个写入，
     * 避免逐条 selectOne + updateById 的 N+1 放大。
     *
     * @param userId 用户 ID
     */
    public void revokeAllForUser(long userId) {
        revokeAllBy(Wrappers.<SysUserSession>lambdaQuery()
                .eq(SysUserSession::getUserId, userId)
                .eq(SysUserSession::getStatus, SessionStatus.ACTIVE),
                Wrappers.<SysUserSession>lambdaUpdate()
                        .eq(SysUserSession::getUserId, userId)
                        .eq(SysUserSession::getStatus, SessionStatus.ACTIVE));
    }

    /**
     * 撤销某应用全部 ACTIVE 会话（禁用应用时调用），实现方式同 {@link #revokeAllForUser}。
     *
     * @param appId 应用 ID
     */
    public void revokeAllForApp(long appId) {
        revokeAllBy(Wrappers.<SysUserSession>lambdaQuery()
                        .eq(SysUserSession::getAppId, appId)
                        .eq(SysUserSession::getStatus, SessionStatus.ACTIVE),
                Wrappers.<SysUserSession>lambdaUpdate()
                        .eq(SysUserSession::getAppId, appId)
                        .eq(SysUserSession::getStatus, SessionStatus.ACTIVE));
    }

    /**
     * 批量撤销通用实现：先查出 ACTIVE 会话（供墓碑取绝对有效期），再一条
     * UPDATE 全部置为 REVOKED，最后基于内存快照逐个写 Redis 拒绝墓碑。
     */
    private void revokeAllBy(com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SysUserSession> query,
                             com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SysUserSession> update) {
        java.util.List<SysUserSession> sessions = sessionMapper.selectList(query);
        if (sessions.isEmpty()) {
            return;
        }
        LocalDateTime revokedAt = LocalDateTime.ofInstant(java.time.Instant.now(), ZoneOffset.UTC);
        sessionMapper.update(null, update
                .set(SysUserSession::getStatus, SessionStatus.REVOKED)
                .set(SysUserSession::getRevokedAt, revokedAt));
        for (SysUserSession session : sessions) {
            // 墓碑只依赖终态与绝对有效期，直接更新内存快照即可，无需回查数据库。
            session.setStatus(SessionStatus.REVOKED);
            session.setRevokedAt(revokedAt);
            writeDenyTombstone(HexFormat.of().formatHex(session.getSid()), session);
        }
    }

    /**
     * 缓存 ACTIVE 标记（status|expiresAt），TTL 不超过绝对有效期。
     */
    private void cacheActive(String sidHex, LocalDateTime expiresAt) {
        try {
            Duration ttl = Duration.between(java.time.Instant.now(),
                    expiresAt.toInstant(ZoneOffset.UTC));
            Duration capped = ttl.compareTo(ACTIVE_CACHE_TTL) < 0 ? ttl : ACTIVE_CACHE_TTL;
            if (capped.isNegative() || capped.isZero()) {
                return;
            }
            redisTemplate.opsForValue().set(RedisKeys.session(sidHex),
                    SessionStatus.ACTIVE.name() + "|" + expiresAt, capped);
        } catch (RedisConnectionFailureException exception) {
            log.warn("Redis 不可用，跳过会话缓存写入，验证将回源 MySQL");
        }
    }

    /**
     * 按数据库权威状态校验并回填缓存。
     */
    private SysUserSession verifyFromDatabaseAndRefill(String sidHex, long userId) {
        SysUserSession session = verifyFromDatabase(sidHex, userId);
        cacheActive(sidHex, session.getExpiresAt());
        return session;
    }

    /**
     * 读取并校验 MySQL 权威状态，缓存命中也不能跳过终态与绝对过期校验。
     */
    private SysUserSession verifyFromDatabase(String sidHex, long userId) {
        SysUserSession session = loadFromDatabase(sidHex, userId);
        boolean active = session.getStatus() == SessionStatus.ACTIVE
                && session.getExpiresAt() != null
                && session.getExpiresAt().toInstant(ZoneOffset.UTC).isAfter(java.time.Instant.now());
        if (!active) {
            throw sessionInvalid();
        }
        return session;
    }

    /**
     * 从数据库定位会话并校验归属用户；不存在或归属不符统一按无效处理。
     * 主键属性名为 sid，必须用 lambda 条件查询而不是 selectById。
     */
    private SysUserSession loadFromDatabase(String sidHex, long userId) {
        SysUserSession session = sessionMapper.selectOne(Wrappers.<SysUserSession>lambdaQuery()
                .eq(SysUserSession::getSid, HexFormat.of().parseHex(sidHex)));
        if (session == null || !Long.valueOf(userId).equals(session.getUserId())) {
            throw sessionInvalid();
        }
        return session;
    }

    /**
     * 写入终态拒绝墓碑，保留至会话绝对有效期，避免撤销会话因缓存过期复活。
     */
    private void writeDenyTombstone(String sidHex, SysUserSession session) {
        try {
            if (session == null || session.getExpiresAt() == null) {
                redisTemplate.delete(RedisKeys.session(sidHex));
                return;
            }
            Duration ttl = Duration.between(java.time.Instant.now(),
                    session.getExpiresAt().toInstant(ZoneOffset.UTC));
            if (ttl.isNegative() || ttl.isZero()) {
                redisTemplate.delete(RedisKeys.session(sidHex));
                return;
            }
            redisTemplate.opsForValue().set(RedisKeys.session(sidHex),
                    (session.getStatus() == null ? SessionStatus.REVOKED : session.getStatus()).name()
                            + "|" + session.getExpiresAt(), ttl);
        } catch (RedisConnectionFailureException exception) {
            log.warn("Redis 不可用，拒绝墓碑写入失败；MySQL 权威状态已更新，缓存恢复后按数据库回源");
        }
    }

    private BusinessException sessionInvalid() {
        return new BusinessException(40102, "Token 无效或过期",
                org.springframework.http.HttpStatus.UNAUTHORIZED);
    }
}
