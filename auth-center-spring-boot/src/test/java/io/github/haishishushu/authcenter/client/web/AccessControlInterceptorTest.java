package io.github.haishishushu.authcenter.client.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import io.github.haishishushu.authcenter.client.annotation.AccessControl;
import io.github.haishishushu.authcenter.client.annotation.AccessMode;
import io.github.haishishushu.authcenter.client.service.AccessControlAuthorizer;
import io.github.haishishushu.authcenter.client.service.AuthorizationOutcome;

/** 注解鉴权拦截器测试。 */
class AccessControlInterceptorTest {

    @Test
    void permissionAnnotationCallsPermissionCheck() throws Exception {
        StubAuthorizer authorizer = new StubAuthorizer(AuthorizationOutcome.ALLOWED);
        MockHttpServletRequest request = requestWithToken();
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = new AccessControlInterceptor(authorizer).preHandle(request, response,
                new HandlerMethod(new TestController(), TestController.class.getMethod("delete")));

        assertThat(allowed).isTrue();
        assertThat(authorizer.permission).isEqualTo("order:delete");
    }

    @Test
    void missingTokenIsRejectedBeforeRemoteCall() throws Exception {
        StubAuthorizer authorizer = new StubAuthorizer(AuthorizationOutcome.ALLOWED);
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = new AccessControlInterceptor(authorizer).preHandle(new MockHttpServletRequest(), response,
                new HandlerMethod(new TestController(), TestController.class.getMethod("read")));

        assertThat(allowed).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(authorizer.called).isFalse();
    }

    @Test
    void publicAnnotationDoesNotRequireToken() throws Exception {
        StubAuthorizer authorizer = new StubAuthorizer(AuthorizationOutcome.ALLOWED);
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = new AccessControlInterceptor(authorizer).preHandle(new MockHttpServletRequest(), response,
                new HandlerMethod(new TestController(), TestController.class.getMethod("publicApi")));

        assertThat(allowed).isTrue();
        assertThat(authorizer.called).isFalse();
    }

    private MockHttpServletRequest requestWithToken() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer test-token");
        return request;
    }

    static class TestController {
        @AccessControl(permission = "order:delete")
        public void delete() {
        }

        @AccessControl
        public void read() {
        }

        @AccessControl(mode = AccessMode.PUBLIC)
        public void publicApi() {
        }
    }

    static class StubAuthorizer implements AccessControlAuthorizer {
        private final AuthorizationOutcome outcome;
        private boolean called;
        private String permission;

        StubAuthorizer(AuthorizationOutcome outcome) {
            this.outcome = outcome;
        }

        @Override
        public AuthorizationOutcome authenticate(String accessToken) {
            called = true;
            return outcome;
        }

        @Override
        public AuthorizationOutcome checkPermission(String accessToken, String permission) {
            called = true;
            this.permission = permission;
            return outcome;
        }
    }
}
