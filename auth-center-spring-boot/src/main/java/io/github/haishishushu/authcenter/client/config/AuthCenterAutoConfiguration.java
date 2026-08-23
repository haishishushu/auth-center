package io.github.haishishushu.authcenter.client.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import io.github.haishishushu.authcenter.client.service.AccessControlAuthorizer;
import io.github.haishishushu.authcenter.client.service.AuthCenterAuthorizationClient;
import io.github.haishishushu.authcenter.client.web.AccessControlInterceptor;

/** 自动注册 Auth Center 远程鉴权客户端与 MVC 注解拦截器。 */
@AutoConfiguration
@EnableConfigurationProperties(AuthCenterClientProperties.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "auth-center-service", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AuthCenterAutoConfiguration {

    /** 兜底 RestClient.Builder：正常情况下使用方应用由 Spring Boot 自动配置提供（可经 RestClientBuilderConfigurer 定制）。 */
    @Bean
    @ConditionalOnMissingBean(RestClient.Builder.class)
    RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }

    @Bean
    @ConditionalOnMissingBean
    AccessControlAuthorizer authCenterAccessControlAuthorizer(AuthCenterClientProperties properties,
            RestClient.Builder restClientBuilder) {
        return new AuthCenterAuthorizationClient(properties, restClientBuilder);
    }

    @Bean
    @ConditionalOnMissingBean
    AccessControlInterceptor accessControlInterceptor(AccessControlAuthorizer authorizer) {
        return new AccessControlInterceptor(authorizer);
    }

    @Bean
    WebMvcConfigurer authCenterWebMvcConfigurer(AccessControlInterceptor interceptor) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                // 鉴权拦截必须最先执行，先于业务方注册的其他拦截器（如日志、国际化等）。
                registry.addInterceptor(interceptor).order(Ordered.HIGHEST_PRECEDENCE);
            }
        };
    }
}
