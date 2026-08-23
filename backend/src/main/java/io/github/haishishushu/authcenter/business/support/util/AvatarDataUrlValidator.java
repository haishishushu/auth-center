package io.github.haishishushu.authcenter.business.support.util;

import java.util.Base64;
import java.util.Set;

import org.springframework.http.HttpStatus;

import io.github.haishishushu.authcenter.business.support.exception.BusinessException;

/**
 * 头像 Data URL 校验器：统一限制客户端声明的图片格式与原图大小，
 * 避免各用户资料入口采用不同的校验规则。按当前产品策略不校验文件签名，
 * 因此仅依赖 MIME 白名单和浏览器图片解码能力。
 */
public final class AvatarDataUrlValidator {

    /** 头像原始图片大小上限。 */
    private static final int MAX_AVATAR_BYTES = 10 * 1024 * 1024;

    /** 10 MB 图片编码为 Base64 后的最大字符长度（含 Data URL 头）。 */
    private static final int MAX_AVATAR_DATA_URL_LENGTH = 14_000_000;

    /** 仅允许浏览器可安全直接展示的栅格图片，明确排除 SVG。 */
    private static final Set<String> ALLOWED_AVATAR_HEADERS = Set.of(
            "data:image/png;base64,", "data:image/jpeg;base64,", "data:image/jpg;base64,",
            "data:image/pjpeg;base64,", "data:image/webp;base64,");

    private AvatarDataUrlValidator() {
    }

    /**
     * 校验并规范化头像 Data URL。
     *
     * @param avatarBase64 头像 Data URL；null 或空串表示清空头像
     * @return 可持久化的 Data URL，清空时返回 null
     */
    public static String normalize(String avatarBase64) {
        if (avatarBase64 == null || avatarBase64.isBlank()) {
            return null;
        }
        if (avatarBase64.length() > MAX_AVATAR_DATA_URL_LENGTH) {
            throw invalidAvatar();
        }
        int separatorIndex = avatarBase64.indexOf(',');
        String header = separatorIndex < 0 ? null : avatarBase64.substring(0, separatorIndex + 1);
        if (header == null || !ALLOWED_AVATAR_HEADERS.contains(header)) {
            throw invalidAvatar();
        }
        String base64Payload = avatarBase64.substring(separatorIndex + 1);
        try {
            byte[] imageBytes = Base64.getDecoder().decode(base64Payload);
            if (imageBytes.length == 0 || imageBytes.length > MAX_AVATAR_BYTES) {
                throw invalidAvatar();
            }
        } catch (IllegalArgumentException exception) {
            throw invalidAvatar();
        }
        return canonicalHeader(header) + base64Payload;
    }

    /** JPG 非标准 MIME 别名统一按 IANA 标准 image/jpeg 持久化。 */
    private static String canonicalHeader(String header) {
        return switch (header) {
            case "data:image/jpg;base64,", "data:image/pjpeg;base64," -> "data:image/jpeg;base64,";
            default -> header;
        };
    }

    private static BusinessException invalidAvatar() {
        return new BusinessException(40001, "头像仅支持 JPG/JPEG、PNG、WebP 格式，且不能超过 10 MB",
                HttpStatus.BAD_REQUEST);
    }
}
