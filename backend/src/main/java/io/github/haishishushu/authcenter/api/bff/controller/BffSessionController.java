package io.github.haishishushu.authcenter.api.bff.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.haishishushu.authcenter.api.bff.request.BffChangePasswordRequest;
import io.github.haishishushu.authcenter.api.bff.request.BffLoginRequest;
import io.github.haishishushu.authcenter.api.bff.request.BffUpdateMeRequest;
import io.github.haishishushu.authcenter.api.common.response.ApiResponse;
import io.github.haishishushu.authcenter.business.auth.service.BffCookieService;
import io.github.haishishushu.authcenter.business.auth.service.BffSessionService;
import io.github.haishishushu.authcenter.business.auth.service.CaptchaService;
import io.github.haishishushu.authcenter.business.auth.service.CsrfTokenService;
import io.github.haishishushu.authcenter.business.auth.service.AuthService;
import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 管理端 BFF 会话入口：CSRF、图形验证码、登录、
 * 刷新、登出与当前会话查询。Token 只写入 HttpOnly Cookie，
 * 响应体永不返回任何凭证；本控制器只服务 Auth Center 管理前端。
 */
@RestController
@RequestMapping("/bff/session")
@RequiredArgsConstructor
@Tag(name = "内部-管理端 BFF 会话", description = "浏览器会话入口：CSRF、验证码、登录、刷新与登出")
public class BffSessionController {

    /** 凭证与验证码响应一律禁止缓存。 */
    private static final String NO_STORE = "no-store";

    private final BffSessionService bffSessionService;
    private final CsrfTokenService csrfTokenService;
    private final CaptchaService captchaService;
    private final BffCookieService cookieService;
    private final AuthService authService;
    private final AuthCenterProperties properties;

    /**
     * 获取匿名 CSRF Token：登录页加载后最先调用。
     */
    @GetMapping("/csrf")
    @Operation(summary = "获取 CSRF Token", description = "写入可读 XSRF-TOKEN Cookie，登录前必须先获取")
    public ResponseEntity<ApiResponse<CsrfResponse>> csrf(HttpServletRequest request,
                                                          HttpServletResponse response) {
        String oldToken = cookieService.readCookie(request, properties.getBff().getCsrfCookie());
        String token = csrfTokenService.rotate(oldToken);
        cookieService.writeCsrfCookie(response, token);
        return ResponseEntity.ok(ApiResponse.success(new CsrfResponse("required")));
    }

    /**
     * 获取图形验证码：4 位字母数字，两分钟有效，答案不返回。
     */
    @GetMapping("/captcha")
    @Operation(summary = "获取图形验证码", description = "启用时返回 captchaId 与 Base64 PNG，一次性使用")
    public ResponseEntity<ApiResponse<CaptchaResponse>> captcha(HttpServletRequest request) {
        if (!properties.getBff().isCaptchaEnabled()) {
            return noStore(ApiResponse.success(CaptchaResponse.disabled()));
        }
        CaptchaService.CaptchaData data = captchaService.generate(request.getRemoteAddr());
        return noStore(ApiResponse.success(
                CaptchaResponse.enabled(data.captchaId(), data.imageData(), data.expiresIn())));
    }

    /**
     * 管理端登录：图形验证码 + 密码，成功后直接建立 Cookie 会话。
     */
    @PostMapping("/login")
    @Operation(summary = "登录", description = "验证码和密码通过后直接写入 HttpOnly Cookie")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Valid @RequestBody BffLoginRequest request,
                                                            HttpServletRequest httpRequest,
                                                            HttpServletResponse httpResponse) {
        BffSessionService.LoginSessionData login = bffSessionService.login(
                request.username(), request.password(), request.captchaId(), request.captchaCode(),
                httpRequest, httpResponse);
        AuthService.MeData user = login.user();
        return noStore(ApiResponse.success(LoginResponse.established(new SessionUserResponse(
                user.id(), user.username(), user.displayName(), user.avatarBase64(), user.appId(), user.appName(),
                user.gender(), user.lastLoginAt(), user.roles()))));
    }

    /**
     * 刷新会话：从刷新 Cookie 轮换双 Token 并覆盖 Cookie。
     */
    @PostMapping("/refresh")
    @Operation(summary = "刷新会话", description = "只读 HttpOnly 刷新 Cookie，成功后轮换全部 Cookie")
    public ResponseEntity<ApiResponse<Void>> refresh(HttpServletRequest request,
                                                     HttpServletResponse response) {
        bffSessionService.refresh(request, response);
        return noStore(ApiResponse.success(null));
    }

    /**
     * 登出：撤销会话并删除全部认证 Cookie，幂等。
     */
    @PostMapping("/logout")
    @Operation(summary = "登出", description = "撤销会话并按各自 Path 删除三个 Cookie")
    public ResponseEntity<ApiResponse<Void>> logout(HttpServletRequest request,
                                                    HttpServletResponse response) {
        bffSessionService.logout(request, response);
        return noStore(ApiResponse.success(null));
    }

    /**
     * 当前会话信息：从访问 Cookie 三层验证后返回本人信息。
     */
    @GetMapping("/me")
    @Operation(summary = "当前会话", description = "返回当前管理员信息，响应体不含任何凭证")
    public ResponseEntity<ApiResponse<SessionUserResponse>> me(HttpServletRequest request) {
        var principal = bffSessionService.currentPrincipal(request);
        AuthService.MeData data = authService.getMe(principal);
        return noStore(ApiResponse.success(new SessionUserResponse(
                data.id(), data.username(), data.displayName(), data.avatarBase64(), data.appId(), data.appName(),
                data.gender(), data.lastLoginAt(), data.roles())));
    }

    /** 管理端修改当前用户基本资料，不经浏览器暴露 Token。 */
    @PutMapping("/me")
    @Operation(summary = "修改当前会话用户资料", description = "只允许头像、显示名称、邮箱、性别；头像支持 JPG/JPEG、PNG、WebP Base64")
    public ResponseEntity<ApiResponse<Void>> updateMe(@Valid @RequestBody BffUpdateMeRequest request,
                                                      HttpServletRequest httpRequest) {
        authService.updateMe(bffSessionService.currentPrincipal(httpRequest),
                request.displayName(), request.avatarBase64(), request.email(), request.gender());
        return noStore(ApiResponse.success(null));
    }

    /**
     * 管理端修改本人密码：校验当前密码与密码策略，成功后撤销全部会话
     * （含当前会话）并清除认证 Cookie，浏览器必须使用新密码重新登录。
     */
    @PutMapping("/password")
    @Operation(summary = "修改当前用户密码", description = "校验当前密码，成功后撤销全部会话并清除认证 Cookie")
    public ResponseEntity<ApiResponse<Void>> changePassword(@Valid @RequestBody BffChangePasswordRequest request,
                                                            HttpServletRequest httpRequest,
                                                            HttpServletResponse httpResponse) {
        authService.changePassword(bffSessionService.currentPrincipal(httpRequest),
                request.oldPassword(), request.newPassword());
        // changePassword 已按用户撤销全部会话；logout 幂等补齐当前会话的 Cookie 清理。
        bffSessionService.logout(httpRequest, httpResponse);
        return noStore(ApiResponse.success(null));
    }

    private <T> ResponseEntity<ApiResponse<T>> noStore(ApiResponse<T> body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .header("Pragma", "no-cache")
                .body(body);
    }

    /**
     * CSRF 就绪响应。
     *
     * @param status 固定 required
     */
    record CsrfResponse(String status) {
    }

    /**
     * 验证码响应：不包含答案。
     *
     * @param enabled   是否启用图形验证码
     * @param captchaId 验证码 ID（关闭时为空）
     * @param imageData Base64 PNG（关闭时为空）
     * @param expiresIn 有效期（秒，关闭时为 0）
     */
    record CaptchaResponse(boolean enabled, String captchaId, String imageData, long expiresIn) {

        static CaptchaResponse enabled(String captchaId, String imageData, long expiresIn) {
            return new CaptchaResponse(true, captchaId, imageData, expiresIn);
        }

        static CaptchaResponse disabled() {
            return new CaptchaResponse(false, null, null, 0);
        }
    }

    /**
     * 登录响应：不携带任何 Token，直接返回前端渲染所需的会话用户信息。
     *
     * @param status 固定为 SESSION_ESTABLISHED
     * @param user   当前会话用户
     */
    record LoginResponse(String status, SessionUserResponse user) {

        static LoginResponse established(SessionUserResponse user) {
            return new LoginResponse("SESSION_ESTABLISHED", user);
        }
    }

    /**
     * 登录成功后返回的会话用户快照；不包含邮箱、Token 或任何密钥。
     */
    record SessionUserResponse(
            Long id,
            String username,
            String displayName,
            String avatarBase64,
            Long appId,
            String appName,
            int gender,
            java.time.LocalDateTime lastLoginAt,
            java.util.List<String> roles
    ) {
    }
}
