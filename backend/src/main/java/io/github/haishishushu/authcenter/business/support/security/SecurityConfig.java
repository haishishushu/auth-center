package io.github.haishishushu.authcenter.business.support.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.session.DisableEncodeUrlFilter;

import lombok.RequiredArgsConstructor;

/**
 * HTTP 安全过滤链：公开白名单仅健康探针与 JWKS；业务路径（/auth/**、
 * /permission/**、/admin/**、/internal/**）由 API Key 准入过滤器和对应的
 * scope/JWT 校验执行认证，其余未列出的路径默认拒绝。
 */
@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
public class SecurityConfig {

    /** 供进程守护工具判断服务是否存活的公开路径。 */
    private static final String LIVENESS_PATH = "/actuator/health/liveness";

    /** 供反向代理判断服务是否可以接收流量的公开路径。 */
    private static final String READINESS_PATH = "/actuator/health/readiness";

    /** 公钥发现端点，业务服务据此本地验签。 */
    private static final String JWKS_PATH = "/.well-known/jwks.json";

    /** Knife4j / OpenAPI 文档页面与静态资源路径，仅用于开发调试接口契约。 */
    private static final String[] API_DOC_PATHS = {
            "/docs.html",
            "/doc.html",
            "/swagger-ui.html",
            "/swagger-ui/**",
            "/v3/api-docs/**",
            "/webjars/**",
            "/favicon.ico"
    };

    private final ApiKeyAdmissionFilter apiKeyAdmissionFilter;
    private final JwtVerificationFilter jwtVerificationFilter;
    private final BffAdminAdapterFilter bffAdminAdapterFilter;
    private final CsrfOriginFilter csrfOriginFilter;
    private final SecurityErrorWriter securityErrorWriter;

    /**
     * 仅当 OpenAPI 文档启用（开发环境）时才放行文档路径；生产 profile 通过
     * springdoc.api-docs.enabled=false 关闭后，文档路径落入默认拒绝。
     */
    @Value("${springdoc.api-docs.enabled:true}")
    private boolean apiDocsEnabled;

    /**
     * 构建无状态安全过滤链：BFF 管理适配与 CSRF/Origin 校验最先执行，
     * 随后是 API Key 准入与 JWT 三层验证过滤器，由它们完成认证，
     * Security 本体只保留默认拒绝兜底。
     *
     * @param http Spring Security HTTP 配置入口
     * @return 应用安全过滤链
     * @throws Exception 安全配置构建失败
     */
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(securityErrorWriter)
                        .accessDeniedHandler(securityErrorWriter))
                // 业务路径的认证由自定义过滤器完成；白名单必须显式列出。
                .authorizeHttpRequests(authorize -> {
                    authorize.requestMatchers(LIVENESS_PATH, READINESS_PATH, JWKS_PATH).permitAll();
                    // 文档页面与契约 JSON 仅在文档开关开启（开发环境）时放行。
                    if (apiDocsEnabled) {
                        authorize.requestMatchers(API_DOC_PATHS).permitAll();
                    }
                    authorize.requestMatchers("/auth/**", "/permission/**", "/admin/**", "/bff/**",
                                    "/internal/**").permitAll()
                            .anyRequest().denyAll();
                })
                .addFilterBefore(csrfOriginFilter, DisableEncodeUrlFilter.class)
                .addFilterBefore(bffAdminAdapterFilter, DisableEncodeUrlFilter.class)
                .addFilterBefore(apiKeyAdmissionFilter, DisableEncodeUrlFilter.class)
                .addFilterBefore(jwtVerificationFilter, DisableEncodeUrlFilter.class);

        return http.build();
    }

    /**
     * BFF 管理适配过滤器只挂在安全过滤链内，禁止 Servlet 容器重复注册。
     *
     * @param filter BFF 管理适配过滤器
     * @return 禁用自动注册的注册项
     */
    @Bean
    FilterRegistrationBean<BffAdminAdapterFilter> bffAdapterFilterRegistration(BffAdminAdapterFilter filter) {
        FilterRegistrationBean<BffAdminAdapterFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /**
     * 禁止 CSRF/Origin 校验过滤器被容器重复注册。
     *
     * @param filter CSRF/Origin 校验过滤器
     * @return 禁用自动注册的注册项
     */
    @Bean
    FilterRegistrationBean<CsrfOriginFilter> csrfOriginFilterRegistration(CsrfOriginFilter filter) {
        FilterRegistrationBean<CsrfOriginFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /**
     * 两个业务过滤器只挂在安全过滤链内，禁止 Servlet 容器重复注册。
     *
     * @param filter API Key 准入过滤器
     * @return 禁用自动注册的注册项
     */
    @Bean
    FilterRegistrationBean<ApiKeyAdmissionFilter> apiKeyFilterRegistration(ApiKeyAdmissionFilter filter) {
        FilterRegistrationBean<ApiKeyAdmissionFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /**
     * 禁止 JWT 验证过滤器被容器重复注册。
     *
     * @param filter JWT 验证过滤器
     * @return 禁用自动注册的注册项
     */
    @Bean
    FilterRegistrationBean<JwtVerificationFilter> jwtFilterRegistration(JwtVerificationFilter filter) {
        FilterRegistrationBean<JwtVerificationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
