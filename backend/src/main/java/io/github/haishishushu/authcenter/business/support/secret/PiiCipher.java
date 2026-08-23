package io.github.haishishushu.authcenter.business.support.secret;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Service;

import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import lombok.RequiredArgsConstructor;

/**
 * PII 应用层加密：邮箱使用 AES-256-GCM，每个值独立随机 12 字节
 * nonce，密文与 nonce 分列保存。密钥以受限 Secret 文件保存，首次访问时
 * 生成 32 字节随机密钥；密钥与密文分离，禁止进入数据库。
 */
@Service
@RequiredArgsConstructor
public class PiiCipher {

    /** GCM nonce 长度（字节）。 */
    public static final int NONCE_BYTES = 12;

    /** GCM 认证标签长度（位）。 */
    private static final int TAG_BITS = 128;

    private final AuthCenterProperties properties;
    private final SecretFileSupport secretFileSupport;

    /** 惰性加载的 AES 密钥。 */
    private volatile SecretKey cachedKey;

    /**
     * 使用指定 nonce 加密明文（每个值必须使用独立随机 nonce）。
     *
     * @param plainText 明文
     * @param nonce     12 字节随机 nonce
     * @return 纯密文（含认证标签）
     */
    public byte[] encrypt(String plainText, byte[] nonce) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(TAG_BITS, nonce));
            return cipher.doFinal(plainText.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("PII 加密失败", exception);
        }
    }

    /**
     * 解密 {@link #encrypt(String, byte[])} 输出的密文。
     *
     * @param nonce      保存的 nonce
     * @param cipherText 纯密文
     * @return 明文
     */
    public String decrypt(byte[] nonce, byte[] cipherText) {
        if (nonce == null || cipherText == null || nonce.length != NONCE_BYTES) {
            return null;
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(TAG_BITS, nonce));
            return new String(cipher.doFinal(cipherText), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("PII 解密失败", exception);
        }
    }

    /**
     * 生成独立随机 nonce。
     *
     * @return 12 字节随机 nonce
     */
    public byte[] randomNonce() {
        byte[] nonce = new byte[NONCE_BYTES];
        new SecureRandom().nextBytes(nonce);
        return nonce;
    }

    /**
     * 加载或首次生成 PII 密钥；密钥文件缺失时生成 32 字节随机密钥并原子落盘。
     */
    private SecretKey key() {
        if (cachedKey != null) {
            return cachedKey;
        }
        synchronized (this) {
            if (cachedKey != null) {
                return cachedKey;
            }
            try {
                Path file = Path.of(properties.getSecrets().getPiiKeyringFile());
                String hex;
                if (Files.exists(file)) {
                    hex = secretFileSupport.read(file);
                } else {
                    byte[] random = new byte[32];
                    new SecureRandom().nextBytes(random);
                    hex = HexFormat.of().formatHex(random);
                    secretFileSupport.writeAtomically(file, hex);
                }
                cachedKey = new SecretKeySpec(HexFormat.of().parseHex(hex), "AES");
                return cachedKey;
            } catch (IOException exception) {
                throw new IllegalStateException("PII 密钥读取失败：" + exception.getMessage(), exception);
            }
        }
    }
}
