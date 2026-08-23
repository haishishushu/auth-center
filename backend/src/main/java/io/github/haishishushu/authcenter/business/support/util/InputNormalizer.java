package io.github.haishishushu.authcenter.business.support.util;

import java.util.Locale;
import java.util.regex.Pattern;

import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 管理接口输入规范化：所有规则与 PRD 4.5 输入规范化一致，
 * 非法输入统一按 40001 拒绝，禁止把未规范化值直接写入数据库。
 */
public final class InputNormalizer {

    /** 用户名：3 至 50 位小写字母、数字及 @._- 。 */
    private static final Pattern USERNAME_PATTERN = Pattern.compile("[a-z0-9@._-]{3,50}");

    /** 应用/角色编码：大写字母开头，3 至 50 位大写字母、数字、下划线。 */
    private static final Pattern UPPER_CODE_PATTERN = Pattern.compile("[A-Z][A-Z0-9_]{2,49}");

    /** 权限标识：小写段以冒号分隔，总长度不超过 100。 */
    private static final Pattern PERMISSION_CODE_PATTERN =
            Pattern.compile("[a-z][a-z0-9-]*(?::[a-z][a-z0-9-]*)+");

    /** 密码长度下限（字符）。 */
    public static final int PASSWORD_MIN_CHARS = 12;

    /** 密码长度上限（字符）。 */
    public static final int PASSWORD_MAX_CHARS = 64;

    private InputNormalizer() {
    }

    /**
     * 规范化用户名：去首尾空格并按 Locale.ROOT 转小写。
     *
     * @param raw 原始输入
     * @return 规范化用户名
     */
    public static String normalizeUsername(String raw) {
        String normalized = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!USERNAME_PATTERN.matcher(normalized).matches()) {
            throw badRequest();
        }
        return normalized;
    }

    /**
     * 规范化应用或角色编码：去空格并转大写。
     *
     * @param raw 原始输入
     * @return 规范化编码
     */
    public static String normalizeUpperCode(String raw) {
        String normalized = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!UPPER_CODE_PATTERN.matcher(normalized).matches()) {
            throw badRequest();
        }
        return normalized;
    }

    /**
     * 规范化权限标识：去空格并转小写，必须至少包含一个冒号分隔段。
     *
     * @param raw 原始输入
     * @return 规范化权限标识
     */
    public static String normalizePermissionCode(String raw) {
        String normalized = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 100 || !PERMISSION_CODE_PATTERN.matcher(normalized).matches()) {
            throw badRequest();
        }
        return normalized;
    }

    /**
     * 校验密码策略：12 至 64 个字符，UTF-8 不超过 72 字节。
     *
     * @param rawPassword 原始密码
     */
    public static void validatePassword(String rawPassword) {
        if (rawPassword == null || rawPassword.length() < PASSWORD_MIN_CHARS
                || rawPassword.length() > PASSWORD_MAX_CHARS) {
            throw badRequest();
        }
        if (rawPassword.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw badRequest();
        }
    }

    /**
     * 清理名称或描述：去首尾空格并拒绝控制字符，空串归一为 null。
     *
     * @param raw   原始输入
     * @param maxLen 最大长度
     * @return 清理后的文本；空白返回 null
     */
    public static String cleanText(String raw, int maxLen) {
        if (raw == null) {
            return null;
        }
        String cleaned = raw.trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        if (cleaned.length() > maxLen || cleaned.chars().anyMatch(c -> c < 0x20 || c == 0x7F)) {
            throw badRequest();
        }
        return cleaned;
    }

    /**
     * 校验必填文本（如名称）并保证非空。
     *
     * @param raw    原始输入
     * @param maxLen 最大长度
     * @return 清理后的文本
     */
    public static String requireText(String raw, int maxLen) {
        String cleaned = cleanText(raw, maxLen);
        if (cleaned == null) {
            throw badRequest();
        }
        return cleaned;
    }

    private static BusinessException badRequest() {
        return new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
    }
}
