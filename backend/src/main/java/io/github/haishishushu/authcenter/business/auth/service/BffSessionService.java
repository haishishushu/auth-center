package io.github.haishishushu.authcenter.business.auth.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import io.github.haishishushu.authcenter.business.auth.model.ApiKeyAdmission;
import io.github.haishishushu.authcenter.business.auth.model.LoginResult;
import io.github.haishishushu.authcenter.business.auth.model.VerifiedRefreshToken;
import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.security.RequestAuthContext.AuthenticatedPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 管理端 BFF 会话编排：登录（验证码 → 管理 Key 准入 → 密码）、
 * 刷新轮换、登出与当前会话查询。Token 只写入 HttpOnly Cookie，
 * 响应体永不返回任何凭证；管理 Key 只在服务端进程内使用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BffSessionService {

    private final ApiKeyAdmissionService apiKeyAdmissionService;
    private final AdminApiKeyStore adminApiKeyStore;
    private final AuthService authService;
    private final CaptchaService captchaService;
    private final CsrfTokenService csrfTokenService;
    private final BffCookieService cookieService;
    private final JwtTokenService jwtTokenService;
    private final AuthCenterProperties properties;

    /**
     * 管理端登录：先校验一次性图形验证码，再用保留管理 Key 执行标准认证，
     * 认证成功后直接写入 HttpOnly Cookie。
     *
     * @param username    登录名
     * @param password    密码
     * @param captchaId   验证码 ID
     * @param captchaCode 验证码输入
     * @param request     HTTP 请求（来源地址）
     * @param response    HTTP 响应（写 Cookie）
     * @return 登录结果：已建立会话
     */
    public LoginSessionData login(String username, String password, String captchaId,
                                  String captchaCode, HttpServletRequest request,
                                  HttpServletResponse response) {
        // 验证码先行且一次性：失败立即返回，不消耗密码尝试。
        if (properties.getBff().isCaptchaEnabled()) {
            captchaService.verify(captchaId, captchaCode, request.getRemoteAddr());
        }
        ApiKeyAdmission admission = adminAdmission();
        LoginResult result = authService.login(admission, username, password,
                request.getRemoteAddr());
        establishSession(result, request, response);
        // 登录响应直接携带会话用户信息，避免前端登录后再请求一次 /me。
        AuthenticatedPrincipal principal = authService.verifyAccessTokenFully(
                admission, result.tokens().accessToken());
        return new LoginSessionData(authService.getMe(principal));
    }

    /**
     * 刷新会话：只从 HttpOnly 刷新 Cookie 读取令牌并轮换，
     * 成功后覆盖访问与刷新 Cookie 并轮换 CSRF Token。
     *
     * @param request  HTTP 请求
     * @param response HTTP 响应
     */
    public void refresh(HttpServletRequest request, HttpServletResponse response) {
        String refreshToken = requireCookie(
                cookieService.readCookie(request, properties.getBff().getRefreshTokenCookie()),
                "刷新 Cookie 缺失");
        LoginResult result = authService.refresh(adminAdmission(), refreshToken);
        establishSession(result, request, response);
    }

    /**
     * 登出：优先从有效访问 Cookie 撤销会话；访问令牌缺失或过期时改从
     * 刷新 Cookie 定位会话撤销；最后删除全部认证 Cookie，重复登出幂等。
     *
     * @param request  HTTP 请求
     * @param response HTTP 响应
     */
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        String accessToken = cookieService.readCookie(request, properties.getBff().getAccessTokenCookie());
        ApiKeyAdmission admission = adminAdmission();
        if (accessToken != null && !accessToken.isBlank()) {
            // 令牌验签通过即幂等撤销；无效时继续尝试刷新 Cookie 分支。
            authService.logoutWithToken(admission, accessToken);
        }
        String refreshToken = cookieService.readCookie(request, properties.getBff().getRefreshTokenCookie());
        if (refreshToken != null && !refreshToken.isBlank()) {
            try {
                VerifiedRefreshToken verified = jwtTokenService.verifyRefreshToken(
                        refreshToken, admission.appCode());
                authService.logout(verified.sid());
            } catch (BusinessException exception) {
                // 令牌本身无效时按幂等登出处理，仍清理 Cookie。
                log.debug("登出时刷新令牌校验未通过，按幂等处理");
            }
        }
        cookieService.clearSessionCookies(response);
    }

    /**
     * 当前会话：从访问 Cookie 完成三层验证后返回本人主体。
     *
     * @param request HTTP 请求
     * @return 已验证主体
     */
    public AuthenticatedPrincipal currentPrincipal(HttpServletRequest request) {
        String accessToken = requireCookie(
                cookieService.readCookie(request, properties.getBff().getAccessTokenCookie()),
                "访问 Cookie 缺失");
        return authService.verifyAccessTokenFully(adminAdmission(), accessToken);
    }

    /**
     * 建立会话：写双 Token Cookie 并轮换 CSRF Token（登录成功与刷新共用）。
     */
    private void establishSession(LoginResult result, HttpServletRequest request,
                                  HttpServletResponse response) {
        cookieService.writeSessionCookies(response, result.tokens().accessToken(),
                result.tokens().refreshToken(), result.tokens().refreshExpiresAt());
        String oldCsrf = cookieService.readCookie(request, properties.getBff().getCsrfCookie());
        cookieService.writeCsrfCookie(response, csrfTokenService.rotate(oldCsrf));
    }

    /**
     * 读取保留管理 Key 并执行准入；未配置时登录能力整体不可用。
     */
    private ApiKeyAdmission adminAdmission() {
        String adminKey = adminApiKeyStore.readAdminApiKey();
        if (adminKey == null) {
            throw new BusinessException(50000, "系统内部错误", HttpStatus.INTERNAL_SERVER_ERROR);
        }
        return apiKeyAdmissionService.admit(adminKey);
    }

    private String requireCookie(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(40101, "登录状态已失效，请重新登录", HttpStatus.UNAUTHORIZED);
        }
        return value;
    }

    /**
     * 刚完成登录的会话快照：不包含 Token，仅供 BFF 登录响应初始化前端会话状态。
     *
     * @param user 当前用户基础信息
     */
    public record LoginSessionData(AuthService.MeData user) {
    }

}
