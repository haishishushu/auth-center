package io.github.haishishushu.authcenter.api.auth.controller;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;

import io.github.haishishushu.authcenter.business.auth.service.JwtKeyManager;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/**
 * 公钥发现端点：只发布 RSA 公钥（含 kid 与 alg），供业务服务本地验签；
 * 轮换期新旧公钥同时发布。该端点在公开白名单内。
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "外部-公钥发现", description = "JWKS 公钥集")
public class JwksController {

    /** JWKS 缓存时间，兼顾轮换后的公钥生效速度。 */
    private static final String CACHE_CONTROL = "public, max-age=300";

    private final JwtKeyManager jwtKeyManager;

    /**
     * @return 当前全部验签公钥
     */
    @GetMapping(value = "/.well-known/jwks.json", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "获取验签公钥集", description = "只含公钥；轮换期新旧并存")
    public ResponseEntity<String> jwks() {
        List<JWK> keys = new ArrayList<>(jwtKeyManager.publicKeys());
        JWKSet jwkSet = new JWKSet(keys);
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, CACHE_CONTROL)
                .body(jwkSet.toString());
    }
}
