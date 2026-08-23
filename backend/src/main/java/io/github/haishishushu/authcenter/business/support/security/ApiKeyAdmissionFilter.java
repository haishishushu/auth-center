package io.github.haishishushu.authcenter.business.support.security;

import java.io.IOException;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import io.github.haishishushu.authcenter.business.auth.model.ApiKeyAdmission;
import io.github.haishishushu.authcenter.business.auth.service.ApiKeyAdmissionService;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * API Key 请求准入过滤器：受保护路径必须携带有效 X-API-Key；
 * 缺失或无效统一返回 401，不暴露 Key 是否存在、禁用或撤销。
 * 浏览器提交的查询参数 Key 不被读取；Authorization 头保留给用户 JWT。
 */
@Component
@RequiredArgsConstructor
public class ApiKeyAdmissionFilter extends OncePerRequestFilter {

    /** API Key 唯一合法载体请求头。 */
    public static final String API_KEY_HEADER = "X-API-Key";

    private final ApiKeyAdmissionService admissionService;
    private final SecurityErrorWriter securityErrorWriter;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // 只有业务前缀需要 API Key 准入；健康探针与 JWKS 由安全链白名单放行。
        // /bff/session/** 是浏览器专用会话入口，由 BFF 服务端注入管理 Key。
        String path = request.getRequestURI();
        if (path.startsWith("/bff/session/")) {
            return true;
        }
        return !(path.startsWith("/auth/")
                || path.startsWith("/permission/")
                || path.startsWith("/admin/")
                || path.startsWith("/internal/")
                || path.startsWith("/bff/me/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            ApiKeyAdmission admission;
            try {
                admission = admissionService.admit(request.getHeader(API_KEY_HEADER));
            } catch (BusinessException exception) {
                // 准入失败统一 401 + 40101，日志只记录脱敏结论，不记录 Key 内容。
                // try 只包住 admit 本身：下游链路抛出的业务异常必须原样放行，
                // 不能被这里改写成 401 掩盖真实状态码。
                securityErrorWriter.writeUnauthorized(response);
                return;
            }
            RequestAuthContext.setApiKey(admission);
            chain.doFilter(request, response);
        } finally {
            RequestAuthContext.clear();
            io.github.haishishushu.authcenter.business.support.context.OperatorContext.clear();
        }
    }
}
