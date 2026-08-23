package io.github.haishishushu.authcenter.business.support.cache;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Redis Key 统一约定：所有键值只保存可重建临时状态，
 * 缓存键使用 SHA-256 指纹时不得包含完整明文凭证。
 */
public final class RedisKeys {

    /** API Key 元数据缓存前缀，后接 keyHash。 */
    public static final String API_KEY_PREFIX = "auth:api-key:";

    /** 应用级拒绝标记前缀，后接 appId。 */
    public static final String APP_DENY_PREFIX = "auth:app-deny:";

    /** 会话状态缓存前缀，后接 sid 十六进制。 */
    public static final String SESSION_PREFIX = "auth:session:";

    private RedisKeys() {
    }

    /**
     * API Key 元数据缓存键。
     *
     * @param keyHash API Key 的 SHA-256 指纹
     * @return 缓存键
     */
    public static String apiKey(String keyHash) {
        return API_KEY_PREFIX + keyHash;
    }

    /**
     * 应用级拒绝标记键。
     *
     * @param appId 应用 ID
     * @return 缓存键
     */
    public static String appDeny(long appId) {
        return APP_DENY_PREFIX + appId;
    }

    /**
     * 会话状态缓存键。
     *
     * @param sid 会话 ID 的十六进制形式
     * @return 缓存键
     */
    public static String session(String sid) {
        return SESSION_PREFIX + sid;
    }

    /**
     * 计算文本的 SHA-256 十六进制指纹（64 位小写）。
     *
     * @param value 原文
     * @return 十六进制指纹
     */
    public static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("JVM 缺少 SHA-256 实现", exception);
        }
    }
}
