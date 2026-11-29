package com.aidemo.common.util;

import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * 敏感字段加解密工具（落库加密 / 使用时解密）。
 *
 * <p>背景：通知渠道、数据源等配置里的 password / accessKeySecret / webhookUrl 等此前以明文存库，
 * 只要拿到数据库读权限或备份文件就能直接使用这些凭据。本工具统一采用 SM4/CBC/PKCS5Padding +
 * 每次随机 IV 加密，密文带 {@code ENCv1:} 前缀，便于与历史明文共存（读取时无前缀按明文处理）。</p>
 *
 * <p>密钥长度为 16 字节，支持三种写法：32 位 hex（与 compose 里 SM4_KEY 一致）、16 字节 Base64、
 * 16 字符原文。密钥一旦更换，历史密文将无法解密，必须同步重新加密。</p>
 */
@Slf4j
public final class SecretCrypto {

    /** 密文标记前缀：同时用于识别「已加密」与兼容「历史明文」 */
    public static final String PREFIX = "ENCv1:";

    private static final int KEY_LENGTH = 16;
    /** hex 字符串中每字节占两个字符 */
    private static final int HEX_CHARS_PER_BYTE = 2;
    /** 单次位移包含的 hex 字符数（两位 hex = 一个字节） */
    private static final int HEX_SHIFT_BITS = 4;
    /** 合法 32 位 hex 密钥形态 */
    private static final Pattern HEX_KEY_PATTERN = Pattern.compile("[0-9a-fA-F]{32}");

    private final String keyBase64;
    private final String keySource;

    /**
     * @param rawKey 密钥原文（hex32 / base64 / 16 字符）；为空视为配置缺失，由调用方决定是否降级
     * @param keySource 密钥来源描述，仅用于日志
     */
    public SecretCrypto(String rawKey, String keySource) {
        this.keyBase64 = normalizeKey(rawKey);
        this.keySource = keySource;
    }

    public String getKeySource() {
        return keySource;
    }

    /**
     * 是否为已加密值
     */
    public static boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    /**
     * 加密。空值、已加密值原样返回（幂等，便于历史数据重复迁移）
     */
    public String encrypt(String plain) {
        if (plain == null || plain.isEmpty() || isEncrypted(plain)) {
            return plain;
        }
        String iv = Sm4Util.generateIv();
        String cipherText = Sm4Util.encrypt(plain, keyBase64, iv);
        return PREFIX + iv + ":" + cipherText;
    }

    /**
     * 解密。无前缀视为历史明文，原样返回；解密失败抛出明确异常，避免静默返回乱码后被当成密码去认证
     */
    public String decrypt(String value) {
        if (value == null || !isEncrypted(value)) {
            return value;
        }
        String body = value.substring(PREFIX.length());
        int split = body.indexOf(':');
        if (split <= 0) {
            throw new IllegalStateException("密文格式非法（缺少 IV），请检查配置");
        }
        String iv = body.substring(0, split);
        String cipherText = body.substring(split + 1);
        try {
            return Sm4Util.decrypt(cipherText, keyBase64, iv);
        } catch (Exception e) {
            log.warn("配置解密失败：密钥来源={}，异常类型={}", keySource, e.getClass().getName(), e);
            throw new IllegalStateException("配置解密失败：密文与当前密钥不匹配（密钥来源=" + keySource
                    + "），请确认 MONITOR_CHANNEL_SECRET_KEY 与加密时一致", e);
        }
    }

    /**
     * 密钥归一化为 Base64(16 字节)
     */
    private static String normalizeKey(String rawKey) {
        String key = rawKey;
        if (key == null) {
            key = "";
        } else {
            key = key.trim();
        }
        if (key.isEmpty()) {
            throw new IllegalArgumentException("敏感字段加密密钥为空");
        }
        if (HEX_KEY_PATTERN.matcher(key).matches()) {
            byte[] bytes = new byte[KEY_LENGTH];
            for (int i = 0; i < KEY_LENGTH; i++) {
                bytes[i] = (byte) ((Character.digit(key.charAt(i * HEX_CHARS_PER_BYTE), 16) << HEX_SHIFT_BITS)
                        + Character.digit(key.charAt(i * HEX_CHARS_PER_BYTE + 1), 16));
            }
            return Base64.getEncoder().encodeToString(bytes);
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(key);
            if (decoded.length == KEY_LENGTH) {
                return Base64.getEncoder().encodeToString(decoded);
            }
        } catch (IllegalArgumentException ignore) {
            // 非 Base64，继续按原文处理
        }
        byte[] raw = key.getBytes(StandardCharsets.UTF_8);
        if (raw.length == KEY_LENGTH) {
            return Base64.getEncoder().encodeToString(raw);
        }
        throw new IllegalArgumentException("敏感字段加密密钥长度非法：需要 16 字节（32 位 hex / 16 字节 Base64 / 16 字符原文），实际 "
                + raw.length + " 字节");
    }
}
