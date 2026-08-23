package io.github.haishishushu.authcenter.business.auth.service;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * 管理前端安全 Cookie 读写：访问与刷新令牌固定 HttpOnly + SameSite=Strict，
 * 不设置 Domain；刷新 Cookie 限定 /bff/session 路径。CSRF Cookie 是唯一
 * 允许 HttpOnly=false 的可读 Cookie，路径固定为 /，使 /login 页面能够读取并回传。
 */
@Service
@RequiredArgsConstructor
public class BffCookieService {

    /** Cookie 的 SameSite 固定值。 */
    private static final String SAME_SITE = "Strict";

    private final AuthCenterProperties properties;

    /**
     * 写入访问令牌与刷新令牌 Cookie；有效期分别不超过访问令牌 TTL
     * 与会话剩余绝对有效期。
     *
     * @param response      HTTP 响应
     * @param accessToken   访问令牌
     * @param refreshToken  刷新令牌
     * @param refreshExpiry 刷新令牌过期时间
     */
    public void writeSessionCookies(HttpServletResponse response, String accessToken,
                                    String refreshToken, Instant refreshExpiry) {
        var bff = properties.getBff();
        Duration accessMaxAge = properties.getJwt().getAccessTokenTtl();
        Duration refreshMaxAge = refreshExpiry == null
                ? properties.getJwt().getRefreshTokenTtl()
                : Duration.between(Instant.now(), refreshExpiry.atZone(ZoneOffset.UTC).toInstant());
        if (refreshMaxAge.isNegative() || refreshMaxAge.isZero()) {
            refreshMaxAge = Duration.ofSeconds(1);
        }
        response.addHeader(org.springframework.http.HttpHeaders.SET_COOKIE,
                ResponseCookie.from(bff.getAccessTokenCookie(), accessToken)
                        .httpOnly(true).secure(bff.isCookieSecure()).sameSite(SAME_SITE)
                        .path(accessPath()).maxAge(accessMaxAge).build().toString());
        response.addHeader(org.springframework.http.HttpHeaders.SET_COOKIE,
                ResponseCookie.from(bff.getRefreshTokenCookie(), refreshToken)
                        .httpOnly(true).secure(bff.isCookieSecure()).sameSite(SAME_SITE)
                        .path(refreshPath()).maxAge(refreshMaxAge).build().toString());
    }

    /**
     * 写入（或轮换）CSRF Token Cookie；HttpOnly=false 供前端读取后
     * 通过 X-XSRF-TOKEN 请求头回传。
     *
     * @param response HTTP 响应
     * @param token    CSRF Token
     */
    public void writeCsrfCookie(HttpServletResponse response, String token) {
        var bff = properties.getBff();
        response.addHeader(org.springframework.http.HttpHeaders.SET_COOKIE,
                ResponseCookie.from(bff.getCsrfCookie(), token)
                        .httpOnly(false).secure(bff.isCookieSecure()).sameSite(SAME_SITE)
                        .path(csrfPath()).maxAge(properties.getBff().getCsrfTtl()).build().toString());
    }

    /**
     * 登出清理：按各自原有 Path 以 Max-Age=0 删除三个认证 Cookie。
     *
     * @param response HTTP 响应
     */
    public void clearSessionCookies(HttpServletResponse response) {
        var bff = properties.getBff();
        response.addHeader(org.springframework.http.HttpHeaders.SET_COOKIE,
                ResponseCookie.from(bff.getAccessTokenCookie(), "")
                        .httpOnly(true).secure(bff.isCookieSecure()).sameSite(SAME_SITE)
                        .path(accessPath()).maxAge(0).build().toString());
        response.addHeader(org.springframework.http.HttpHeaders.SET_COOKIE,
                ResponseCookie.from(bff.getRefreshTokenCookie(), "")
                        .httpOnly(true).secure(bff.isCookieSecure()).sameSite(SAME_SITE)
                        .path(refreshPath()).maxAge(0).build().toString());
        response.addHeader(org.springframework.http.HttpHeaders.SET_COOKIE,
                ResponseCookie.from(bff.getCsrfCookie(), "")
                        .httpOnly(false).secure(bff.isCookieSecure()).sameSite(SAME_SITE)
                        .path(csrfPath()).maxAge(0).build().toString());
    }

    /**
     * 读取指定 Cookie 值。
     *
     * @param request HTTP 请求
     * @param name    Cookie 名称
     * @return 值；不存在返回 null
     */
    public String readCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    /**
     * 访问令牌与 CSRF Cookie 的 Path（前缀默认 /api，直连部署可配置为 /）。
     */
    public String accessPath() {
        String prefix = properties.getBff().getCookiePathPrefix();
        return prefix == null || prefix.isBlank() || "/".equals(prefix) ? "/" : prefix;
    }

    /**
     * 刷新令牌 Cookie 的 Path：限定到 /bff/session 使刷新与登出端点都能接收。
     */
    public String refreshPath() {
        String base = accessPath();
        return ("/".equals(base) ? "" : base) + "/bff/session";
    }

    /**
     * CSRF Cookie 必须让登录页等非 /api 路径的前端页面可读，才能放入请求头回传。
     * Cookie 仍受 SameSite=Strict 约束，且不携带登录态令牌。
     */
    private String csrfPath() {
        return "/";
    }
}
