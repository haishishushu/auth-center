package io.github.haishishushu.authcenter.business.auth.service;

import java.security.SecureRandom;
import java.util.HexFormat;

import org.springframework.stereotype.Service;

/**
 * API Key 生成器：SecureRandom 32 字节（256 bit 熵）编码为 64 位小写十六进制，
 * 加固定前缀 sk-，总长 67 字符；前缀只做类型识别，不提供随机性。
 */
@Service
public class ApiKeyGenerator {

    /** 固定类型前缀。 */
    public static final String KEY_PREFIX = "sk-";

    /** 完整 Key 固定长度：3 位前缀 + 64 位十六进制。 */
    public static final int KEY_LENGTH = KEY_PREFIX.length() + 64;

    /** 随机字节数，对应 256 bit 熵。 */
    private static final int RANDOM_BYTES = 32;

    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * 生成新的完整 API Key 明文。
     *
     * @return sk- 前缀的 67 位明文 Key
     */
    public String generate() {
        byte[] random = new byte[RANDOM_BYTES];
        secureRandom.nextBytes(random);
        return KEY_PREFIX + HexFormat.of().formatHex(random);
    }

    /**
     * 由完整 Key 生成脱敏提示，例如 sk-12ab34cd...90ef。
     *
     * @param apiKey 完整明文 Key
     * @return 脱敏提示
     */
    public String hintOf(String apiKey) {
        return apiKey.substring(0, 10) + "..." + apiKey.substring(apiKey.length() - 4);
    }

    /**
     * 校验 Key 外形：长度 67、sk- 前缀、后 64 位为小写十六进制。
     * 格式不符直接判定无效，不访问任何存储。
     *
     * @param apiKey 待校验 Key
     * @return 格式合法返回 true
     */
    public boolean isWellFormed(String apiKey) {
        if (apiKey == null || apiKey.length() != KEY_LENGTH || !apiKey.startsWith(KEY_PREFIX)) {
            return false;
        }
        String body = apiKey.substring(KEY_PREFIX.length());
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if ((c < '0' || c > '9') && (c < 'a' || c > 'f')) {
                return false;
            }
        }
        return true;
    }
}
