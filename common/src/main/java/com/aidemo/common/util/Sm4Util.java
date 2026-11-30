package com.aidemo.common.util;

import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.crypto.digests.SM3Digest;
import org.bouncycastle.crypto.macs.HMac;
import org.bouncycastle.crypto.params.KeyParameter;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.Security;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * SM4 国密算法加密工具类
 * SM4 是一种分组密码算法，密钥长度和分组长度均为 128 位
 *
 * <p>【完整性】SM4-CBC 本身无认证能力（密文存在 bit-flipping 篡改面）。ivHex+cipherHex
 * 互通格式在 requireMac=true 时追加 HMAC-SM3 认证码（Encrypt-then-MAC）：
 * 报文 = hex(IV,32字符) + hex(密文) + hex(HMAC-SM3,64字符)，解密前先验 MAC，篡改即拒绝。
 * MAC 密钥由 SM4 主密钥派生：SM3(key + "aidemo-sm4-mac")，运维无需新增密钥；
 * 前端 sm-crypto 0.4.0 的 sm3({mode:'hmac'}) 与本实现互通（均为 RFC 2104 标准 HMAC-SM3）。
 */
@Slf4j
public final class Sm4Util {

    private static final String ALGORITHM_NAME = "SM4";
    private static final String ALGORITHM_MODE = "SM4/CBC/PKCS5Padding";
    /** 密钥长度：128 bits = 16 字节 */
    private static final int KEY_LENGTH = 16;
    /** 初始向量长度：128 bits = 16 字节 */
    private static final int IV_LENGTH = 16;

    /** 纯静态工具类，禁止实例化 */
    private Sm4Util() {
    }

    /** SM3 摘要长度（字节） */
    private static final int SM3_DIGEST_BYTES = 32;
    /** HMAC-SM3 认证码 hex 长度（256bit = 64 字符） */
    private static final int MAC_HEX_LENGTH = 64;
    /** MAC 密钥派生盐，与前端 sm4.js 必须保持一致，修改会导致前后端互验失败 */
    private static final String MAC_KEY_SALT = "aidemo-sm4-mac";
    /** IV 的 hex 表示长度（16 字节 = 32 字符） */
    private static final int IV_HEX_LENGTH = 32;
    /** 最小单分组密文 hex 长度（16 字节 = 32 字符） */
    private static final int MIN_CIPHER_HEX_LENGTH = 32;
    /**
     * 最小合法 EtM 报文 hex 长度：IV(32) + 单分组密文(32) + MAC(64) = 128 字符。
     * 剥离阈值必须用 >=（而非 >），否则最小合法报文的 MAC 会被当作密文参与解密。
     */
    private static final int MIN_ETM_HEX_LENGTH = IV_HEX_LENGTH + MIN_CIPHER_HEX_LENGTH + MAC_HEX_LENGTH;
    /** 合法 HMAC-SM3 认证码形态（64 位小写/大写 hex） */
    private static final Pattern MAC_HEX_PATTERN = Pattern.compile("[0-9a-fA-F]{64}");

    /** 共享安全随机源：SecureRandom#nextBytes 线程安全，避免每次调用重建实例 */
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    // 静态初始化块，注册 Bouncy Castle Provider
    static {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
            log.info("Bouncy Castle Provider 注册成功");
        }
    }

    /**
     * 生成随机密钥
     * @return 16字节的密钥（Base64编码）
     */
    public static String generateKey() {
        byte[] key = new byte[KEY_LENGTH];
        SECURE_RANDOM.nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }

    /**
     * 生成随机IV
     * @return 16字节的IV（Base64编码）
     */
    public static String generateIv() {
        byte[] iv = new byte[IV_LENGTH];
        SECURE_RANDOM.nextBytes(iv);
        return Base64.getEncoder().encodeToString(iv);
    }

    /**
     * SM4 加密
     * @param plaintext 明文
     * @param key 密钥（Base64编码的16字节）
     * @param iv 初始化向量（Base64编码的16字节）
     * @return 密文（Base64编码）
     */
    // S5542：SM4/CBC 为 sm-crypto 前端互通格式锁定模式（GCM 不可用），迁移计划挂 ADV-153，
    // 风险与边界见下方 encrypt() 内 NEEDS-ACCEPT 说明
    @SuppressWarnings("java:S5542")
    public static String encrypt(String plaintext, String key, String iv) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(key);
            byte[] ivBytes = Base64.getDecoder().decode(iv);
            byte[] plaintextBytes = plaintext.getBytes(StandardCharsets.UTF_8);

            SecretKeySpec keySpec = new SecretKeySpec(keyBytes, ALGORITHM_NAME);
            IvParameterSpec ivSpec = new IvParameterSpec(ivBytes);

            // 【Sonar S5542 NEEDS-ACCEPT】SM4/CBC/PKCS5Padding（非 ECB）：Sonar 对 BouncyCastle
            // Provider 下的 SM4 按"块密码+无认证填充"告警。本方法为 3 参存量兼容入口，随机 IV 每次调用
            // 由调用方生成（generateIv()），互操作格式锁定 CBC（memory/notes/sm4-etm-interop.md：
            // 前端 sm-crypto 0.4.0 仅支持 ECB/CBC，GCM 不可行；线上互通链路为 CBC+HMAC-SM3
            // Encrypt-then-MAC）。迁移计划挂 ADV-153，新增链路一律走 encryptToIvPrefixedHex(key, true)。
            Cipher cipher = Cipher.getInstance(ALGORITHM_MODE);
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, ivSpec);

            byte[] ciphertextBytes = cipher.doFinal(plaintextBytes);
            return Base64.getEncoder().encodeToString(ciphertextBytes);
        } catch (Exception e) {
            log.error("SM4加密失败", e);
            throw new IllegalArgumentException("SM4加密失败: " + e.getMessage());
        }
    }

    /**
     * SM4 加密并输出 sm-crypto 互通格式（与 {@link #decryptWithIvPrefix} 配对）。
     * 输出格式：requireMac=true 时 hex(随机IV,32字符) + hex(密文) + hex(HMAC-SM3,64字符)，
     * 否则为不带 MAC 的老格式 hex(IV) + hex(密文)。整体供上层再 Base64 编码。
     * @param plaintext 明文
     * @param key 密钥（32个字符的16进制字符串，代表16字节）
     * @param requireMac 是否追加 HMAC-SM3 完整性认证码
     * @return 16进制字符串（IV前缀 + 密文 [+ MAC]）
     */
    // S5542：随机 IV + CBC，requireMac=true 链路叠加 HMAC-SM3（Encrypt-then-MAC），详见方法内说明
    @SuppressWarnings("java:S5542")
    public static String encryptToIvPrefixedHex(String plaintext, String key, boolean requireMac) {
        try {
            byte[] keyBytes = hexToBytes(key);
            byte[] ivBytes = new byte[IV_LENGTH];
            SECURE_RANDOM.nextBytes(ivBytes);

            SecretKeySpec keySpec = new SecretKeySpec(keyBytes, ALGORITHM_NAME);
            IvParameterSpec ivSpec = new IvParameterSpec(ivBytes);

            // 【Sonar S5542 NEEDS-ACCEPT】SM4/CBC/PKCS5Padding（非 ECB）：随机 IV 内部生成，
            // 网关互通链路（requireMac=true）额外叠加 HMAC-SM3 认证码（Encrypt-then-MAC），
            // 篡改密文会在解密前被拒。CBC 锁定依据：前端 sm-crypto 0.4.0 不支持 GCM
            // （memory/notes/sm4-etm-interop.md），切 GCM 破坏前后端互通；迁移计划挂 ADV-153。
            Cipher cipher = Cipher.getInstance(ALGORITHM_MODE);
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, ivSpec);

            byte[] ciphertextBytes = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            String ivAndCipher = bytesToHex(ivBytes) + bytesToHex(ciphertextBytes);
            if (requireMac) {
                return ivAndCipher + hmacSm3Hex(deriveMacKeyHex(key), ivAndCipher);
            }
            return ivAndCipher;
        } catch (Exception e) {
            log.error("SM4加密失败（sm-crypto格式）- 明文长度: {}", plaintext.length(), e);
            throw new IllegalArgumentException("SM4加密失败: " + e.getMessage());
        }
    }

    /**
     * 兼容重载：不带 MAC 的老格式（服务端内部存储加密用，如 TotpService 的 TOTP 密钥落库）。
     * 网关前后端互通链路必须用 {@link #encryptToIvPrefixedHex(String, String, boolean)} 并传 requireMac。
     */
    public static String encryptToIvPrefixedHex(String plaintext, String key) {
        return encryptToIvPrefixedHex(plaintext, key, false);
    }

    /**
     * SM4 解密（sm-crypto 互通格式）
     * 报文格式：requireMac=true 时为 hex(IV) + hex(密文) + hex(HMAC-SM3)，先验 MAC 再解密；
     * false 时为老格式 hex(IV) + hex(密文)。
     * @param ciphertext 密文（16进制字符串）
     * @param key 密钥（32个字符的16进制字符串，代表16字节）
     * @param requireMac 是否强制校验 HMAC-SM3 完整性认证码
     * @return 明文
     */
    // S5542：解密侧与加密侧同格式锁定（CBC），requireMac=true 时先验 HMAC-SM3 再解密，详见方法内说明
    @SuppressWarnings("java:S5542")
    public static String decryptWithIvPrefix(String ciphertext, String key, boolean requireMac) {
        try {
            // 将16进制密钥字符串转换为字节数组
            byte[] keyBytes = hexToBytes(key);

            // 【等保2.0】密钥属敏感信息，禁止以任何形式写入日志（含长度以外的内容）
            log.debug("SM4解密参数 - 密钥长度: {} bytes, 密文长度: {} chars", keyBytes.length, ciphertext.length());

            String payload = ciphertext;
            // 【等保2.0 兼容修复】前端始终按 EtM 格式追加 MAC，但网关侧开关可能因配置代次不同而为 false，
            // 此时 MAC 会被当作密文参与解密，最终抛 pad block corrupted（密文长度恰好多 64）。
            // 这里在开关为 false 时做一次「尾部 MAC 识别」：只有 MAC 确实校验通过才剥离，
            // 校验不通过则保持原样（仍按失败处理），既修复互通又不放宽完整性校验。
            if (!requireMac && ciphertext.length() >= MIN_ETM_HEX_LENGTH) {
                int split = ciphertext.length() - MAC_HEX_LENGTH;
                String macCandidate = ciphertext.substring(split);
                String payloadCandidate = ciphertext.substring(0, split);
                if (MAC_HEX_PATTERN.matcher(macCandidate).matches()
                        && macMatches(macCandidate.toLowerCase(Locale.ROOT), payloadCandidate, key)) {
                    payload = payloadCandidate;
                    log.warn("[SM4] 报文携带合法 MAC 但 requireSm4Mac=false，已识别并剥离；"
                            + "建议将 aidemo.security.require-sm4-mac 置为 true 以强制完整性校验");
                }
            }
            if (requireMac) {
                // 最小长度：IV(32) + 一个分组密文(32) + MAC(64)
                if (ciphertext.length() < MIN_ETM_HEX_LENGTH) {
                    throw new IllegalArgumentException("密文格式错误（缺少完整性认证码），长度不足: " + ciphertext.length());
                }
                int split = ciphertext.length() - MAC_HEX_LENGTH;
                String mac = ciphertext.substring(split).toLowerCase(Locale.ROOT);
                payload = ciphertext.substring(0, split);
                if (!macMatches(mac, payload, key)) {
                    // 拒绝时间与失败原因不区分"长度不符"与"密钥不符"，避免向调用方泄露判定细节
                    throw new IllegalArgumentException("SM4完整性校验失败");
                }
            }

            // sm-crypto 格式：前32个字符是IV（16字节），后面是密文
            if (payload.length() < IV_HEX_LENGTH) {
                throw new IllegalArgumentException("密文格式错误，长度不足: " + payload.length());
            }

            // 提取 IV（前32个16进制字符 = 16字节）
            String ivHex = payload.substring(0, IV_HEX_LENGTH);
            byte[] ivBytes = hexToBytes(ivHex);

            // 提取密文（剩余部分）
            String cipherHex = payload.substring(IV_HEX_LENGTH);
            byte[] ciphertextBytes = hexToBytes(cipherHex);
            // IV 非机密（随密文一起传输），仅记录长度用于排障
            log.debug("SM4解密参数 - IV长度: {} chars, 密文(hex)长度: {} chars", ivHex.length(), cipherHex.length());

            SecretKeySpec keySpec = new SecretKeySpec(keyBytes, ALGORITHM_NAME);
            IvParameterSpec ivSpec = new IvParameterSpec(ivBytes);

            // 【Sonar S5542 NEEDS-ACCEPT】SM4/CBC/PKCS5Padding（非 ECB）：解密侧与加密侧同格式锁定；
            // requireMac=true 时先验 HMAC-SM3 再解密（防 bit-flipping）。requireMac=false 的实际场景：
            // ① 服务端内部存量数据（如 TOTP 密钥落库）；② 网关 aidemo.security.require-sm4-mac
            // 开关关闭时（SecurityProperties.requireSm4Mac 默认 false），外部前后端互通报文经
            // Sm4DecryptFilter.decryptBody 以 requireMac=false 解密（尾部 MAC 识别兼容块即服务此链路）。
            // 迁移计划挂 ADV-153。
            Cipher cipher = Cipher.getInstance(ALGORITHM_MODE);
            cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec);

            byte[] plaintextBytes = cipher.doFinal(ciphertextBytes);
            String result = new String(plaintextBytes, StandardCharsets.UTF_8);
            log.debug("SM4解密成功，明文长度: {} chars", result.length());
            return result;
        } catch (Exception e) {
            // 【等保2.0】密钥与密文均不得写入日志
            int cipherLen;
            if (ciphertext == null) {
                cipherLen = -1;
            } else {
                cipherLen = ciphertext.length();
            }
            log.error("SM4解密失败（sm-crypto格式）- 密文长度: {}", cipherLen, e);
            throw new IllegalArgumentException("SM4解密失败: " + e.getMessage());
        }
    }

    /**
     * 兼容重载：不校验 MAC 的老格式解密（服务端内部存储加密用，如 TotpService）。
     * 网关前后端互通链路必须用 {@link #decryptWithIvPrefix(String, String, boolean)} 并传 requireMac。
     */
    public static String decryptWithIvPrefix(String ciphertext, String key) {
        return decryptWithIvPrefix(ciphertext, key, false);
    }

    /**
     * 从 SM4 主密钥派生 HMAC-SM3 MAC 密钥（hex）。派生规则与前端 sm4.js 的 deriveMacKey 一致。
     */
    public static String deriveMacKeyHex(String sm4KeyHex) {
        return sm3Hex((sm4KeyHex + MAC_KEY_SALT).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 标准 HMAC-SM3（RFC 2104 构造），返回 64 字符小写 hex。
     * 与 sm-crypto 的 sm3(data, {mode:'hmac', key}) 互通。
     */
    public static String hmacSm3Hex(String macKeyHex, String data) {
        HMac mac = new HMac(new SM3Digest());
        mac.init(new KeyParameter(hexToBytes(macKeyHex)));
        byte[] in = data.getBytes(StandardCharsets.UTF_8);
        mac.update(in, 0, in.length);
        byte[] out = new byte[SM3_DIGEST_BYTES];
        mac.doFinal(out, 0);
        return bytesToHex(out);
    }

    /** 常量时间比较，防时序侧信道 */
    private static boolean macMatches(String expectedMacHex, String payload, String sm4KeyHex) {
        String actual = hmacSm3Hex(deriveMacKeyHex(sm4KeyHex), payload);
        return MessageDigest.isEqual(
                expectedMacHex.getBytes(StandardCharsets.US_ASCII),
                actual.getBytes(StandardCharsets.US_ASCII));
    }

    private static String sm3Hex(byte[] input) {
        SM3Digest digest = new SM3Digest();
        digest.update(input, 0, input.length);
        byte[] out = new byte[SM3_DIGEST_BYTES];
        digest.doFinal(out, 0);
        return bytesToHex(out);
    }

    /**
     * 16进制字符串转字节数组
     */
    private static byte[] hexToBytes(String hex) {
        int len = hex.length();
        byte[] data = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            data[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4)
                                 + Character.digit(hex.charAt(i+1), 16));
        }
        return data;
    }
    
    /**
     * 字节数组转16进制字符串
     */
    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format(Locale.ROOT, "%02x", b));
        }
        return sb.toString();
    }

    /**
     * SM4 解密
     * @param ciphertext 密文（Base64编码）
     * @param key 密钥（Base64编码的16字节）
     * @param iv 初始化向量（Base64编码的16字节）
     * @return 明文
     */
    // S5542：3 参存量兼容解密入口，仅回读 encrypt() 产出的存量密文，新增链路禁用
    @SuppressWarnings("java:S5542")
    public static String decrypt(String ciphertext, String key, String iv) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(key);
            byte[] ivBytes = Base64.getDecoder().decode(iv);
            byte[] ciphertextBytes = Base64.getDecoder().decode(ciphertext);

            SecretKeySpec keySpec = new SecretKeySpec(keyBytes, ALGORITHM_NAME);
            IvParameterSpec ivSpec = new IvParameterSpec(ivBytes);

            // 【Sonar S5542 NEEDS-ACCEPT】SM4/CBC/PKCS5Padding（非 ECB）：3 参存量兼容解密入口，
            // 仅回读 encrypt()（随机 IV）产出的存量密文，新增链路禁用。CBC 锁定依据见
            // encrypt() 注释（sm-crypto 前端不支持 GCM，memory/notes/sm4-etm-interop.md），
            // 迁移计划挂 ADV-153。
            Cipher cipher = Cipher.getInstance(ALGORITHM_MODE);
            cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec);

            byte[] plaintextBytes = cipher.doFinal(ciphertextBytes);
            return new String(plaintextBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("SM4解密失败", e);
            throw new IllegalArgumentException("SM4解密失败: " + e.getMessage());
        }
    }
}

