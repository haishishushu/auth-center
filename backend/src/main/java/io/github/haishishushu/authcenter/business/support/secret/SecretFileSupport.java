package io.github.haishishushu.authcenter.business.support.secret;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;

import org.springframework.stereotype.Service;

/**
 * 受限 Secret 文件支撑：负责原子落盘、属主权限收紧和 SHA-256 指纹计算。
 * 首次初始化按“临时文件 + 原子重命名”写入，避免半截文件被后续启动误读。
 */
@Service
public class SecretFileSupport {

    /** POSIX 系统上 Secret 文件只允许运行账号读写。 */
    private static final Set<PosixFilePermission> OWNER_ONLY =
            PosixFilePermissions.fromString("rw-------");

    /**
     * 以原子方式写入 Secret 文件：先写同目录临时文件并收紧权限，再原子重命名。
     * 注意：目标文件已存在时会被覆盖（REPLACE_EXISTING）；是否允许覆盖由
     * 调用方自行预检（如 Files.exists 判断后决定复用），多实例并发初始化
     * 写同一目标时以最后一次写入为准。
     *
     * @param target  目标文件路径
     * @param content 明文内容
     * @throws IOException 写入或重命名失败
     */
    public void writeAtomically(Path target, String content) throws IOException {
        writeAtomically(target, content.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 以原子方式写入二进制 Secret 文件（如加密私钥），权限策略与文本版一致。
     *
     * @param target  目标文件路径
     * @param content 二进制内容
     * @throws IOException 写入或重命名失败
     */
    public void writeAtomically(Path target, byte[] content) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        FileAttribute<?>[] attributes = ownerOnlyAttributes();
        Path temp = Files.createTempFile(parent, "secret-", ".tmp", attributes);
        try {
            Files.write(temp, content);
            restrictToOwner(temp);
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /**
     * 读取 Secret 文件全部内容。
     *
     * @param file Secret 文件
     * @return 去除首尾空白后的内容
     * @throws IOException 读取失败
     */
    public String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8).trim();
    }

    /**
     * 计算内容的 SHA-256 十六进制指纹（64 位小写）。
     *
     * @param content 原文
     * @return 十六进制指纹
     */
    public String sha256Hex(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("JVM 缺少 SHA-256 实现", exception);
        }
    }

    /**
     * 校验文件未对其他账号开放；POSIX 系统检查显式权限位，Windows 仅做存在性检查。
     *
     * @param file Secret 文件
     * @return 权限安全返回 true
     * @throws IOException 读取属性失败
     */
    public boolean isPermissionRestricted(Path file) throws IOException {
        if (!Files.exists(file)) {
            return false;
        }
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(file);
            return permissions.equals(OWNER_ONLY);
        }
        return true;
    }

    private FileAttribute<?>[] ownerOnlyAttributes() {
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            return new FileAttribute<?>[]{PosixFilePermissions.asFileAttribute(OWNER_ONLY)};
        }
        return new FileAttribute<?>[0];
    }

    private void restrictToOwner(Path file) throws IOException {
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(file, OWNER_ONLY);
        }
    }
}
