package io.github.haishishushu.authcenter.business.support.util;

/** IPv4 地址校验与规范化工具。 */
public final class Ipv4Address {

    private static final String IPV4_LOOPBACK = "127.0.0.1";

    private Ipv4Address() {
    }

    /**
     * 返回规范化 IPv4 地址；空值或非 IPv4 地址返回 {@code null}。
     * 记录审计日志时使用本方法，不能因客户端地址为 IPv6 而影响正常业务。
     *
     * @param raw 原始地址
     * @return 有效 IPv4 地址，或 {@code null}
     */
    public static String validOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if ("::1".equals(value) || "0:0:0:0:0:0:0:1".equals(value)) {
            return IPV4_LOOPBACK;
        }
        if (value.isEmpty() || !isValid(value)) {
            return null;
        }
        return value;
    }

    /**
     * 校验筛选条件中的 IPv4 地址；空值保持为空，非法格式直接拒绝。
     *
     * @param raw 原始地址
     * @return 有效 IPv4 地址，或 {@code null}
     * @throws IllegalArgumentException 地址格式非法
     */
    public static String requireValidOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (!isValid(value)) {
            throw new IllegalArgumentException("请求 IP 地址必须为 IPv4 格式");
        }
        return value;
    }

    /**
     * 判断是否为标准点分十进制 IPv4 地址。
     *
     * @param value 待校验地址
     * @return 是否有效
     */
    public static boolean isValid(String value) {
        String[] parts = value.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3 || !part.chars().allMatch(Character::isDigit)) {
                return false;
            }
            try {
                int number = Integer.parseInt(part);
                if (number > 255) {
                    return false;
                }
            } catch (NumberFormatException exception) {
                return false;
            }
        }
        return true;
    }
}
