package io.github.haishishushu.authcenter.business.auth.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;

import io.github.haishishushu.authcenter.business.auth.model.ApiKeyAdmission;
import io.github.haishishushu.authcenter.business.auth.model.IssuedTokens;
import io.github.haishishushu.authcenter.business.auth.model.LoginResult;
import io.github.haishishushu.authcenter.business.auth.model.VerifiedAccessToken;
import io.github.haishishushu.authcenter.business.auth.model.VerifiedRefreshToken;
import io.github.haishishushu.authcenter.business.rbac.entity.SysApplication;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUser;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysApplicationMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserMapper;
import io.github.haishishushu.authcenter.business.rbac.model.enums.UserStatus;
import io.github.haishishushu.authcenter.business.rbac.model.enums.UserGender;
import io.github.haishishushu.authcenter.business.rbac.service.PermissionDecisionService;
import io.github.haishishushu.authcenter.business.rbac.service.SystemInitializationService;
import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.secret.PiiCipher;
import io.github.haishishushu.authcenter.business.support.security.RequestAuthContext.AuthenticatedPrincipal;
import io.github.haishishushu.authcenter.business.support.util.AvatarDataUrlValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 认证编排：标准登录、刷新轮换、登出、令牌内省与“JWT 密码学 → sid 会话 →
 * 主体与应用一致”三层验证。用户名统一规范化（去空格 + 小写）后按
 * appId + username 查询；用户不存在、密码错误、禁用或归属不一致统一
 * 返回“账号或密码不正确”，不泄漏具体失败原因。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper userMapper;
    private final SysApplicationMapper applicationMapper;
    private final PasswordHasher passwordHasher;
    private final JwtTokenService jwtTokenService;
    private final SessionService sessionService;
    private final RefreshTokenService refreshTokenService;
    private final SystemInitializationService systemInitializationService;
    private final LoginRateLimiter loginRateLimiter;
    private final AuthCenterProperties properties;
    private final PermissionDecisionService permissionDecisionService;
    private final PiiCipher piiCipher;

    /**
     * 登录失败侧信道防护用的固定哑哈希：用户不存在时也对它执行一次完整的
     * BCrypt 比对，抹平"用户存在但密码错"与"用户不存在"的响应时间差，
     * 防止通过耗时探测枚举已注册用户名。该哈希不对应任何可登录口令。
     */
    private static final String TIMING_EQUALIZER_BCRYPT_HASH =
            "$2a$12$C6UzMDM.H6dfI/f/IKcEeO7ZBlbXpVIWqRuBBB6XSiCkoBkPHzTVK";

    /**
     * 标准登录：API Key 确定应用，成功签发双 Token 与 7 天会话。
     *
     * @param admission  API Key 准入结果
     * @param username   登录名
     * @param password   明文密码
     * @param sourceAddr 来源地址（限流用）
     * @return 登录结果
     */
    public LoginResult login(ApiKeyAdmission admission, String username, String password, String sourceAddr) {
        String normalized = normalizeUsername(username);
        loginRateLimiter.tryAcquire(admission.appId(), normalized, sourceAddr);

        SysUser user = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getAppId, admission.appId())
                .eq(SysUser::getUsername, normalized));
        if (user == null) {
            // 用户不存在也执行一次等价的 BCrypt 比对，消除用户名枚举时间侧信道。
            passwordHasher.matches(password, TIMING_EQUALIZER_BCRYPT_HASH);
            loginRateLimiter.recordFailure(admission.appId(), normalized);
            throw invalidCredentials();
        }
        if (user.getStatus() != UserStatus.ACTIVE
                || !passwordHasher.matches(password, user.getPasswordHash())) {
            loginRateLimiter.recordFailure(admission.appId(), normalized);
            throw invalidCredentials();
        }
        loginRateLimiter.recordSuccess(admission.appId(), normalized);
        user.setLastLoginAt(LocalDateTime.now(ZoneOffset.UTC));
        userMapper.updateById(user);

        SysApplication app = applicationMapper.selectById(admission.appId());
        return issueForLogin(admission, user, app);
    }

    /**
     * 刷新轮换：同一刷新令牌只能成功一次；新令牌有效期不超会话绝对期限。
     *
     * @param admission       API Key 准入结果
     * @param rawRefreshToken 完整刷新令牌
     * @return 新的双 Token 与元数据
     */
    public LoginResult refresh(ApiKeyAdmission admission, String rawRefreshToken) {
        VerifiedRefreshToken verified = jwtTokenService.verifyRefreshToken(rawRefreshToken, admission.appCode());
        var session = sessionService.requireActiveSession(verified.sid(), Long.parseLong(verified.sub()));
        SysUser user = requireActiveUser(Long.parseLong(verified.sub()), admission);

        Instant now = Instant.now();
        Instant sessionExpiry = session.getExpiresAt().toInstant(ZoneOffset.UTC);
        Instant newRefreshExpiry = now.plus(properties.getJwt().getRefreshTokenTtl());
        if (newRefreshExpiry.isAfter(sessionExpiry)) {
            newRefreshExpiry = sessionExpiry;
        }
        String activeKid = systemInitializationService.activeJwtKid();
        String newRefreshJwt = jwtTokenService.issueRefreshToken(
                activeKid, user.getId(), admission.appCode(), verified.sid(), now, newRefreshExpiry);
        // 轮换失败（并发或重放）会抛 401；重放时已将会话标记 COMPROMISED。
        refreshTokenService.rotate(verified.sid(), rawRefreshToken, newRefreshJwt, newRefreshExpiry);

        SysApplication app = applicationMapper.selectById(admission.appId());
        IssuedTokens tokens = issueTokens(
                activeKid, user, app, verified.sid(), now, newRefreshExpiry, newRefreshJwt);

        return new LoginResult(tokens);
    }

    /**
     * 登出：撤销当前 sid 与其全部刷新令牌；重复登出保持幂等。
     *
     * @param sidHex 会话 ID 十六进制
     */
    public void logout(String sidHex) {
        if (sidHex == null || sidHex.isBlank()) {
            return;
        }
        sessionService.revokeSession(sidHex,
                io.github.haishishushu.authcenter.business.auth.model.enums.SessionStatus.REVOKED);
        refreshTokenService.revokeAllForSession(sidHex);
    }

    /**
     * 携带访问令牌登出：只要令牌通过第一层密码学验证就执行幂等撤销并返回成功
     * （含会话已撤销的场景）；令牌本身无效时返回 false 由调用方回 401。
     *
     * @param admission   API Key 准入结果
     * @param bearerToken 访问令牌
     * @return 幂等登出成功返回 true
     */
    public boolean logoutWithToken(ApiKeyAdmission admission, String bearerToken) {
        VerifiedAccessToken verified;
        try {
            verified = jwtTokenService.verifyAccessToken(bearerToken, admission.appCode());
        } catch (BusinessException exception) {
            return false;
        }
        logout(verified.sid());
        return true;
    }

    /**
     * 三层验证（过滤器与内省共用）：任一层失败立即拒绝，不进入后续层。
     *
     * @param admission   API Key 准入结果
     * @param bearerToken 访问令牌
     * @return 已验证主体
     */
    public AuthenticatedPrincipal verifyAccessTokenFully(ApiKeyAdmission admission, String bearerToken) {
        return verifyAccessTokenWithUser(admission, bearerToken).principal();
    }

    /**
     * 三层验证并返回验证过程中已加载的用户实体，供内省等需要用户信息的
     * 调用方复用，避免验证后按同一主键重复查询一次数据库。
     */
    private VerifiedPrincipalWithUser verifyAccessTokenWithUser(ApiKeyAdmission admission, String bearerToken) {
        VerifiedAccessToken verified = jwtTokenService.verifyAccessToken(bearerToken, admission.appCode());
        long userId = Long.parseLong(verified.sub());
        sessionService.requireActiveSession(verified.sid(), userId);
        SysUser user = userMapper.selectById(userId);
        if (user == null || user.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(40301, "访问被拒绝", HttpStatus.FORBIDDEN);
        }
        if (!Long.valueOf(admission.appId()).equals(user.getAppId())) {
            log.warn("Cross-app access denied, token appId={} key appId={}", user.getAppId(), admission.appId());
            throw new BusinessException(40301, "访问被拒绝", HttpStatus.FORBIDDEN);
        }
        AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                userId,
                user.getAppId(),
                admission.appCode(),
                verified.sid());
        return new VerifiedPrincipalWithUser(principal, user);
    }

    /**
     * 令牌内省：令牌无效、过期、撤销或应用不匹配一律 active=false，不返回主体字段。
     *
     * @param admission     API Key 准入结果（必须具备 INTROSPECT scope）
     * @param bearerToken   待内省的访问令牌
     * @return 内省结果
     */
    public IntrospectionResult introspect(ApiKeyAdmission admission, String bearerToken) {
        try {
            VerifiedPrincipalWithUser verified = verifyAccessTokenWithUser(admission, bearerToken);
            return new IntrospectionResult(true, verified.principal().userId(),
                    verified.user().getUsername(), verified.principal().appCode(), List.of());
        } catch (BusinessException exception) {
            return new IntrospectionResult(false, null, null, null, List.of());
        }
    }

    /**
     * 修改本人密码：校验旧密码与密码策略；成功后撤销全部现有会话。
     *
     * @param principal   当前主体
     * @param oldPassword 旧密码
     * @param newPassword 新密码
     */
    public void changePassword(AuthenticatedPrincipal principal, String oldPassword, String newPassword) {
        SysUser user = userMapper.selectById(principal.userId());
        if (user == null || !passwordHasher.matches(oldPassword, user.getPasswordHash())) {
            throw new BusinessException(40101, "当前密码不正确", HttpStatus.UNAUTHORIZED);
        }
        // 字节长度只计算一次；上限取 BCrypt 的 72 字节硬限制（覆盖此前的 64/72 双重判断）。
        int newPasswordBytes = newPassword == null ? 0
                : newPassword.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        if (newPassword == null || newPassword.equals(oldPassword)
                || newPasswordBytes < 12
                || newPasswordBytes > 72) {
            throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
        }
        user.setPasswordHash(passwordHasher.hash(newPassword));
        userMapper.updateById(user);
        // 改密成功后旧会话全部失效，要求使用新密码重新登录。
        sessionService.revokeAllForUser(principal.userId());
    }

    /**
     * 登录成功后的统一签发：会话、刷新令牌与访问令牌。
     */
    private LoginResult issueForLogin(ApiKeyAdmission admission, SysUser user, SysApplication app) {
        Instant now = Instant.now();
        String sidHex = sessionService.createSession(user.getId(), admission.appId());
        Instant refreshExpiry = now.plus(properties.getJwt().getRefreshTokenTtl());

        String activeKid = systemInitializationService.activeJwtKid();
        String refreshJwt = jwtTokenService.issueRefreshToken(
                activeKid, user.getId(), admission.appCode(), sidHex, now, refreshExpiry);
        refreshTokenService.storeActive(sidHex, refreshJwt, refreshExpiry);

        IssuedTokens tokens = issueTokens(activeKid, user, app, sidHex, now, refreshExpiry, refreshJwt);
        return new LoginResult(tokens);
    }

    /**
     * 签发访问令牌并组装双 Token 结果。
     */
    private IssuedTokens issueTokens(String activeKid, SysUser user, SysApplication app, String sidHex,
                                     Instant now, Instant refreshExpiry, String refreshJwt) {
        Instant accessExpiry = now.plus(properties.getJwt().getAccessTokenTtl());
        String accessJwt = jwtTokenService.issueAccessToken(
                activeKid, user.getId(), app.getAppCode(), sidHex, now);
        return new IssuedTokens(sidHex, accessJwt, refreshJwt, accessExpiry, refreshExpiry);
    }

    /**
     * 查询本人信息：只返回 JWT sub 对应用户；邮箱按需解密。
     *
     * @param principal 当前主体
     * @return 个人信息
     */
    public MeData getMe(AuthenticatedPrincipal principal) {
        SysUser user = userMapper.selectById(principal.userId());
        if (user == null) {
            throw new BusinessException(40102, "Token 无效或过期", HttpStatus.UNAUTHORIZED);
        }
        SysApplication app = applicationMapper.selectById(user.getAppId());
        List<String> roles = permissionDecisionService.userPermissions(principal).roles();
        String email = user.getEmailCiphertext() == null ? null
                : piiCipher.decrypt(user.getEmailNonce(), user.getEmailCiphertext());
        return new MeData(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getAvatarBase64(),
                user.getAppId(),
                app == null ? null : app.getAppName(),
                email,
                user.getGender().code(),
                user.getLastLoginAt(),
                roles);
    }

    /**
     * 修改本人基本信息：只允许头像、显示名称、邮箱、性别；邮箱独立 nonce 加密。
     *
     * @param principal   当前主体
     * @param displayName 显示名称（null 表示不变）
     * @param avatarBase64 头像 Data URL（null 表示不变，空串表示清空）
     * @param email       邮箱（null 表示不变，空串表示清空）
     * @param gender      性别（null 表示不变）
     */
    public void updateMe(AuthenticatedPrincipal principal, String displayName, String avatarBase64,
                         String email, Integer gender) {
        SysUser user = userMapper.selectById(principal.userId());
        if (user == null) {
            throw new BusinessException(40102, "Token 无效或过期", HttpStatus.UNAUTHORIZED);
        }
        if (displayName != null) {
            user.setDisplayName(displayName.isBlank() ? null : displayName.trim());
        }
        if (avatarBase64 != null) {
            user.setAvatarBase64(AvatarDataUrlValidator.normalize(avatarBase64));
        }
        if (email != null) {
            if (email.isBlank()) {
                user.setEmailCiphertext(null);
                user.setEmailNonce(null);
            } else {
                user.setEmailNonce(piiCipher.randomNonce());
                user.setEmailCiphertext(piiCipher.encrypt(email.trim(), user.getEmailNonce()));
            }
        }
        if (gender != null) {
            user.setGender(resolveGender(gender));
        }
        userMapper.updateById(user);
    }

    /**
     * 校验主体用户存在且 ACTIVE，且归属与 API Key 一致。
     */
    private SysUser requireActiveUser(long userId, ApiKeyAdmission admission) {
        SysUser user = userMapper.selectById(userId);
        if (user == null || user.getStatus() != UserStatus.ACTIVE
                || !Long.valueOf(admission.appId()).equals(user.getAppId())) {
            throw new BusinessException(40301, "访问被拒绝", HttpStatus.FORBIDDEN);
        }
        return user;
    }

    /**
     * 用户名规范化：去首尾空格并按 Locale.ROOT 转小写。
     */
    private String normalizeUsername(String username) {
        if (username == null) {
            throw invalidCredentials();
        }
        return username.trim().toLowerCase(Locale.ROOT);
    }

    private BusinessException invalidCredentials() {
        return new BusinessException(40101, "账号或密码不正确", HttpStatus.UNAUTHORIZED);
    }

    /** 性别数字码仅接受约定的 0-未知、1-男、2-女。 */
    private UserGender resolveGender(int code) {
        for (UserGender gender : UserGender.values()) {
            if (gender.code() == code) {
                return gender;
            }
        }
        throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
    }

    /**
     * 内省结果：active=false 时不携带任何主体字段。
     *
     * @param active      令牌是否有效
     * @param userId      用户 ID
     * @param username    登录名
     * @param aud         目标应用编码
     * @param roles       角色编码
     */
    public record IntrospectionResult(
            boolean active,
            Long userId,
            String username,
            String aud,
            List<String> roles
    ) {
    }

    /** 三层验证通过的主体与验证过程中已加载的用户实体。 */
    private record VerifiedPrincipalWithUser(AuthenticatedPrincipal principal, SysUser user) {
    }

    /**
     * 个人信息业务数据：api 层据此组装响应 VO。
     *
     * @param id                用户 ID
     * @param username          登录名
     * @param displayName       显示名称
     * @param avatarBase64      头像 Data URL
     * @param appId             所属应用 ID
     * @param appName           所属应用名称
     * @param email             邮箱（本人视角解密）
     * @param gender            性别：0-未知，1-男，2-女
     * @param lastLoginAt       最近一次成功登录时间（UTC）
     * @param roles             角色编码
     */
    public record MeData(
            Long id,
            String username,
            String displayName,
            String avatarBase64,
            Long appId,
            String appName,
            String email,
            int gender,
            LocalDateTime lastLoginAt,
            List<String> roles
    ) {
    }
}
