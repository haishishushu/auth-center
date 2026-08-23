package io.github.haishishushu.authcenter.business.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 登录防爆破限流：Redis 原子脚本执行“用户名维度失败冷却 + 来源地址限流”。
 * 相同 appId + 规范化用户名 HMAC 在 10 分钟内 5 次凭证失败后冷却 15 分钟；
 * 同一来源地址每分钟最多 30 次登录请求。登录成功只清理用户名失败计数。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoginRateLimiter {

    /** 用户名维度失败窗口。 */
    private static final Duration FAIL_WINDOW = Duration.ofMinutes(10);

    /** 触发冷却的失败次数。 */
    private static final int FAIL_THRESHOLD = 5;

    /** 冷却时长。 */
    private static final Duration COOLDOWN = Duration.ofMinutes(15);

    /** 来源地址限流窗口。 */
    private static final Duration ADDR_WINDOW = Duration.ofMinutes(1);

    /** 来源地址窗口内最大请求数。 */
    private static final int ADDR_MAX_REQUESTS = 30;

    /** 原子计数脚本：首次访问设置过期，之后自增并返回当前值。 */
    private static final DefaultRedisScript<Long> INCREMENT_SCRIPT = new DefaultRedisScript<>("""
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            return current
            """, Long.class);

    /** 失败窗口达到阈值时原子切换为独立冷却键。 */
    private static final DefaultRedisScript<Long> RECORD_FAILURE_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[2]) == 1 then
                return tonumber(ARGV[2])
            end
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            if current >= tonumber(ARGV[2]) then
                redis.call('SET', KEYS[2], '1', 'PX', ARGV[3])
                redis.call('DEL', KEYS[1])
            end
            return current
            """, Long.class);

    /** 进程内 HMAC 密钥：限流键脱敏用，重启丢失仅影响计数连续性，不影响安全语义。 */
    private final byte[] hmacKey = randomKey();

    private final StringRedisTemplate redisTemplate;

    /**
     * 登录前置检查：命中冷却或来源限流时抛出 429/42901。
     *
     * @param appId      调用应用 ID
     * @param username   规范化用户名
     * @param sourceAddr 来源地址
     */
    public void tryAcquire(long appId, String username, String sourceAddr) {
        try {
            Long addrCount = redisTemplate.execute(INCREMENT_SCRIPT,
                    java.util.List.of(addrKey(sourceAddr)),
                    String.valueOf(ADDR_WINDOW.toMillis()));
            if (addrCount != null && addrCount > ADDR_MAX_REQUESTS) {
                throw rateLimited();
            }
            if (Boolean.TRUE.equals(redisTemplate.hasKey(cooldownKey(appId, username)))) {
                throw rateLimited();
            }
        } catch (org.springframework.dao.DataAccessException exception) {
            // Redis 故障时按保守策略放行计数检查，登录本身仍需密码校验；
            // 完整 fail-close 由会话验证层保证。
            log.warn("Redis 不可用，登录限流计数暂时跳过");
        }
    }

    /**
     * 登录失败：递增 10 分钟窗口内的失败计数，达到阈值后启动完整 15 分钟冷却。
     *
     * @param appId    调用应用 ID
     * @param username 规范化用户名
     */
    public void recordFailure(long appId, String username) {
        try {
            Long count = redisTemplate.execute(RECORD_FAILURE_SCRIPT,
                    java.util.List.of(failKey(appId, username), cooldownKey(appId, username)),
                    String.valueOf(FAIL_WINDOW.toMillis()),
                    String.valueOf(FAIL_THRESHOLD),
                    String.valueOf(COOLDOWN.toMillis()));
            if (count != null && count == FAIL_THRESHOLD) {
                log.warn("Login failure threshold reached, cooldown applied, appId={}", appId);
            }
        } catch (org.springframework.dao.DataAccessException exception) {
            log.warn("Redis 不可用，失败计数未记录");
        }
    }

    /**
     * 登录成功：只清理用户名维度失败计数，不清理来源地址限流。
     *
     * @param appId    调用应用 ID
     * @param username 规范化用户名
     */
    public void recordSuccess(long appId, String username) {
        try {
            redisTemplate.delete(failKey(appId, username));
        } catch (org.springframework.dao.DataAccessException exception) {
            log.warn("Redis 不可用，失败计数清理跳过");
        }
    }

    private String failKey(long appId, String username) {
        return "auth:login-fail:" + appId + ":" + hmac(username);
    }

    private String cooldownKey(long appId, String username) {
        return "auth:login-cooldown:" + appId + ":" + hmac(username);
    }

    private String addrKey(String sourceAddr) {
        return "auth:login-addr:" + sourceAddr;
    }

    /**
     * 用户名 HMAC-SHA-256 脱敏，避免明文用户名进入 Redis 键。
     */
    private String hmac(String username) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacKey, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(username.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC 计算失败", exception);
        }
    }

    private static byte[] randomKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return key;
    }

    private BusinessException rateLimited() {
        return new BusinessException(42901, "请求频率超过限制",
                org.springframework.http.HttpStatus.TOO_MANY_REQUESTS);
    }
}
