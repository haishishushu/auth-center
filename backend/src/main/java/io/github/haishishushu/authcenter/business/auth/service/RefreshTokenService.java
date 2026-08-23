package io.github.haishishushu.authcenter.business.auth.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;

import io.github.haishishushu.authcenter.business.auth.entity.SysRefreshToken;
import io.github.haishishushu.authcenter.business.auth.mapper.SysRefreshTokenMapper;
import io.github.haishishushu.authcenter.business.auth.model.enums.RefreshTokenStatus;
import io.github.haishishushu.authcenter.business.support.cache.RedisKeys;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 刷新令牌服务：数据库只保存 SHA-256 指纹与会话关联。轮换先由认证服务签好
 * 新令牌，再在同一事务内完成“旧令牌乐观状态更新 + 新令牌落库 + 关联回填”，
 * 同一令牌只能成功使用一次；收到 USED/REVOKED 令牌视为疑似泄漏，
 * 立即把会话标记为 COMPROMISED 并撤销该会话全部刷新令牌。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private final SysRefreshTokenMapper refreshTokenMapper;
    private final RefreshTokenCompromiseService compromiseService;

    /**
     * 登录成功后落库一条 ACTIVE 刷新令牌。
     *
     * @param sidHex   所属会话
     * @param rawToken 完整刷新令牌（只取指纹，不保存明文）
     * @param expiresAt 过期时间（不晚于会话绝对有效期）
     * @return 刷新令牌数据库主键
     */
    public String storeActive(String sidHex, String rawToken, Instant expiresAt) {
        SysRefreshToken token = new SysRefreshToken();
        token.setSid(HexFormat.of().parseHex(sidHex));
        token.setTokenHash(RedisKeys.sha256Hex(rawToken));
        token.setStatus(RefreshTokenStatus.ACTIVE);
        token.setExpiresAt(LocalDateTime.ofInstant(expiresAt, ZoneOffset.UTC));
        refreshTokenMapper.insert(token);
        return String.valueOf(token.getId());
    }

    /**
     * 轮换：乐观更新旧令牌为 USED，成功者同时落库新令牌并回填 replaced_by；
     * 并发只有赢家成功。旧令牌已 USED/REVOKED 时按重放处理：会话改 COMPROMISED
     * 并撤销该会话全部刷新令牌。
     *
     * @param sidHex       已验证的会话
     * @param currentToken 当前完整刷新令牌（旧令牌）
     * @param newRawToken  已签好的新刷新令牌
     * @param newExpiresAt 新令牌过期时间（不晚于会话绝对有效期）
     * @return 新刷新令牌数据库主键
     */
    @Transactional
    public String rotate(String sidHex, String currentToken, String newRawToken, Instant newExpiresAt) {
        String currentHash = RedisKeys.sha256Hex(currentToken);
        SysRefreshToken current = refreshTokenMapper.selectOne(Wrappers.<SysRefreshToken>lambdaQuery()
                .eq(SysRefreshToken::getTokenHash, currentHash));
        if (current == null) {
            throw invalid();
        }

        if (current.getStatus() == RefreshTokenStatus.ACTIVE) {
            int updated = refreshTokenMapper.update(null, Wrappers.<SysRefreshToken>lambdaUpdate()
                    .eq(SysRefreshToken::getId, current.getId())
                    .eq(SysRefreshToken::getStatus, RefreshTokenStatus.ACTIVE)
                    .set(SysRefreshToken::getStatus, RefreshTokenStatus.USED)
                    .set(SysRefreshToken::getUsedAt, LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC)));
            if (updated == 1) {
                SysRefreshToken replacement = new SysRefreshToken();
                replacement.setSid(HexFormat.of().parseHex(sidHex));
                replacement.setTokenHash(RedisKeys.sha256Hex(newRawToken));
                replacement.setStatus(RefreshTokenStatus.ACTIVE);
                replacement.setExpiresAt(LocalDateTime.ofInstant(newExpiresAt, ZoneOffset.UTC));
                refreshTokenMapper.insert(replacement);

                refreshTokenMapper.update(null, Wrappers.<SysRefreshToken>lambdaUpdate()
                        .eq(SysRefreshToken::getId, current.getId())
                        .set(SysRefreshToken::getReplacedById, replacement.getId()));
                return String.valueOf(replacement.getId());
            }
            // 并发竞争中失败：按重放路径处理。
            current = refreshTokenMapper.selectById(current.getId());
        }

        if (current != null && (current.getStatus() == RefreshTokenStatus.USED
                || current.getStatus() == RefreshTokenStatus.REVOKED)) {
            log.warn("Detected refresh token replay, marking session compromised, sid={}", sidHex);
            compromiseService.compromise(sidHex);
        }
        throw invalid();
    }

    /**
     * 撤销某会话全部仍有效的刷新令牌（登出、改密、泄漏处理时调用）。
     *
     * @param sidHex 会话 ID 十六进制
     */
    public void revokeAllForSession(String sidHex) {
        refreshTokenMapper.update(null, Wrappers.<SysRefreshToken>lambdaUpdate()
                .eq(SysRefreshToken::getSid, HexFormat.of().parseHex(sidHex))
                .eq(SysRefreshToken::getStatus, RefreshTokenStatus.ACTIVE)
                .set(SysRefreshToken::getStatus, RefreshTokenStatus.REVOKED));
    }

    private BusinessException invalid() {
        return new BusinessException(40102, "Token 无效或过期",
                org.springframework.http.HttpStatus.UNAUTHORIZED);
    }
}
