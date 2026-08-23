package io.github.haishishushu.authcenter.business.support.security;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import io.github.haishishushu.authcenter.business.auth.service.AdminApiKeyStore;
import io.github.haishishushu.authcenter.business.auth.service.BffCookieService;
import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * BFF 管理请求适配层：携带管理会话 Cookie 的 /admin/**、/bff/me/** 与
 * 个人中心端点在服务端注入保留管理 API Key 与 Bearer 访问令牌；
 * 浏览器提交的 X-API-Key 一律覆盖，浏览器 JavaScript 接触不到两类凭证。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BffAdminAdapterFilter extends OncePerRequestFilter {

    /** 需要适配的管理与个人中心路径前缀。 */
    private static final List<String> ADAPTER_PREFIXES = List.of("/admin/", "/bff/me/");

    /** 需要适配的个人中心精确路径。 */
    private static final List<String> ADAPTER_EXACT = List.of("/auth/me", "/auth/password");

    private final AdminApiKeyStore adminApiKeyStore;
    private final BffCookieService cookieService;
    private final AuthCenterProperties properties;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (ADAPTER_EXACT.contains(path)) {
            return false;
        }
        for (String prefix : ADAPTER_PREFIXES) {
            if (path.startsWith(prefix)) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String accessToken = readAccessCookie(request);
        if (accessToken != null && !accessToken.isBlank()) {
            String adminKey = adminApiKeyStore.readAdminApiKey();
            if (adminKey == null) {
                log.error("管理 Key 文件缺失，BFF 管理请求无法适配");
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                return;
            }
            // 覆盖浏览器可能伪造的凭证头：API Key 与 JWT 均以服务端为准。
            Map<String, String> overrides = new HashMap<>();
            overrides.put(ApiKeyAdmissionFilter.API_KEY_HEADER, adminKey);
            overrides.put("Authorization", "Bearer " + accessToken);
            chain.doFilter(new HeaderOverrideRequest(request, overrides), response);
            return;
        }
        // 无管理 Cookie：保持原样，按服务间调用（自带合法凭证头）走普通准入。
        chain.doFilter(request, response);
    }

    private String readAccessCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        String name = properties.getBff().getAccessTokenCookie();
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    /**
     * 固定值覆盖指定请求头的包装器。
     */
    private static final class HeaderOverrideRequest extends HttpServletRequestWrapper {

        private final Map<String, String> overrides;

        private HeaderOverrideRequest(HttpServletRequest request, Map<String, String> overrides) {
            super(request);
            this.overrides = Map.copyOf(overrides);
        }

        @Override
        public String getHeader(String name) {
            String override = overrides.get(name);
            return override != null ? override : super.getHeader(name);
        }

        @Override
        public java.util.Enumeration<String> getHeaders(String name) {
            String override = overrides.get(name);
            if (override != null) {
                return java.util.Collections.enumeration(List.of(override));
            }
            return super.getHeaders(name);
        }
    }
}
