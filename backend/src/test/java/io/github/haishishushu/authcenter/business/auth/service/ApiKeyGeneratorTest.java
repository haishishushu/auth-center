package io.github.haishishushu.authcenter.business.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * API Key 生成规范测试：sk- 前缀、64 位小写十六进制、总长 67、
 * 每次生成不同、脱敏提示不泄漏中段。
 */
class ApiKeyGeneratorTest {

    private final ApiKeyGenerator generator = new ApiKeyGenerator();

    @Test
    void generatedKeyMatchesFixedFormat() {
        String key = generator.generate();
        assertThat(key).hasSize(67).startsWith("sk-");
        assertThat(key.substring(3)).matches("[0-9a-f]{64}");
    }

    @Test
    void generatedKeysAreUnique() {
        assertThat(generator.generate()).isNotEqualTo(generator.generate());
    }

    @Test
    void wellFormedAcceptsOnlyLowercaseHexBody() {
        assertThat(generator.isWellFormed(generator.generate())).isTrue();
        assertThat(generator.isWellFormed(null)).isFalse();
        assertThat(generator.isWellFormed("")).isFalse();
        assertThat(generator.isWellFormed("sk-short")).isFalse();
        assertThat(generator.isWellFormed("SK-" + "a".repeat(64))).isFalse();
        assertThat(generator.isWellFormed("sk-" + "A".repeat(64))).isFalse();
        assertThat(generator.isWellFormed("sk-" + "g".repeat(64))).isFalse();
        // 长度正确但含非十六进制字符。
        assertThat(generator.isWellFormed("sk-" + "z".repeat(64))).isFalse();
    }

    @Test
    void hintMasksMiddleSection() {
        String key = generator.generate();
        String hint = generator.hintOf(key);
        assertThat(hint).hasSizeLessThan(20).startsWith(key.substring(0, 10)).endsWith(key.substring(63));
        assertThat(hint).doesNotContain(key.substring(12, 60));
    }
}
