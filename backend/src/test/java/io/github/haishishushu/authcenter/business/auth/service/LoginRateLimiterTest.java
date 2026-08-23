package io.github.haishishushu.authcenter.business.auth.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

/** 登录失败窗口与冷却时间参数测试。 */
@ExtendWith(MockitoExtension.class)
class LoginRateLimiterTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @InjectMocks
    private LoginRateLimiter rateLimiter;

    @Test
    void failureCounterUsesTenMinuteWindowAndFullFifteenMinuteCooldown() {
        rateLimiter.recordFailure(9L, "admin");

        verify(redisTemplate).execute(any(), anyList(),
                eq("600000"), eq("5"), eq("900000"));
    }
}
