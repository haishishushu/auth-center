package io.github.haishishushu.authcenter.business.auth.service;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

import javax.imageio.ImageIO;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import io.github.haishishushu.authcenter.business.support.cache.RedisKeys;
import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.secret.SecretFileSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 管理端图形验证码：SecureRandom 从 A-Z 与 0-9 生成 4 位字符并渲染为
 * 带旋转、位置扰动、干扰线和噪点的 PNG。Redis 只保存
 * HMAC-SHA-256(captchaId:code) 与来源地址指纹，TTL 由 application.yml 配置；
 * GETDEL 原子一次性消费，常量时间比较，答案永不返回前端。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CaptchaService {

    /** 验证码字符集：大写字母与数字。 */
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    /** 验证码长度。 */
    private static final int CODE_LENGTH = 4;

    /** 图片宽度（像素）。 */
    private static final int WIDTH = 132;

    /** 图片高度（像素）。 */
    private static final int HEIGHT = 44;

    /** 原子消费脚本：读取并立即删除，保证一次性使用。 */
    private static final DefaultRedisScript<String> GET_DEL_SCRIPT = new DefaultRedisScript<>("""
            local value = redis.call('GET', KEYS[1])
            if value then
                redis.call('DEL', KEYS[1])
            end
            return value
            """, String.class);

    private final StringRedisTemplate redisTemplate;
    private final AuthCenterProperties properties;
    private final SecretFileSupport secretFileSupport;

    private final SecureRandom secureRandom = new SecureRandom();

    /** 惰性加载的 HMAC 密钥（受限 Secret 文件）。 */
    private volatile byte[] hmacKey;

    /**
     * 生成验证码：返回一次性凭据与 Base64 PNG；明文答案只在返回值中，
     * 由调用方（Controller）丢弃，仅测试代码可接触。
     *
     * @param sourceAddr 来源地址（绑定校验）
     * @return 验证码凭据
     */
    public CaptchaData generate(String sourceAddr) {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(ALPHABET.charAt(secureRandom.nextInt(ALPHABET.length())));
        }
        String captchaId = UUID.randomUUID().toString();
        String answer = hmac(captchaId + ":" + code);
        String storage = answer + "|" + RedisKeys.sha256Hex(sourceAddr == null ? "" : sourceAddr);
        try {
            redisTemplate.opsForValue().set(key(captchaId), storage,
                    properties.getBff().getCaptchaTtl());
        } catch (org.springframework.dao.DataAccessException exception) {
            log.warn("Redis 不可用，验证码暂不可用");
            throw new BusinessException(50000, "系统内部错误", HttpStatus.INTERNAL_SERVER_ERROR);
        }
        return new CaptchaData(captchaId, renderPng(code.toString()),
                properties.getBff().getCaptchaTtl().toSeconds(), code.toString());
    }

    /**
     * 校验并一次性消费验证码：不存在、过期、已使用、来源不符或答案错误
     * 统一返回 400/40003，不区分具体原因。
     *
     * @param captchaId  验证码 ID
     * @param rawCode    用户输入（不区分大小写）
     * @param sourceAddr 来源地址
     */
    public void verify(String captchaId, String rawCode, String sourceAddr) {
        if (captchaId == null || captchaId.isBlank() || rawCode == null || rawCode.isBlank()) {
            throw invalid();
        }
        String storage;
        try {
            storage = redisTemplate.execute(GET_DEL_SCRIPT, java.util.List.of(key(captchaId)));
        } catch (org.springframework.dao.DataAccessException exception) {
            log.warn("Redis 不可用，验证码校验按失败处理");
            throw invalid();
        }
        if (storage == null) {
            throw invalid();
        }
        String[] parts = storage.split("\\|");
        if (parts.length != 2) {
            throw invalid();
        }
        // 来源地址指纹绑定，防止验证码跨来源挪用。
        String addrHash = RedisKeys.sha256Hex(sourceAddr == null ? "" : sourceAddr);
        if (!constantTimeEquals(parts[1], addrHash)) {
            throw invalid();
        }
        String expected = hmac(captchaId + ":" + rawCode.trim().toUpperCase(Locale.ROOT));
        if (!constantTimeEquals(parts[0], expected)) {
            throw invalid();
        }
    }

    /**
     * 渲染验证码 PNG：随机旋转、位置扰动、干扰线与噪点。
     *
     * @param code 4 位验证码
     * @return Base64 编码的 PNG
     */
    private String renderPng(String code) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(new Color(245, 248, 250));
            graphics.fillRect(0, 0, WIDTH, HEIGHT);
            // 干扰线。
            graphics.setStroke(new BasicStroke(1.4f));
            for (int i = 0; i < 3; i++) {
                graphics.setColor(randomColor(180));
                graphics.drawLine(secureRandom.nextInt(WIDTH), secureRandom.nextInt(HEIGHT),
                        secureRandom.nextInt(WIDTH), secureRandom.nextInt(HEIGHT));
            }
            // 字符：随机旋转与垂直扰动。
            Font font = new Font(Font.SANS_SERIF, Font.BOLD, 28);
            for (int i = 0; i < code.length(); i++) {
                double theta = (secureRandom.nextDouble() - 0.5) * Math.toRadians(70);
                int x = 12 + i * 28 + secureRandom.nextInt(6);
                int y = HEIGHT / 2 + 8 + secureRandom.nextInt(8) - 4;
                graphics.setColor(randomColor(90));
                graphics.rotate(theta, x, y - 10);
                graphics.setFont(font);
                graphics.drawString(String.valueOf(code.charAt(i)), x, y);
                graphics.rotate(-theta, x, y - 10);
            }
            // 噪点。
            for (int i = 0; i < 60; i++) {
                graphics.setColor(randomColor(160));
                graphics.fillRect(secureRandom.nextInt(WIDTH), secureRandom.nextInt(HEIGHT), 1, 1);
            }
        } finally {
            graphics.dispose();
        }
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return Base64.getEncoder().encodeToString(output.toByteArray());
        } catch (IOException exception) {
            throw new IllegalStateException("验证码图片渲染失败", exception);
        }
    }

    private Color randomColor(int offset) {
        return new Color(offset + secureRandom.nextInt(60),
                offset + secureRandom.nextInt(60), offset + secureRandom.nextInt(60));
    }

    /**
     * HMAC-SHA-256(captchaId:code)，密钥来自受限 Secret 文件。
     */
    private String hmac(String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacKey(), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("验证码 HMAC 计算失败", exception);
        }
    }

    private byte[] hmacKey() {
        if (hmacKey != null) {
            return hmacKey;
        }
        synchronized (this) {
            if (hmacKey != null) {
                return hmacKey;
            }
            try {
                Path file = Path.of(properties.getSecrets().getCaptchaHmacKeyFile());
                String hex;
                if (Files.exists(file)) {
                    hex = secretFileSupport.read(file);
                } else {
                    byte[] random = new byte[32];
                    secureRandom.nextBytes(random);
                    hex = HexFormat.of().formatHex(random);
                    secretFileSupport.writeAtomically(file, hex);
                }
                hmacKey = HexFormat.of().parseHex(hex);
                return hmacKey;
            } catch (IOException exception) {
                throw new IllegalStateException("验证码 HMAC 密钥读取失败", exception);
            }
        }
    }

    private String key(String captchaId) {
        return "auth:captcha:" + captchaId;
    }

    /**
     * 常量时间十六进制字符串比较。
     */
    private boolean constantTimeEquals(String left, String right) {
        if (left == null || right == null || left.length() != right.length()) {
            return false;
        }
        return java.security.MessageDigest.isEqual(
                left.getBytes(StandardCharsets.UTF_8), right.getBytes(StandardCharsets.UTF_8));
    }

    private BusinessException invalid() {
        return new BusinessException(40003, "验证码无效", HttpStatus.BAD_REQUEST);
    }

    /**
     * 验证码凭据。
     *
     * @param captchaId  验证码 ID
     * @param imageData  Base64 PNG 图片
     * @param expiresIn  有效期（秒）
     * @param code       明文答案（仅服务端内部与测试使用，Controller 不得返回）
     */
    public record CaptchaData(String captchaId, String imageData, long expiresIn, String code) {
    }
}
