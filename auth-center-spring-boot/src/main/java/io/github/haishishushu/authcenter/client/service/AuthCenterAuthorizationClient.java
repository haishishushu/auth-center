package io.github.haishishushu.authcenter.client.service;

import java.net.http.HttpClient;
import java.util.Map;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import io.github.haishishushu.authcenter.client.config.AuthCenterClientProperties;

/** 使用当前业务应用 API Key 调用 Auth Center 的远程鉴权客户端。 */
public class AuthCenterAuthorizationClient implements AccessControlAuthorizer {

    private static final String API_KEY_HEADER = "X-API-Key";

    /** 认证中心响应结构：{"data": {...}}。 */
    private static final ParameterizedTypeReference<Map<String, Object>> RESPONSE_BODY_TYPE =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient restClient;
    private final String apiKey;

    public AuthCenterAuthorizationClient(AuthCenterClientProperties properties, RestClient.Builder restClientBuilder) {
        requirePositive(properties.getConnectTimeout(), "connect-timeout");
        requirePositive(properties.getReadTimeout(), "read-timeout");
        // JDK HttpClient 默认不限制等待时间，鉴权热路径一旦挂起会无限占用业务线程，
        // 因此必须显式设置连接与读取超时；requestFactory 先于 baseUrl 应用。
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.getConnectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.getReadTimeout());
        this.restClient = restClientBuilder
                .requestFactory(requestFactory)
                .baseUrl(trimTrailingSlash(properties.getServerUrl()))
                .build();
        this.apiKey = properties.getApiKey();
    }

    @Override
    public AuthorizationOutcome authenticate(String accessToken) {
        try {
            ResponseEntity<Map<String, Object>> response = restClient.post().uri("/auth/introspect")
                    .header(API_KEY_HEADER, apiKey)
                    .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                    .retrieve().toEntity(RESPONSE_BODY_TYPE);
            Object data = response.getBody() == null ? null : response.getBody().get("data");
            if (data instanceof Map<?, ?> values && Boolean.TRUE.equals(values.get("active"))) {
                return AuthorizationOutcome.ALLOWED;
            }
            return AuthorizationOutcome.UNAUTHENTICATED;
        } catch (HttpClientErrorException.Unauthorized exception) {
            return AuthorizationOutcome.UNAUTHENTICATED;
        } catch (HttpClientErrorException.Forbidden exception) {
            return AuthorizationOutcome.FORBIDDEN;
        } catch (RestClientException exception) {
            return AuthorizationOutcome.UNAVAILABLE;
        }
    }

    @Override
    public AuthorizationOutcome checkPermission(String accessToken, String permission) {
        try {
            ResponseEntity<Map<String, Object>> response = restClient.post().uri("/permission/check")
                    .header(API_KEY_HEADER, apiKey)
                    .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                    .body(Map.of("permission", permission))
                    .retrieve().toEntity(RESPONSE_BODY_TYPE);
            Object data = response.getBody() == null ? null : response.getBody().get("data");
            if (data instanceof Map<?, ?> values && Boolean.TRUE.equals(values.get("hasPermission"))) {
                return AuthorizationOutcome.ALLOWED;
            }
            return AuthorizationOutcome.FORBIDDEN;
        } catch (HttpClientErrorException.Unauthorized exception) {
            return AuthorizationOutcome.UNAUTHENTICATED;
        } catch (HttpClientErrorException.Forbidden exception) {
            return AuthorizationOutcome.FORBIDDEN;
        } catch (RestClientException exception) {
            return AuthorizationOutcome.UNAVAILABLE;
        }
    }

    private String bearer(String accessToken) {
        return "Bearer " + accessToken;
    }

    private String trimTrailingSlash(String baseUrl) {
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    private void requirePositive(java.time.Duration duration, String propertyName) {
        if (duration == null || duration.isZero() || duration.isNegative()) {
            throw new IllegalArgumentException("auth-center-service." + propertyName + " 必须大于 0");
        }
    }
}
