package io.github.haishishushu.authcenter.business.auth.service;

import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import io.github.haishishushu.authcenter.business.auth.model.VerifiedAccessToken;
import io.github.haishishushu.authcenter.business.auth.model.VerifiedRefreshToken;
import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * JWT 双 Token 签发与第一层验证：只允许 RS256，按 kid 选公钥验签，
 * 校验 iss/aud/nbf/exp（偏差 60 秒）与 token_use；验签完成前不信任任何声明。
 * 访问令牌 2 小时、刷新令牌 7 天，通过 token_use 严格区分、不得混用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JwtTokenService {

    /** 访问令牌类型声明值。 */
    public static final String TOKEN_USE_ACCESS = "access";

    /** 刷新令牌类型声明值。 */
    public static final String TOKEN_USE_REFRESH = "refresh";

    /** 令牌最大长度，超出直接拒绝，防止超长令牌造成解析资源消耗。 */
    private static final int MAX_TOKEN_LENGTH = 8192;

    private static final String CLAIM_TOKEN_USE = "token_use";
    private static final String CLAIM_SID = "sid";

    private final JwtKeyManager jwtKeyManager;
    private final AuthCenterProperties properties;

    /**
     * 签发访问令牌：iss/sub/aud/sid/token_use=access/iat/nbf/exp。
     *
     * @param activeKid      签名密钥 kid
     * @param userId         用户主键（sub）
     * @param appCode        目标应用编码（aud）
     * @param sidHex         会话 ID 十六进制
     * @param issuedAt       签发时间
     * @return 已签名 JWT 字符串
     */
    public String issueAccessToken(String activeKid, long userId, String appCode, String sidHex,
                                   Instant issuedAt) {
        Instant expiration = issuedAt.plus(properties.getJwt().getAccessTokenTtl());
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(properties.getJwt().getIssuer())
                .subject(String.valueOf(userId))
                .audience(appCode)
                .claim(CLAIM_SID, sidHex)
                .claim(CLAIM_TOKEN_USE, TOKEN_USE_ACCESS)
                .issueTime(Date.from(issuedAt))
                .notBeforeTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiration))
                .build();
        return sign(activeKid, claims);
    }

    /**
     * 签发刷新令牌：jti/iss/sid/sub/aud/token_use=refresh/iat/nbf/exp。
     *
     * @param activeKid 签名密钥 kid
     * @param userId    用户主键（sub）
     * @param appCode   目标应用编码（aud）
     * @param sidHex    会话 ID 十六进制
     * @param issuedAt  签发时间
     * @param expiresAt 过期时间（不得晚会话绝对有效期）
     * @return 已签名 JWT 字符串
     */
    public String issueRefreshToken(String activeKid, long userId, String appCode, String sidHex,
                                        Instant issuedAt, Instant expiresAt) {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .jwtID(UUID.randomUUID().toString().replace("-", ""))
                .issuer(properties.getJwt().getIssuer())
                .subject(String.valueOf(userId))
                .audience(appCode)
                .claim(CLAIM_SID, sidHex)
                .claim(CLAIM_TOKEN_USE, TOKEN_USE_REFRESH)
                .issueTime(Date.from(issuedAt))
                .notBeforeTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt))
                .build();
        return sign(activeKid, claims);
    }

    /**
     * 第一层验证并返回访问令牌声明；算法不符、未知 kid、验签失败、
     * iss/aud/nbf/exp/token_use 任一不满足均抛出 401 业务异常。
     *
     * @param token         访问令牌
     * @param expectedAud   调用方所属应用编码
     * @return 已验证声明
     */
    public VerifiedAccessToken verifyAccessToken(String token, String expectedAud) {
        JWTClaimsSet claims = verify(token, TOKEN_USE_ACCESS, expectedAud);
        return new VerifiedAccessToken(
                claims.getSubject(),
                firstAudience(claims),
                stringClaim(claims, CLAIM_SID));
    }

    /**
     * 第一层验证并返回刷新令牌声明。
     *
     * @param token       刷新令牌
     * @param expectedAud 调用方所属应用编码
     * @return 已验证声明
     */
    public VerifiedRefreshToken verifyRefreshToken(String token, String expectedAud) {
        JWTClaimsSet claims = verify(token, TOKEN_USE_REFRESH, expectedAud);
        Date expiration = claims.getExpirationTime();
        return new VerifiedRefreshToken(
                claims.getSubject(),
                firstAudience(claims),
                stringClaim(claims, CLAIM_SID),
                claims.getJWTID(),
                expiration == null ? null : expiration.toInstant());
    }

    /**
     * 共用验签逻辑：RS256 固定、kid 必须命中已加载公钥、签名与时间窗口校验。
     */
    private JWTClaimsSet verify(String token, String expectedUse, String expectedAud) {
        if (token == null || token.isEmpty() || token.length() > MAX_TOKEN_LENGTH) {
            throw invalidToken();
        }
        try {
            SignedJWT parsed = SignedJWT.parse(token);
            JWSHeader header = parsed.getHeader();
            if (!JWSAlgorithm.RS256.equals(header.getAlgorithm())) {
                throw invalidToken();
            }
            RSAKey jwk = jwtKeyManager.key(header.getKeyID());
            if (jwk == null) {
                throw invalidToken();
            }
            JWSVerifier verifier = new RSASSAVerifier(jwk);
            if (!parsed.verify(verifier)) {
                throw invalidToken();
            }
            JWTClaimsSet claims = parsed.getJWTClaimsSet();
            long skewSeconds = properties.getJwt().getClockSkew().toSeconds();
            Instant now = Instant.now();

            if (!properties.getJwt().getIssuer().equals(claims.getIssuer())) {
                throw invalidToken();
            }
            if (!expectedAud.equals(firstAudience(claims))) {
                throw invalidToken();
            }
            Date notBefore = claims.getNotBeforeTime();
            if (notBefore != null && notBefore.toInstant().minusSeconds(skewSeconds).isAfter(now)) {
                throw invalidToken();
            }
            Date expiration = claims.getExpirationTime();
            if (expiration == null || expiration.toInstant().plusSeconds(skewSeconds).isBefore(now)) {
                throw invalidToken();
            }
            if (!expectedUse.equals(claims.getStringClaim(CLAIM_TOKEN_USE))) {
                throw invalidToken();
            }
            if (claims.getSubject() == null || claims.getStringClaim(CLAIM_SID) == null) {
                throw invalidToken();
            }
            return claims;
        } catch (java.text.ParseException | JOSEException exception) {
            log.debug("JWT 解析或验签失败：{}", exception.getMessage());
            throw invalidToken();
        }
    }

    /**
     * 使用指定 kid 对声明签名。
     */
    private String sign(String kid, JWTClaimsSet claims) {
        RSAKey jwk = jwtKeyManager.key(kid);
        try {
            if (jwk == null || jwk.toPrivateKey() == null) {
                throw new IllegalStateException("签名密钥不存在或缺少私钥，kid=" + kid);
            }
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(kid).build(), claims);
            jwt.sign(new RSASSASigner(jwk.toPrivateKey()));
            return jwt.serialize();
        } catch (JOSEException exception) {
            throw new IllegalStateException("JWT 签名失败：" + exception.getMessage(), exception);
        }
    }

    private String firstAudience(JWTClaimsSet claims) {
        var audience = claims.getAudience();
        return audience.isEmpty() ? null : audience.get(0);
    }

    private String stringClaim(JWTClaimsSet claims, String name) {
        Object value = claims.getClaim(name);
        return value == null ? null : String.valueOf(value);
    }

    private BusinessException invalidToken() {
        return new BusinessException(40102, "Token 无效或过期",
                org.springframework.http.HttpStatus.UNAUTHORIZED);
    }
}
