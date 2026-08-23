package io.github.haishishushu.authcenter.business.support.security;

import java.io.IOException;
import java.net.URI;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import io.github.haishishushu.authcenter.business.auth.service.CsrfTokenService;
import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 状态变更请求的 CSRF 与 Origin 校验：
 * 1. /bff/** 的 POST/PUT/PATCH/DELETE 必须校验（浏览器专用入口）；
 * 2. /admin/**、个人中心端点仅在携带管理会话 Cookie 时校验
 *    （服务间调用使用凭证请求头，不受 CSRF 约束）；
 * 3. Origin 存在时必须在允许来源列表或与请求同源；缺失时校验同源 Referer；
 * 4. X-XSRF-TOKEN 请求头必须与服务端记录一致（登录、刷新后轮换）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CsrfOriginFilter extends OncePerRequestFilter {

    /** CSRF Token 回传请求头。 */
    public static final String CSRF_HEADER = "X-XSRF-TOKEN";

    /** 无需 CSRF 保护的只读方法。 */
    private static final List<String> SAFE_METHODS = List.of("GET", "HEAD", "OPTIONS");

    /** 携带管理 Cookie 即视为浏览器会话请求的端点前缀。 */
    private static final List<String> COOKIE_GUARDED_PREFIXES = List.of("/admin/", "/bff/");

    /** 携带管理 Cookie 即视为浏览器会话请求的端点。 */
    private static final List<String> COOKIE_GUARDED_EXACT = List.of("/auth/me", "/auth/password");

    private final CsrfTokenService csrfTokenService;
    private final AuthCenterProperties properties;
    private final SecurityErrorWriter securityErrorWriter;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (SAFE_METHODS.contains(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        if (path.startsWith("/bff/")) {
            // BFF 端点始终校验（浏览器专用入口）。
            return false;
        }
        boolean guardedPath = COOKIE_GUARDED_EXACT.contains(path);
        for (String prefix : COOKIE_GUARDED_PREFIXES) {
            guardedPath = guardedPath || path.startsWith(prefix);
        }
        if (!guardedPath) {
            return true;
        }
        // 管理与个人中心端点：仅浏览器会话（携带管理 Cookie）需要 CSRF。
        return !carriesSessionCookie(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        try {
            verifyOrigin(request);
            if (!csrfTokenService.isValid(request.getHeader(CSRF_HEADER))) {
                throw new BusinessException(40301, "访问被拒绝", HttpStatus.FORBIDDEN);
            }
            chain.doFilter(request, response);
        } catch (BusinessException exception) {
            securityErrorWriter.writeBusinessException(response, exception);
        }
    }

    /**
     * 严格 Origin 校验：白名单或同源；Origin 缺失时校验同源 Referer。
     */
    private void verifyOrigin(HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        String referer = request.getHeader("Referer");
        if (origin != null && !origin.isBlank()) {
            if (!isAllowedOrigin(request, origin)) {
                throw new BusinessException(40301, "访问被拒绝", HttpStatus.FORBIDDEN);
            }
            return;
        }
        if (referer != null && !referer.isBlank()) {
            if (!isSameOrigin(request, referer)) {
                throw new BusinessException(40301, "访问被拒绝", HttpStatus.FORBIDDEN);
            }
            return;
        }
        // 浏览器状态变更请求必带 Origin 或 Referer 之一，全部缺失按跨站拒绝。
        throw new BusinessException(40301, "访问被拒绝", HttpStatus.FORBIDDEN);
    }

    /**
     * Origin 是否在允许来源列表或与请求同源。
     */
    private boolean isAllowedOrigin(HttpServletRequest request, String origin) {
        if (properties.getBff().getAllowedOrigins().contains(origin)) {
            return true;
        }
        return isSameOrigin(request, origin);
    }

    /**
     * 目标来源是否与当前请求同源（scheme + host + port 完全一致）。
     */
    private boolean isSameOrigin(HttpServletRequest request, String rawUrl) {
        try {
            URI uri = URI.create(rawUrl);
            int port = uri.getPort() == -1 ? defaultPort(uri.getScheme()) : uri.getPort();
            int requestPort = request.getServerPort() == -1
                    ? defaultPort(request.getScheme()) : request.getServerPort();
            return uri.getScheme() != null
                    && uri.getScheme().equals(request.getScheme())
                    && uri.getHost() != null
                    && uri.getHost().equalsIgnoreCase(request.getServerName())
                    && port == requestPort;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private int defaultPort(String scheme) {
        return "https".equalsIgnoreCase(scheme) ? 443 : 80;
    }

    /**
     * 请求是否携带任一管理会话 Cookie。
     */
    private boolean carriesSessionCookie(HttpServletRequest request) {
        jakarta.servlet.http.Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return false;
        }
        String access = properties.getBff().getAccessTokenCookie();
        String refresh = properties.getBff().getRefreshTokenCookie();
        for (jakarta.servlet.http.Cookie cookie : cookies) {
            if (access.equals(cookie.getName()) || refresh.equals(cookie.getName())) {
                return true;
            }
        }
        return false;
    }
}
