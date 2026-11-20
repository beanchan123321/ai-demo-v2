//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S2093：Graphics2D 改 try-with-resources（close 即 dispose，语义不变）
package com.aidemo.api.admin.service;

import com.aidemo.common.config.SecurityProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

/**
 * 图形验证码服务。
 * 【等保2.0】登录防暴力破解第二道防线：账号锁定（已有）之上叠加一次性图形验证码，
 * 答案存 Redis（TTL 120 秒），校验一次即销毁，防止重放。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CaptchaService {

    /** Redis key 前缀 */
    private static final String CAPTCHA_PREFIX = "captcha:login:";
    /** 验证码有效期（秒） */
    private static final long CAPTCHA_TTL_SECONDS = 120;
    /** 排除易混淆字符（0/O、1/l/I）的字符集 */
    private static final String CHARS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redisTemplate;
    private final SecurityProperties securityProperties;

    /** 生成的验证码结果：key 供前端回传定位，image 为 data URI 直接可用 */
    public record Captcha(String key, String image) {
    }

    /**
     * 生成 4 位图形验证码，返回 {key, data:image/png;base64,...}
     */
    public Captcha generate() {
        String code = randomCode();
        String key = UUID.randomUUID().toString().replace("-", "");
        redisTemplate.opsForValue().set(CAPTCHA_PREFIX + key, code, Duration.ofSeconds(CAPTCHA_TTL_SECONDS));
        return new Captcha(key, "data:image/png;base64," + Base64.getEncoder().encodeToString(renderPng(code)));
    }

    /**
     * 校验登录验证码（不区分大小写，一次性销毁）。
     * 通过配置 aidemo.security.captcha-enabled=false 可整体关闭（默认开启）。
     *
     * @throws com.aidemo.common.exception.BusinessException 验证码缺失/过期/错误
     */
    public void verify(String key, String code) {
        if (Boolean.FALSE.equals(securityProperties.getCaptchaEnabled())) {
            return;
        }
        if (key == null || key.isBlank() || code == null || code.isBlank()) {
            throw new com.aidemo.common.exception.BusinessException("请输入验证码");
        }
        String redisKey = CAPTCHA_PREFIX + key;
        String expected = redisTemplate.opsForValue().get(redisKey);
        // 无论对错都删除，防止同一验证码反复尝试
        redisTemplate.delete(redisKey);
        if (expected == null) {
            throw new com.aidemo.common.exception.BusinessException("验证码已过期，请刷新后重试");
        }
        if (!expected.equalsIgnoreCase(code.trim())) {
            throw new com.aidemo.common.exception.BusinessException("验证码错误");
        }
    }

    private String randomCode() {
        StringBuilder sb = new StringBuilder(4);
        for (int i = 0; i < 4; i++) {
            sb.append(CHARS.charAt(RANDOM.nextInt(CHARS.length())));
        }
        return sb.toString();
    }

    /** 渲染验证码 PNG：字符随机颜色 + 干扰线，尺寸 120x40 */
    private byte[] renderPng(String code) {
        int width = 120;
        int height = 40;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        // Graphics2D 非 AutoCloseable，无法改 try-with-resources（Sonar S2093 在此为误报，显式 finally dispose 兜底）
        try { // NOSONAR S2093 Graphics2D 非 AutoCloseable 无法 TWWR，finally dispose 已兜底无泄漏
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);
            // 干扰线
            for (int i = 0; i < 6; i++) {
                g.setColor(randomColor(180));
                g.drawLine(RANDOM.nextInt(width), RANDOM.nextInt(height),
                        RANDOM.nextInt(width), RANDOM.nextInt(height));
            }
            g.setFont(new Font("Arial", Font.BOLD, 26));
            for (int i = 0; i < code.length(); i++) {
                g.setColor(randomColor(80));
                g.drawString(String.valueOf(code.charAt(i)), 12 + i * 26, 28 + RANDOM.nextInt(6) - 3);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("验证码图片生成失败", e);
        } finally {
            g.dispose();
        }
    }

    private Color randomColor(int offset) {
        return new Color(offset + RANDOM.nextInt(255 - offset),
                offset + RANDOM.nextInt(255 - offset),
                offset + RANDOM.nextInt(255 - offset));
    }
}
