package io.github.haishishushu.authcenter.business.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.nimbusds.jose.jwk.RSAKey;

import io.github.haishishushu.authcenter.business.auth.model.VerifiedAccessToken;
import io.github.haishishushu.authcenter.business.auth.model.VerifiedRefreshToken;
import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.secret.SecretFileSupport;

/**
 * JWT 密钥管理与双 Token 签发/验签测试：密钥生成后重启复用、
 * 双 Token 往返一致、token_use 混用与 aud 不匹配拒绝。
 */
class JwtTokenServiceTest {

    @TempDir
    Path tempDir;

    private JwtKeyManager keyManager;
    private JwtTokenService tokenService;
    private String activeKid;

    @BeforeEach
    void setUp() {
        AuthCenterProperties properties = new AuthCenterProperties();
        properties.getSecrets().setJwtKeyDir(tempDir.resolve("jwt").toString());
        properties.getSecrets().setJwtKeyPasswordFile(tempDir.resolve("jwt-key-password").toString());
        keyManager = new JwtKeyManager(properties, new SecretFileSupport());
        Map<String, RSAKey> keys = keyManager.loadOrInitialize();
        activeKid = keys.keySet().iterator().next();
        tokenService = new JwtTokenService(keyManager, properties);
    }

    @AfterEach
    void cleanUp() throws IOException {
        // TempDir 由 JUnit 清理；此处仅确保没有遗留句柄。
        Files.deleteIfExists(tempDir.resolve("jwt-key-password"));
    }

    @Test
    void keyMaterialPersistsAndReloads() {
        Map<String, RSAKey> firstLoad = keyManager.loadOrInitialize();
        assertThat(firstLoad).containsKey(activeKid);
        // 模拟重启：重新加载同一目录应得到相同 kid 集合。
        assertThat(keyManager.loadOrInitialize().keySet()).containsExactlyInAnyOrderElementsOf(firstLoad.keySet());
    }

    @Test
    void accessRoundTripKeepsClaims() {
        Instant now = Instant.now();
        String token = tokenService.issueAccessToken(activeKid, 42L, "ORDER_CENTER",
                "ab".repeat(16), now);
        VerifiedAccessToken verified = tokenService.verifyAccessToken(token, "ORDER_CENTER");
        assertThat(verified.sub()).isEqualTo("42");
        assertThat(verified.aud()).isEqualTo("ORDER_CENTER");
        assertThat(verified.sid()).isEqualTo("ab".repeat(16));
    }

    @Test
    void refreshRoundTripKeepsClaims() {
        Instant now = Instant.now();
        String token = tokenService.issueRefreshToken(activeKid, 42L, "ORDER_CENTER",
                "cd".repeat(16), now, now.plusSeconds(3600));
        VerifiedRefreshToken verified = tokenService.verifyRefreshToken(token, "ORDER_CENTER");
        assertThat(verified.sub()).isEqualTo("42");
        assertThat(verified.sid()).isEqualTo("cd".repeat(16));
        assertThat(verified.jti()).isNotBlank();
    }

    @Test
    void tokenUseMixingIsRejected() {
        Instant now = Instant.now();
        String refresh = tokenService.issueRefreshToken(activeKid, 42L, "ORDER_CENTER",
                "ef".repeat(16), now, now.plusSeconds(3600));
        // 刷新令牌不能当访问令牌使用。
        assertThatThrownBy(() -> tokenService.verifyAccessToken(refresh, "ORDER_CENTER"))
                .isInstanceOf(BusinessException.class);
        String access = tokenService.issueAccessToken(activeKid, 42L, "ORDER_CENTER",
                "ef".repeat(16), now);
        assertThatThrownBy(() -> tokenService.verifyRefreshToken(access, "ORDER_CENTER"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void audienceMismatchIsRejected() {
        Instant now = Instant.now();
        String token = tokenService.issueAccessToken(activeKid, 42L, "ORDER_CENTER",
                "ab".repeat(16), now);
        assertThatThrownBy(() -> tokenService.verifyAccessToken(token, "OTHER_APP"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void tamperedAndGarbageTokensAreRejected() {
        Instant now = Instant.now();
        String token = tokenService.issueAccessToken(activeKid, 42L, "ORDER_CENTER",
                "ab".repeat(16), now);
        assertThatThrownBy(() -> tokenService.verifyAccessToken(token.substring(0, token.length() - 4) + "AAAA",
                "ORDER_CENTER"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> tokenService.verifyAccessToken("not-a-jwt", "ORDER_CENTER"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> tokenService.verifyAccessToken(null, "ORDER_CENTER"))
                .isInstanceOf(BusinessException.class);
    }
}
