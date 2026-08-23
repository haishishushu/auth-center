package io.github.haishishushu.authcenter.business.support.security;

import java.io.IOException;
import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import io.github.haishishushu.authcenter.business.auth.model.ApiKeyAdmission;
import io.github.haishishushu.authcenter.business.auth.service.AuthService;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.security.RequestAuthContext.AuthenticatedPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * 用户 JWT 三层验证过滤器：对需要用户身份的路径执行
 * “JWT 密码学与类型 → sid 会话 → 主体与应用一致”验证，任一层失败
 * 立即拒绝；通过后把主体写入请求上下文，Controller 只读使用。
 */
@Component
@RequiredArgsConstructor
public class JwtVerificationFilter extends OncePerRequestFilter {

    /** Bearer 方案前缀。 */
    private static final String BEARER_PREFIX = "Bearer ";

    /** 需要用户身份的路径前缀/精确路径。 */
    private static final List<String> PROTECTED_PREFIXES =
            List.of("/permission/", "/admin/", "/bff/me/");

    /** 需要用户身份的精确路径（登出单独处理幂等语义）。 */
    private static final List<String> PROTECTED_EXACT = List.of("/auth/me", "/auth/password");

    private final AuthService authService;
    private final SecurityErrorWriter securityErrorWriter;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (PROTECTED_EXACT.contains(path)) {
            return false;
        }
        for (String prefix : PROTECTED_PREFIXES) {
            if (path.startsWith(prefix)) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // API Key 准入必须已由前置过滤器完成，否则视为链配置错误直接拒绝。
        ApiKeyAdmission admission = RequestAuthContext.apiKey();
        if (admission == null) {
            securityErrorWriter.writeUnauthorized(response);
            return;
        }
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
            securityErrorWriter.writeUnauthorized(response);
            return;
        }
        String token = authorization.substring(BEARER_PREFIX.length()).trim();
        try {
            AuthenticatedPrincipal principal = authService.verifyAccessTokenFully(admission, token);
            RequestAuthContext.setPrincipal(principal);
            // 管理与个人中心写库时 create_by / update_by 取已验证主体。
            io.github.haishishushu.authcenter.business.support.context.OperatorContext.set(principal.userId());
            chain.doFilter(request, response);
        } catch (BusinessException exception) {
            securityErrorWriter.writeBusinessException(response, exception);
        }
    }
}
