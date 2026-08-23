package io.github.haishishushu.authcenter.client.web;

import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import io.github.haishishushu.authcenter.client.annotation.AccessControl;
import io.github.haishishushu.authcenter.client.annotation.AccessMode;
import io.github.haishishushu.authcenter.client.service.AccessControlAuthorizer;
import io.github.haishishushu.authcenter.client.service.AuthorizationOutcome;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** 按 Controller 注解调用认证中心，远程异常时默认拒绝访问。 */
public class AccessControlInterceptor implements HandlerInterceptor {

    private static final String BEARER_PREFIX = "Bearer ";

    private final AccessControlAuthorizer authorizer;

    public AccessControlInterceptor(AccessControlAuthorizer authorizer) {
        this.authorizer = authorizer;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        AccessControl accessControl = findAccessControl(handlerMethod);
        if (accessControl == null || accessControl.mode() == AccessMode.PUBLIC) {
            return true;
        }
        String accessToken = extractAccessToken(request);
        if (accessToken == null) {
            response.sendError(HttpStatus.UNAUTHORIZED.value());
            return false;
        }
        AuthorizationOutcome outcome = accessControl.permission().isBlank()
                ? authorizer.authenticate(accessToken)
                : authorizer.checkPermission(accessToken, accessControl.permission());
        if (outcome == AuthorizationOutcome.ALLOWED) {
            return true;
        }
        response.sendError(toHttpStatus(outcome).value());
        return false;
    }

    private AccessControl findAccessControl(HandlerMethod handlerMethod) {
        AccessControl methodAnnotation = AnnotatedElementUtils.findMergedAnnotation(
                handlerMethod.getMethod(), AccessControl.class);
        return methodAnnotation != null ? methodAnnotation
                : AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getBeanType(), AccessControl.class);
    }

    private String extractAccessToken(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        // RFC 6750 规定 Bearer scheme 大小写不敏感，因此使用忽略大小写的前缀匹配。
        if (authorization == null
                || !authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return null;
        }
        String token = authorization.substring(BEARER_PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }

    private HttpStatus toHttpStatus(AuthorizationOutcome outcome) {
        return switch (outcome) {
            case UNAUTHENTICATED -> HttpStatus.UNAUTHORIZED;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
            case ALLOWED -> HttpStatus.OK;
        };
    }
}
