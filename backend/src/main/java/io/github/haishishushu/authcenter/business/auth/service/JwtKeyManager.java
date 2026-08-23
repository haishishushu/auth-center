package io.github.haishishushu.authcenter.business.auth.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Service;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;

import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import io.github.haishishushu.authcenter.business.support.secret.SecretFileSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * JWT RSA 密钥管理：目录为空时生成 3072 位密钥对，私钥以 AES-256-GCM
 * 加密的 PKCS#8 字节原子落盘，公钥 SPKI PEM 公开落盘；kid 取公钥
 * SHA-256 指纹的稳定十六进制前缀，可并存多个 kid 支持轮换与 JWKS 双公钥发布。
 *
 * <p>私钥加密说明：口令文件内容为 256 bit 随机值（非人类口令，无字典攻击面），
 * 经 SHA-256 单向派生为 AES-256 密钥；每个私钥文件使用独立随机 12 字节 GCM nonce，
 * 密文自带认证标签，落盘格式为 magic + nonce + ciphertext。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JwtKeyManager {

    /** 私钥密文文件后缀（AES-256-GCM 包装的 PKCS#8）。 */
    private static final String PRIVATE_SUFFIX = ".private.bin";

    /** 公钥文件后缀。 */
    private static final String PUBLIC_SUFFIX = ".public.pem";

    /** kid 保留的指纹十六进制长度，足够避免碰撞且便于文件命名。 */
    private static final int KID_HEX_LENGTH = 32;

    /** PRD 固定的 RSA 密钥长度（位）。 */
    private static final int RSA_KEY_SIZE = 3072;

    /** AES-GCM 认证标签长度（位）。 */
    private static final int GCM_TAG_BITS = 128;

    /** GCM nonce 长度（字节）：NIST 建议 12 字节。 */
    private static final int GCM_NONCE_BYTES = 12;

    /** 私钥密文文件头，用于识别本组件生成的格式。 */
    private static final byte[] FILE_MAGIC = "ACJWT1".getBytes(StandardCharsets.US_ASCII);

    /** 首次生成的私钥口令字节数。 */
    private static final int KEY_PASSWORD_BYTES = 32;

    private final AuthCenterProperties properties;
    private final SecretFileSupport secretFileSupport;

    /** 已加载的全部密钥：kid -> JWK；由 loadOrInitialize 填充。 */
    private volatile Map<String, RSAKey> keysByKid = Map.of();

    /**
     * 确保密钥材料可用：目录为空时生成新密钥对（口令文件缺失时先生成口令），
     * 目录非空时加载全部密钥。初始化与每次启动都会调用。
     *
     * @return 本次加载或生成的全部密钥
     */
    public synchronized Map<String, RSAKey> loadOrInitialize() {
        try {
            Path dir = Path.of(properties.getSecrets().getJwtKeyDir());
            Files.createDirectories(dir);
            String password = ensureKeyPassword();
            Map<String, RSAKey> loaded = new LinkedHashMap<>();
            try (Stream<Path> files = Files.list(dir)) {
                List<Path> privateFiles = files
                        .filter(path -> path.getFileName().toString().endsWith(PRIVATE_SUFFIX))
                        .sorted()
                        .toList();
                for (Path privateFile : privateFiles) {
                    String kid = privateFile.getFileName().toString().replace(PRIVATE_SUFFIX, "");
                    RSAKey jwk = loadKeyPair(privateFile, dir.resolve(kid + PUBLIC_SUFFIX), kid, password);
                    if (jwk != null) {
                        loaded.put(kid, jwk);
                    }
                }
            }
            if (loaded.isEmpty()) {
                String kid = generateAndStore(dir, password);
                loaded.put(kid, loadKeyPair(
                        dir.resolve(kid + PRIVATE_SUFFIX), dir.resolve(kid + PUBLIC_SUFFIX), kid, password));
            }
            keysByKid = Map.copyOf(loaded);
            return keysByKid;
        } catch (IOException | GeneralSecurityException | JOSEException exception) {
            throw new IllegalStateException("JWT 密钥目录初始化或加载失败：" + exception.getMessage(), exception);
        }
    }

    /**
     * @return 已加载的全部密钥
     */
    public Map<String, RSAKey> loadedKeys() {
        return keysByKid;
    }

    /**
     * 按 kid 查找密钥；未知 kid 返回 null，由验证方拒绝令牌。
     *
     * @param kid JWT Header 中的密钥标识
     * @return 对应 JWK
     */
    public RSAKey key(String kid) {
        return keysByKid.get(kid);
    }

    /**
     * 只发布公钥的 JWK 集合，供 /.well-known/jwks.json 使用；
     * 轮换期新旧公钥同时存在。
     *
     * @return 公钥列表
     */
    public List<RSAKey> publicKeys() {
        // Builder 复制时不含私钥部分，JWKS 只发布公钥。
        return keysByKid.values().stream()
                .map(key -> new RSAKey.Builder(key).build())
                .toList();
    }

    /**
     * 口令文件缺失时生成 32 字节随机口令并原子落盘；已存在则直接读取。
     */
    private String ensureKeyPassword() throws IOException {
        Path passwordFile = Path.of(properties.getSecrets().getJwtKeyPasswordFile());
        if (Files.exists(passwordFile)) {
            return secretFileSupport.read(passwordFile);
        }
        byte[] random = new byte[KEY_PASSWORD_BYTES];
        new SecureRandom().nextBytes(random);
        String value = HexFormat.of().formatHex(random);
        secretFileSupport.writeAtomically(passwordFile, value);
        return value;
    }

    /**
     * 按配置长度（不低于 3072 位下限）生成 RSA 密钥对，并以 AES-256-GCM
     * 加密 PKCS#8 / SPKI PEM 原子落盘，返回按公钥指纹生成的 kid。
     */
    private String generateAndStore(Path dir, String password)
            throws IOException, GeneralSecurityException, JOSEException {
        int configuredSize = properties.getJwt().getRsaKeySize();
        if (configuredSize < RSA_KEY_SIZE) {
            throw new GeneralSecurityException("RSA 密钥长度不得低于 3072 位，当前配置 " + configuredSize);
        }
        RSAKey newKey = new RSAKeyGenerator(configuredSize)
                .keyUse(KeyUse.SIGNATURE)
                .generate();
        RSAPublicKey publicKey = newKey.toRSAPublicKey();
        RSAPrivateKey privateKey = newKey.toRSAPrivateKey();

        String kid = fingerprintOf(publicKey.getEncoded());
        byte[] nonce = new byte[GCM_NONCE_BYTES];
        new SecureRandom().nextBytes(nonce);
        byte[] encryptedPkcs8 = encryptPkcs8(privateKey.getEncoded(), password, nonce);

        secretFileSupport.writeAtomically(dir.resolve(kid + PRIVATE_SUFFIX), encryptedPkcs8);
        secretFileSupport.writeAtomically(dir.resolve(kid + PUBLIC_SUFFIX),
                toPem("PUBLIC KEY", publicKey.getEncoded()));
        log.info("Generated new JWT signing key, kid={}", kid);
        return kid;
    }

    /**
     * 按 kid 加载一对密钥文件；公钥缺失时记录告警并跳过。
     */
    private RSAKey loadKeyPair(Path privateFile, Path publicPem, String kid, String password)
            throws IOException, GeneralSecurityException {
        if (!Files.exists(publicPem)) {
            log.warn("JWT key {} is missing public PEM, skipped", kid);
            return null;
        }
        byte[] privateEncoded = decryptPkcs8(Files.readAllBytes(privateFile), password);
        byte[] publicEncoded = parsePem(Files.readString(publicPem, StandardCharsets.UTF_8));
        RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                .generatePublic(new X509EncodedKeySpec(publicEncoded));
        RSAPrivateKey privateKey = (RSAPrivateKey) KeyFactory.getInstance("RSA")
                .generatePrivate(new PKCS8EncodedKeySpec(privateEncoded));
        return new RSAKey.Builder(publicKey).privateKey(privateKey).keyID(kid).build();
    }

    /**
     * 计算公钥编码的 SHA-256 指纹并截取稳定 kid。
     */
    private String fingerprintOf(byte[] encoded) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String hex = HexFormat.of().formatHex(digest.digest(encoded));
            return hex.substring(0, KID_HEX_LENGTH);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("JVM 缺少 SHA-256 实现", exception);
        }
    }

    /**
     * 以 AES-256-GCM 加密裸 PKCS#8：口令文件为 256 bit 随机值，经 SHA-256
     * 派生 AES-256 密钥；输出 magic + nonce + 密文（含认证标签）。
     */
    private byte[] encryptPkcs8(byte[] pkcs8, String password, byte[] nonce) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, deriveAesKey(password), new GCMParameterSpec(GCM_TAG_BITS, nonce));
        byte[] cipherText = cipher.doFinal(pkcs8);
        byte[] output = new byte[FILE_MAGIC.length + nonce.length + cipherText.length];
        System.arraycopy(FILE_MAGIC, 0, output, 0, FILE_MAGIC.length);
        System.arraycopy(nonce, 0, output, FILE_MAGIC.length, nonce.length);
        System.arraycopy(cipherText, 0, output, FILE_MAGIC.length + nonce.length, cipherText.length);
        return output;
    }

    /**
     * 解密并校验 magic 与认证标签，还原裸 PKCS#8；标签不匹配直接失败。
     */
    private byte[] decryptPkcs8(byte[] fileContent, String password) throws GeneralSecurityException {
        if (fileContent.length <= FILE_MAGIC.length + GCM_NONCE_BYTES
                || !Arrays.equals(fileContent, 0, FILE_MAGIC.length, FILE_MAGIC, 0, FILE_MAGIC.length)) {
            throw new GeneralSecurityException("私钥文件格式不合法");
        }
        byte[] nonce = Arrays.copyOfRange(fileContent, FILE_MAGIC.length, FILE_MAGIC.length + GCM_NONCE_BYTES);
        byte[] cipherText = Arrays.copyOfRange(fileContent, FILE_MAGIC.length + GCM_NONCE_BYTES, fileContent.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, deriveAesKey(password), new GCMParameterSpec(GCM_TAG_BITS, nonce));
        return cipher.doFinal(cipherText);
    }

    /**
     * 口令文件内容（256 bit 随机十六进制）经 SHA-256 派生 AES-256 密钥；
     * 口令本身是高熵随机值，无需慢哈希抵抗字典攻击。
     */
    private SecretKey deriveAesKey(String password) throws NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] keyBytes = digest.digest(password.getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(keyBytes, "AES");
    }

    /**
     * DER 转 PEM 文本。
     */
    private String toPem(String type, byte[] der) {
        StringBuilder builder = new StringBuilder();
        builder.append("-----BEGIN ").append(type).append("-----\n");
        String base64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der);
        builder.append(base64).append('\n');
        builder.append("-----END ").append(type).append("-----\n");
        return builder.toString();
    }

    /**
     * PEM 文本还原 DER。
     */
    private byte[] parsePem(String pem) {
        String body = pem.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
        return Base64.getDecoder().decode(body);
    }
}
