// by [GLM] 等保2.0 B2-C3/B2-C4 发布接口令牌哈希化 + 定长比对
package com.aidemo.api.warehouse.config;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
/**
 * 发布接口访问令牌的摘要与校验。
 *
 * <p><b>问题（B2-C3）</b>：令牌是数据集的长期访问凭据，此前以可逆密文（{@code ENCv1:}）存库——
 * 拿到数据库 + 密钥（两者同处一份配置）即可还原全部令牌。可逆存储对凭据而言没有必要。
 *
 * <p><b>改造</b>：只存 {@code SHA-256(盐 + 明文)}，每个令牌独立随机盐；校验时用请求令牌重算摘要后
 * <b>定长比对</b>（{@link MessageDigest#isEqual}），避免 {@code String.equals} 的短路比较产生时序侧信道（B2-C4）。
 * 明文仅在发布/重置的一次性响应中返回，库中不可还原。
 *
 * <p><b>兼容</b>：历史行仍可能是明文或 {@code ENCv1:} 密文，校验走旧路径并在成功后自动升级为摘要
 * （见 {@code PublishedApiTokenMigration} 与 {@code PublishedApiServiceImpl#queryOpen}）。
 *
 * <p>说明：使用不加迭代的 SHA-256 而非 bcrypt/Argon2——令牌是 32 位大小写字母数字的
 * 高熵随机串（约 190 bit），离线爆破不可行；加迭代只会拉长每次开放接口调用的耗时。
 */
public final class PublishedApiTokenCodec {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat HEX = HexFormat.of();
    private PublishedApiTokenCodec() {
    }
    /** 生成 16 字节随机盐（32 位十六进制） */
    public static String newSalt() {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        return HEX.formatHex(salt);
    }
    /** SHA-256(salt + plaintext)，十六进制小写，64 字符 */
    public static String hash(String salt, String plaintext) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt.getBytes(StandardCharsets.UTF_8));
            md.update(plaintext.getBytes(StandardCharsets.UTF_8));
            return HEX.formatHex(md.digest());
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
    /**
     * 定长比对。任一参数为空返回 false（不抛异常，避免登录/开放接口因脏数据 500）。
     */
    public static boolean verify(String salt, String storedHash, String presented) {
        // by [GLM] CHB S1067：入参判空拆辅助方法，单表达式运算符 ≤3
        if (isBlankAny(salt, storedHash, presented)) {
            return false;
        }
        String computed = hash(salt, presented);
        return MessageDigest.isEqual(computed.getBytes(StandardCharsets.UTF_8),
                storedHash.getBytes(StandardCharsets.UTF_8));
    }
    /** 任一入参为 null 或空串 // by [GLM] CHB S1067 提取 */
    private static boolean isBlankAny(String... values) {
        for (String v : values) {
            if (v == null || v.isEmpty()) {
                return true;
            }
        }
        return false;
    }
    /** 定长比对两个明文令牌（仅用于历史明文/密文行的兼容校验） */
    public static boolean verifyPlain(String stored, String presented) {
        if (stored == null || presented == null) {
            return false;
        }
        return MessageDigest.isEqual(stored.getBytes(StandardCharsets.UTF_8),
                presented.getBytes(StandardCharsets.UTF_8));
    }
}
