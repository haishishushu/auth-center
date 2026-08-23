package io.github.haishishushu.authcenter.business.auth.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.haishishushu.authcenter.business.auth.entity.SysUserSession;
import io.github.haishishushu.authcenter.business.auth.mapper.SysUserSessionMapper;
import io.github.haishishushu.authcenter.business.auth.model.enums.SessionStatus;
import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;

/** 会话缓存与数据库权威状态的一致性测试。 */
@ExtendWith(MockitoExtension.class)
class SessionServiceTest {

    @Mock
    private SysUserSessionMapper sessionMapper;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private ObjectMapper objectMapper;

    @Mock
    private AuthCenterProperties properties;

    @InjectMocks
    private SessionService sessionService;

    @BeforeEach
    void setUpRedisOperations() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    @Test
    void activeCacheMustNotReviveRevokedDatabaseSession() {
        SysUserSession revoked = new SysUserSession();
        revoked.setUserId(7L);
        revoked.setStatus(SessionStatus.REVOKED);
        revoked.setExpiresAt(LocalDateTime.now().plusHours(1));
        when(valueOperations.get(any())).thenReturn("ACTIVE|2099-01-01T00:00:00");
        when(sessionMapper.selectOne(any())).thenReturn(revoked);

        assertThatThrownBy(() -> sessionService.requireActiveSession("00".repeat(16), 7L))
                .isInstanceOf(BusinessException.class);
    }
}
