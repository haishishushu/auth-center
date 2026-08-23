package io.github.haishishushu.authcenter.business.auth.service;

import java.nio.charset.StandardCharsets;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 用户口令哈希组件：固定 BCrypt 强度因子 12。
 * BCrypt 只用于用户密码；超过 72 UTF-8 字节的口令直接拒绝，不做截断。
 */
@Service
public class PasswordHasher {

    /** PRD 固定的 BCrypt 成本因子。 */
    private static final int BCRYPT_STRENGTH = 12;

    /** BCrypt 算法输入上限（字节），超出必须拒绝而不是截断。 */
    private static final int MAX_RAW_LENGTH_BYTES = 72;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(BCRYPT_STRENGTH);

    /**
     * 生成 BCrypt 哈希；相同口令每次生成结果不同。
     *
     * @param rawPassword 原始口令
     * @return BCrypt 哈希
     * @throws IllegalArgumentException 口令为空或超过 72 字节
     */
    public String hash(String rawPassword) {
        validateLength(rawPassword);
        return encoder.encode(rawPassword);
    }

    /**
     * 校验原始口令与存储哈希是否匹配。
     *
     * @param rawPassword 原始口令
     * @param passwordHash 存储的 BCrypt 哈希
     * @return 匹配返回 true
     */
    public boolean matches(String rawPassword, String passwordHash) {
        if (rawPassword == null || passwordHash == null) {
            return false;
        }
        return encoder.matches(rawPassword, passwordHash);
    }

    private void validateLength(String rawPassword) {
        if (rawPassword == null || rawPassword.isEmpty()) {
            throw new IllegalArgumentException("口令不能为空");
        }
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_RAW_LENGTH_BYTES) {
            throw new IllegalArgumentException("口令超过 72 字节上限，必须拒绝而不是截断");
        }
    }
}
