package io.github.haishishushu.authcenter.business.support.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import jakarta.annotation.PostConstruct;

import org.springframework.boot.context.properties.ConfigurationProperties;

import lombok.Getter;
import lombok.Setter;

/**
 * 鉴权中台自有配置参数；真实密钥一律通过受限 Secret 文件注入，
 * 本配置只保存路径和非敏感运行参数。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "auth-center")
public class AuthCenterProperties {

    /** 受限 Secret 文件路径配置。 */
    private Secrets secrets = new Secrets();

    /** JWT 签发与验证参数。 */
    private Jwt jwt = new Jwt();

    /** API Key 三级鉴权缓存参数。 */
    private ApiKey apiKey = new ApiKey();

    /** 管理前端 BFF 会话参数。 */
    private Bff bff = new Bff();

    /**
     * 统一相对密钥路径的基准目录，避免从仓库根目录执行 Jar 与在 backend
     * 模块中运行 Maven 时，因工作目录不同而读取到两套密钥文件。
     */
    @PostConstruct
    void resolveRelativeSecretPaths() {
        Path workingDirectory = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Path backendDirectory = workingDirectory.resolve("backend");
        Path baseDirectory = Files.isDirectory(backendDirectory.resolve("data"))
                ? backendDirectory
                : workingDirectory;

        secrets.setAdminApiKeyFile(resolvePath(secrets.getAdminApiKeyFile(), baseDirectory));
        secrets.setJwtKeyDir(resolvePath(secrets.getJwtKeyDir(), baseDirectory));
        secrets.setJwtKeyPasswordFile(resolvePath(secrets.getJwtKeyPasswordFile(), baseDirectory));
        secrets.setPiiKeyringFile(resolvePath(secrets.getPiiKeyringFile(), baseDirectory));
        secrets.setCaptchaHmacKeyFile(resolvePath(secrets.getCaptchaHmacKeyFile(), baseDirectory));
    }

    private static String resolvePath(String configuredPath, Path baseDirectory) {
        Path path = Path.of(configuredPath);
        return (path.isAbsolute() ? path : baseDirectory.resolve(path)).normalize().toString();
    }

    /** 受限 Secret 文件位置。 */
    @Getter
    @Setter
    public static class Secrets {

        /** 保留管理 API Key 明文文件，仅服务端 BFF 读取。 */
        private String adminApiKeyFile = "./data/secrets/admin-api-key";

        /** JWT RSA 密钥目录，可并存多个 kid 支持轮换。 */
        private String jwtKeyDir = "./data/secrets/jwt";

        /** 私钥 PKCS#8 加密口令文件，与私钥分开保存。 */
        private String jwtKeyPasswordFile = "./data/secrets/jwt-key-password";

        /** PII（邮箱）AES-256-GCM 版本化密钥环文件。 */
        private String piiKeyringFile = "./data/secrets/pii-keyring";

        /** 图形验证码 HMAC-SHA-256 密钥文件，与验证码数据分离保存。 */
        private String captchaHmacKeyFile = "./data/secrets/captcha-hmac-key";

    }

    /** JWT 签发参数，取值与 PRD 固定规则一致。 */
    @Getter
    @Setter
    public static class Jwt {

        /** JWT iss 声明固定值。 */
        private String issuer = "auth-center";

        /** RSA 密钥长度，至少 3072 位。 */
        private int rsaKeySize = 3072;

        /** 访问令牌有效期。 */
        private Duration accessTokenTtl = Duration.ofHours(2);

        /** 刷新令牌有效期上限。 */
        private Duration refreshTokenTtl = Duration.ofDays(7);

        /** 会话绝对有效期，刷新不得延长。 */
        private Duration sessionAbsoluteTtl = Duration.ofDays(7);

        /** 验证允许的时钟偏差。 */
        private Duration clockSkew = Duration.ofSeconds(60);
    }

    /** API Key 缓存链路参数。 */
    @Getter
    @Setter
    public static class ApiKey {

        /** L1 进程内正向缓存 TTL。 */
        private Duration l1Ttl = Duration.ofSeconds(3);

        /** L1 最大条目数。 */
        private long l1MaxEntries = 10_000;

        /** L2 Redis 正向缓存基础 TTL，实际写入时带正负 10% 抖动。 */
        private Duration l2Ttl = Duration.ofMinutes(5);

        /** 不存在 Key 的负缓存 TTL。 */
        private Duration negativeTtl = Duration.ofSeconds(10);

        /** 禁用/物理删除拒绝墓碑 TTL。 */
        private Duration tombstoneTtl = Duration.ofHours(24);
    }

    /** 管理前端 BFF 会话参数；Cookie Path 前缀与 Nginx /api 代理规则对应。 */
    @Getter
    @Setter
    public static class Bff {

        /** 访问令牌 Cookie 名称。 */
        private String accessTokenCookie = "AUTH_CENTER_ACCESS_TOKEN";

        /** 刷新令牌 Cookie 名称。 */
        private String refreshTokenCookie = "AUTH_CENTER_REFRESH_TOKEN";

        /** CSRF Token Cookie 名称（唯一允许 HttpOnly=false）。 */
        private String csrfCookie = "XSRF-TOKEN";

        /** Cookie Path 前缀；生产经 Nginx /api 反代，直连部署可改为 /。 */
        private String cookiePathPrefix = "/api";

        /** Cookie 是否强制 Secure；生产必须 true，开发 HTTP 环境可显式关闭。 */
        private boolean cookieSecure = false;

        /** 允许的浏览器来源（scheme://host:port）；为空表示仅允许同源。 */
        private java.util.List<String> allowedOrigins = java.util.List.of();

        /** 图形验证码 TTL。 */
        private Duration captchaTtl = Duration.ofSeconds(30);

        /** 是否启用管理端图形验证码。 */
        private boolean captchaEnabled = true;

        /** CSRF Token TTL。 */
        private Duration csrfTtl = Duration.ofHours(2);
    }
}
