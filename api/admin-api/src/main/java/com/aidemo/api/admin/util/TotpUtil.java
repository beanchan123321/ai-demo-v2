// 增加匹配步长解析（matchedTimeStep/codeForStep/currentStep）：支撑 verifyPlain 的同窗重放拦截（COD-AUTH-05）
package com.aidemo.api.admin.util;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * TOTP（RFC 6238，基于时间的一次性密码）工具。
 * 【等保2.0 三级】双因素认证：口令 + 动态口令（TOTP），
 * 与 Google Authenticator / 阿里云 Authenticator 等标准 App 互通（SHA1/6位/30秒）。
 * 无第三方依赖：Base32 与 HMAC-SHA1 均以 JDK 实现。
 */
public final class TotpUtil {

    private static final SecureRandom RANDOM = new SecureRandom();
    /** 时间步长（秒），RFC 6238 标准 */
    private static final int TIME_STEP_SECONDS = 30;
    /** 允许的时钟偏移窗口（±1 个步长，容忍手机与服务端 30 秒内的时差） */
    private static final int VERIFY_WINDOW = 1;
    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private TotpUtil() {
    }

    /** 生成 20 字节随机密钥的 Base32 编码（32 个字符），与标准验证器 App 兼容 */
    public static String generateSecret() {
        byte[] bytes = new byte[20];
        RANDOM.nextBytes(bytes);
        return base32Encode(bytes);
    }

    /**
     * 校验动态码：与当前及前后各 1 个时间窗口比对
     */
    public static boolean verify(String base32Secret, String code) {
        return matchedTimeStep(base32Secret, code) != null;
    }

    /**
     * 解析动态码命中的时间步：与当前及前后各 1 个窗口比对，
     * 命中返回对应 counter（供 verifyPlain 做同窗重放拦截），未命中/格式非法返回 null。
     */
    public static Long matchedTimeStep(String base32Secret, String code) {
        if (base32Secret == null || code == null || !code.matches("\\d{6}")) {
            return null;
        }
        byte[] key = base32Decode(base32Secret);
        long counter = currentStep();
        for (int offset = -VERIFY_WINDOW; offset <= VERIFY_WINDOW; offset++) {
            if (String.format("%06d", generateCode(key, counter + offset)).equals(code)) {
                return counter + offset;
            }
        }
        return null;
    }

    /** 当前时间步长计数（System.currentTimeMillis()/1000/30，测试与重放窗口判断用） */
    public static long currentStep() {
        return System.currentTimeMillis() / 1000L / TIME_STEP_SECONDS;
    }

    /**
     * 指定时间步的 6 位动态码（测试构造有效码与对时排查用，与 verify 同一套 HMAC 截断逻辑）。
     */
    public static String codeForStep(String base32Secret, long step) {
        return String.format("%06d", generateCode(base32Decode(base32Secret), step));
    }

    /** 标准 otpauth:// 绑定 URI（验证器 App 扫码即识别） */
    public static String otpauthUri(String username, String base32Secret) {
        return "otpauth://totp/" + URLEncoder.encode("ai-demo:" + username, StandardCharsets.UTF_8)
                + "?secret=" + base32Secret
                + "&issuer=" + URLEncoder.encode("ai-demo", StandardCharsets.UTF_8);
    }

    /** RFC 4226 HMAC-SHA1 动态截断生成 6 位数字 */
    // S4790：RFC 4226 §5.1 规定 HOTP 计算函数为 HMAC-SHA-1，TOTP（RFC 6238）与 Google Authenticator
    // 等标准验证器 App 互通必须用 SHA1；160bit 随机密钥 + 30 秒过期 6 位截断码，不依赖 SHA1 抗碰撞性
    @SuppressWarnings("java:S4790")
    private static int generateCode(byte[] key, long counter) {
        try {
            // 【Sonar S5542 NEEDS-ACCEPT】RFC 4226 第 5.1 节强制规定 HOTP 计算函数为 HMAC-SHA-1：
            // 这是 RFC 规范要求，并非弱哈希误用。TOTP（RFC 6238）与 Google Authenticator、
            // 阿里云验证器等标准 App 互通必须使用 SHA1，替换为 SHA-256/SHA-512 将导致全部
            // 已绑定验证器失效（RFC 6238 第 5 节允许的 SHA256/512 变体不被主流验证器默认支持）。
            // 密钥为 160bit 随机值、6 位截断码单步 30 秒过期，不依赖 SHA1 抗碰撞性。
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(new byte[]{
                    (byte) (counter >>> 56), (byte) (counter >>> 48), (byte) (counter >>> 40), (byte) (counter >>> 32),
                    (byte) (counter >>> 24), (byte) (counter >>> 16), (byte) (counter >>> 8), (byte) counter});
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24) | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8) | (hash[offset + 3] & 0xFF);
            return binary % 1_000_000;
        } catch (Exception e) {
            throw new IllegalStateException("TOTP 计算失败", e);
        }
    }

    private static String base32Encode(byte[] data) {
        StringBuilder sb = new StringBuilder();
        int buffer = 0;
        int bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bits += 8;
            while (bits >= 5) {
                sb.append(BASE32_ALPHABET.charAt((buffer >> (bits - 5)) & 0x1F));
                bits -= 5;
            }
        }
        if (bits > 0) {
            sb.append(BASE32_ALPHABET.charAt((buffer << (5 - bits)) & 0x1F));
        }
        return sb.toString();
    }

    private static byte[] base32Decode(String base32) {
        String s = base32.replace("=", "").toUpperCase(java.util.Locale.ROOT);
        int buffer = 0;
        int bits = 0;
        byte[] out = new byte[s.length() * 5 / 8];
        int idx = 0;
        for (char c : s.toCharArray()) {
            int val = BASE32_ALPHABET.indexOf(c);
            if (val < 0) {
                throw new IllegalArgumentException("非法 Base32 字符: " + c);
            }
            buffer = (buffer << 5) | val;
            bits += 5;
            if (bits >= 8) {
                out[idx++] = (byte) ((buffer >> (bits - 8)) & 0xFF);
                bits -= 8;
            }
        }
        return Arrays.copyOf(out, idx);
    }
}
