package io.github.haishishushu.authcenter.api.auth.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.haishishushu.authcenter.api.auth.request.ChangePasswordRequest;
import io.github.haishishushu.authcenter.api.auth.request.LoginRequest;
import io.github.haishishushu.authcenter.api.auth.request.UpdateMeRequest;
import io.github.haishishushu.authcenter.api.auth.response.IntrospectResponse;
import io.github.haishishushu.authcenter.api.auth.response.LoginResponse;
import io.github.haishishushu.authcenter.api.auth.response.MeResponse;
import io.github.haishishushu.authcenter.api.common.response.ApiResponse;
import io.github.haishishushu.authcenter.business.auth.model.ApiKeyAdmission;
import io.github.haishishushu.authcenter.business.auth.model.ApiKeyScopes;
import io.github.haishishushu.authcenter.business.auth.model.LoginResult;
import io.github.haishishushu.authcenter.business.auth.service.AuthService;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.security.RequestAuthContext;
import io.github.haishishushu.authcenter.business.support.security.RequestAuthContext.AuthenticatedPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 标准认证接口：登录、刷新轮换、登出、令牌内省与个人中心。
 * 应用边界由 X-API-Key 确定，用户身份由 Bearer JWT 确定。
 */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@Tag(name = "外部-认证", description = "登录、刷新、登出、内省与个人中心")
public class AuthController {

    private static final String BEARER_PREFIX = "Bearer ";

    /** 凭证相关响应一律禁止缓存。 */
    private static final String NO_STORE = "no-store";

    private final AuthService authService;

    /**
     * 登录指定业务应用，成功返回双 Token。
     */
    @PostMapping("/login")
    @Operation(summary = "登录", description = "X-API-Key 确定应用；成功返回访问与刷新令牌")
    public ResponseEntity<ApiResponse<LoginResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {
        ApiKeyAdmission admission = requireApiKey();
        requireAnyScope(admission, ApiKeyScopes.AUTH, ApiKeyScopes.ADMIN_API);
        LoginResult result = authService.login(
                admission, request.username(), request.password(), httpRequest.getRemoteAddr());
        return respond(ApiResponse.success(LoginResponse.of(
                result.tokens().accessToken(), result.tokens().refreshToken(),
                result.tokens().accessExpiresAt())));
    }

    /**
     * 使用刷新令牌轮换新双 Token；原刷新令牌立即失效。
     */
    @PostMapping("/refresh")
    @Operation(summary = "刷新令牌", description = "Authorization 携带刷新令牌，成功轮换双 Token")
    public ResponseEntity<ApiResponse<LoginResponse>> refresh(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        ApiKeyAdmission admission = requireApiKey();
        requireAnyScope(admission, ApiKeyScopes.AUTH, ApiKeyScopes.ADMIN_API);
        LoginResult result = authService.refresh(admission, bearerToken(authorization));
        return respond(ApiResponse.success(LoginResponse.of(
                result.tokens().accessToken(), result.tokens().refreshToken(),
                result.tokens().accessExpiresAt())));
    }

    /**
     * 登出当前会话：令牌验签通过即幂等撤销；令牌本身无效返回 401。
     */
    @PostMapping("/logout")
    @Operation(summary = "登出", description = "撤销当前 sid，访问与刷新令牌立即失效；重复登出幂等")
    public ResponseEntity<ApiResponse<Void>> logout(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        ApiKeyAdmission admission = requireApiKey();
        if (!authService.logoutWithToken(admission, bearerToken(authorization))) {
            throw new BusinessException(40102, "Token 无效或过期", org.springframework.http.HttpStatus.UNAUTHORIZED);
        }
        return respond(ApiResponse.success(null));
    }

    /**
     * 令牌内省：无效、过期、撤销或应用不匹配一律 active=false。
     */
    @PostMapping("/introspect")
    @Operation(summary = "令牌内省", description = "调用方必须具备 INTROSPECT scope")
    public ResponseEntity<ApiResponse<IntrospectResponse>> introspect(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        ApiKeyAdmission admission = requireApiKey();
        requireAnyScope(admission, ApiKeyScopes.INTROSPECT, ApiKeyScopes.ADMIN_API);
        AuthService.IntrospectionResult result = authService.introspect(
                admission, bearerToken(authorization));
        return respond(ApiResponse.success(new IntrospectResponse(
                result.active(), result.userId(), result.username(), result.aud(), result.roles())));
    }

    /**
     * 查看本人信息。
     */
    @GetMapping("/me")
    @Operation(summary = "查看本人信息", description = "只返回 JWT sub 对应的本人信息")
    public ResponseEntity<ApiResponse<MeResponse>> me() {
        AuthService.MeData data = authService.getMe(requirePrincipal());
        return ResponseEntity.ok(ApiResponse.success(new MeResponse(
                data.id(), data.username(), data.displayName(), data.avatarBase64(), data.appId(), data.appName(),
                data.email(), data.gender(), data.lastLoginAt(), data.roles())));
    }

    /**
     * 修改本人基本信息：头像、显示名称、邮箱、性别。
     */
    @PutMapping("/me")
    @Operation(summary = "修改本人基本信息", description = "只允许头像、显示名称、邮箱、性别；头像支持 JPG/JPEG、PNG、WebP Base64")
    public ResponseEntity<ApiResponse<Void>> updateMe(@Valid @RequestBody UpdateMeRequest request) {
        authService.updateMe(requirePrincipal(), request.displayName(), request.avatarBase64(),
                request.email(), request.gender());
        return respond(ApiResponse.success(null));
    }

    /**
     * 修改本人密码：成功后撤销全部现有会话。
     */
    @PutMapping("/password")
    @Operation(summary = "修改本人密码", description = "验证旧密码并执行密码策略，成功后需重新登录")
    public ResponseEntity<ApiResponse<Void>> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(requirePrincipal(), request.oldPassword(), request.newPassword());
        return respond(ApiResponse.success(null));
    }

    private ApiKeyAdmission requireApiKey() {
        ApiKeyAdmission admission = RequestAuthContext.apiKey();
        if (admission == null) {
            throw new BusinessException(40101, "凭证无效或缺失", org.springframework.http.HttpStatus.UNAUTHORIZED);
        }
        return admission;
    }

    private AuthenticatedPrincipal requirePrincipal() {
        AuthenticatedPrincipal principal = RequestAuthContext.principal();
        if (principal == null) {
            throw new BusinessException(40101, "凭证无效或缺失", org.springframework.http.HttpStatus.UNAUTHORIZED);
        }
        return principal;
    }

    private void requireAnyScope(ApiKeyAdmission admission, String... scopes) {
        for (String scope : scopes) {
            if (admission.hasScope(scope)) {
                return;
            }
        }
        throw new BusinessException(40301, "访问被拒绝", org.springframework.http.HttpStatus.FORBIDDEN);
    }

    private String bearerToken(String authorization) {
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
            throw new BusinessException(40102, "Token 无效或过期", org.springframework.http.HttpStatus.UNAUTHORIZED);
        }
        return authorization.substring(BEARER_PREFIX.length()).trim();
    }

    private <T> ResponseEntity<ApiResponse<T>> respond(ApiResponse<T> body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .header("Pragma", "no-cache")
                .body(body);
    }
}
