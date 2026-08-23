package io.github.haishishushu.authcenter.business.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * BCrypt 口令策略：强度 12、相同口令哈希不同、超长口令拒绝。
 */
class PasswordHasherTest {

    private final PasswordHasher passwordHasher = new PasswordHasher();

    /** 相同口令两次生成的哈希不同，但均能通过 matches 验证。 */
    @Test
    void samePasswordProducesDifferentButMatchingHashes() {
        String first = passwordHasher.hash("s3cret-Passw0rd!");
        String second = passwordHasher.hash("s3cret-Passw0rd!");
        assertThat(first).isNotEqualTo(second);
        assertThat(passwordHasher.matches("s3cret-Passw0rd!", first)).isTrue();
        assertThat(passwordHasher.matches("s3cret-Passw0rd!", second)).isTrue();
        assertThat(passwordHasher.matches("wrong-password", first)).isFalse();
    }

    /** 哈希格式带 BCrypt 强度因子 12（$2a$12$...）。 */
    @Test
    void hashUsesConfiguredStrength() {
        assertThat(passwordHasher.hash("any-password"))
                .startsWith("$2a$12$");
    }

    /** UTF-8 超过 72 字节的口令必须被拒绝而不是截断。 */
    @Test
    void rejectsPasswordLongerThan72Bytes() {
        StringBuilder ascii = new StringBuilder();
        for (int i = 0; i < 73; i++) {
            ascii.append('a');
        }
        assertThatThrownBy(() -> passwordHasher.hash(ascii.toString()))
                .isInstanceOf(IllegalArgumentException.class);

        // 中文每字符 3 字节：25 个中文字符即 75 字节。
        StringBuilder chinese = new StringBuilder();
        for (int i = 0; i < 25; i++) {
            chinese.append('密');
        }
        assertThatThrownBy(() -> passwordHasher.hash(chinese.toString()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** 空口令与空哈希安全返回失败，不产生哈希。 */
    @Test
    void nullOrEmptyInputsAreRejectedSafely() {
        assertThatThrownBy(() -> passwordHasher.hash(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> passwordHasher.hash(""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(passwordHasher.matches(null, "$2a$12$x")).isFalse();
        assertThat(passwordHasher.matches("x", null)).isFalse();
    }
}
