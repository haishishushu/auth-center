package io.github.haishishushu.authcenter.business.auth.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * CSRF Token 服务：Token 为 256 bit 随机值，存入 Redis 并通过可读
 * XSRF-TOKEN Cookie 下发；状态变更请求必须通过 X-XSRF-TOKEN 请求头
 * 回传且与服务端记录一致（双提交 + 服务端存在性校验）。
 * 登录成功、令牌刷新与权限提升后调用 rotate 使旧 Token 立即失效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CsrfTokenService {

    /** CSRF Token 缓存键前缀。 */
    private static final String KEY_PREFIX = "auth:csrf:";

    /** Token 字节数（256 bit）。 */
    private static final int TOKEN_BYTES = 32;

    private final StringRedisTemplate redisTemplate;
    private final AuthCenterProperties properties;
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * 签发新 CSRF Token（匿名会话在登录页加载时获取）。
     *
     * @return 新 Token
     */
    public String issue() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);
        try {
            redisTemplate.opsForValue().set(KEY_PREFIX + token, "1", csrfTtl());
        } catch (org.springframework.dao.DataAccessException exception) {
            log.warn("Redis 不可用，CSRF Token 写入失败");
        }
        return token;
    }

    /**
     * 校验请求头携带的 CSRF Token 是否有效。
     *
     * @param token 请求头 X-XSRF-TOKEN 的值
     * @return 有效返回 true
     */
    public boolean isValid(String token) {
        if (token == null || token.isBlank() || !token.matches("[0-9a-f]{64}")) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(KEY_PREFIX + token));
        } catch (org.springframework.dao.DataAccessException exception) {
            // Redis 故障时 CSRF 校验按失败处理，避免绕过防护。
            log.warn("Redis 不可用，CSRF 校验按失败处理");
            return false;
        }
    }

    /**
     * 轮换 Token：作废旧值并返回新值；登录、刷新与权限提升后必须调用。
     *
     * @param oldToken 旧 Token（可空）
     * @return 新 Token
     */
    public String rotate(String oldToken) {
        if (oldToken != null && !oldToken.isBlank()) {
            try {
                redisTemplate.delete(KEY_PREFIX + oldToken);
            } catch (org.springframework.dao.DataAccessException exception) {
                log.warn("Redis 不可用，旧 CSRF Token 未删除");
            }
        }
        return issue();
    }

    private Duration csrfTtl() {
        return properties.getBff().getCsrfTtl();
    }
}
