package io.github.haishishushu.authcenter.business.support.util;

import java.nio.ByteBuffer;
import java.util.UUID;

/**
 * UUID 与 16 字节二进制互转工具：用于会话 sid、审计 eventId 等随机业务标识。
 * 统一使用 UUIDv4 的紧凑二进制形式存储，不作为数据库自增主键。
 */
public final class UuidCodec {

    private UuidCodec() {
    }

    /**
     * UUID 转为 16 字节大端二进制。
     *
     * @param value UUID
     * @return 16 字节数组
     */
    public static byte[] toBytes(UUID value) {
        ByteBuffer buffer = ByteBuffer.allocate(16);
        buffer.putLong(value.getMostSignificantBits());
        buffer.putLong(value.getLeastSignificantBits());
        return buffer.array();
    }

    /**
     * 16 字节二进制还原为 UUID。
     *
     * @param bytes 16 字节数组
     * @return UUID
     */
    public static UUID toUuid(byte[] bytes) {
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        return new UUID(buffer.getLong(), buffer.getLong());
    }

    /**
     * 生成随机 UUIDv4 并返回二进制形式。
     *
     * @return 16 字节随机主键
     */
    public static byte[] randomBytes() {
        return toBytes(UUID.randomUUID());
    }
}
