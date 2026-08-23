package io.github.haishishushu.authcenter.business.auth.service;

import java.util.HexFormat;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;

import io.github.haishishushu.authcenter.business.auth.entity.SysRefreshToken;
import io.github.haishishushu.authcenter.business.auth.mapper.SysRefreshTokenMapper;
import io.github.haishishushu.authcenter.business.auth.model.enums.RefreshTokenStatus;
import io.github.haishishushu.authcenter.business.auth.model.enums.SessionStatus;
import lombok.RequiredArgsConstructor;

/**
 * 刷新令牌重放处置服务。独立 Bean 使用新事务提交安全收紧状态，确保调用方
 * 随后抛出 401 时不会回滚会话泄漏标记和刷新令牌撤销结果。
 */
@Service
@RequiredArgsConstructor
public class RefreshTokenCompromiseService {

    private final SysRefreshTokenMapper refreshTokenMapper;
    private final SessionService sessionService;

    /**
     * 将会话标记为泄漏并撤销全部仍有效的刷新令牌。
     *
     * @param sidHex 会话 ID 十六进制
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void compromise(String sidHex) {
        sessionService.revokeSession(sidHex, SessionStatus.COMPROMISED);
        refreshTokenMapper.update(null, Wrappers.<SysRefreshToken>lambdaUpdate()
                .eq(SysRefreshToken::getSid, HexFormat.of().parseHex(sidHex))
                .eq(SysRefreshToken::getStatus, RefreshTokenStatus.ACTIVE)
                .set(SysRefreshToken::getStatus, RefreshTokenStatus.REVOKED));
    }
}
