//@AI-GEN:2026-10-30 [NEW] by [GLM] 等保2.0 B4-5 发布接口令牌摘要与定长比对回归
package com.aidemo.api.warehouse.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 【等保2.0 B4-5】发布接口访问令牌：只存摘要、逐令牌独立加盐、定长比对。
 */
class PublishedApiTokenCodecTest {

    @Test
    @DisplayName("同一明文 + 不同盐得到不同摘要（防彩虹表/批量撞库）")
    void shouldSaltHashesIndependently() {
        String salt1 = PublishedApiTokenCodec.newSalt();
        String salt2 = PublishedApiTokenCodec.newSalt();
        assertNotEquals(salt1, salt2);
        assertNotEquals(PublishedApiTokenCodec.hash(salt1, "token-abc"),
                PublishedApiTokenCodec.hash(salt2, "token-abc"));
    }

    @Test
    @DisplayName("摘要固定 64 位十六进制，不可反推明文")
    void shouldProduceFixedLengthDigest() {
        String hash = PublishedApiTokenCodec.hash(PublishedApiTokenCodec.newSalt(), "token-abc");
        assertEquals(64, hash.length());
        assertTrue(hash.matches("[0-9a-f]{64}"));
        assertFalse(hash.contains("token-abc"));
    }

    @Test
    @DisplayName("校验：正确令牌通过，错误令牌/换盐后失败")
    void shouldVerifyOnlyMatchingToken() {
        String salt = PublishedApiTokenCodec.newSalt();
        String stored = PublishedApiTokenCodec.hash(salt, "token-abc");

        assertTrue(PublishedApiTokenCodec.verify(salt, stored, "token-abc"));
        assertFalse(PublishedApiTokenCodec.verify(salt, stored, "token-abd"));
        assertFalse(PublishedApiTokenCodec.verify(salt, stored, "token-abc "));
        assertFalse(PublishedApiTokenCodec.verify(PublishedApiTokenCodec.newSalt(), stored, "token-abc"));
    }

    @Test
    @DisplayName("空值/脏数据一律判失败，不抛异常（脏库不能让开放接口 500）")
    void shouldFailClosedOnBlankInput() {
        assertFalse(PublishedApiTokenCodec.verify(null, "x", "y"));
        assertFalse(PublishedApiTokenCodec.verify("", "x", "y"));
        assertFalse(PublishedApiTokenCodec.verify("salt", null, "y"));
        assertFalse(PublishedApiTokenCodec.verify("salt", "", "y"));
        assertFalse(PublishedApiTokenCodec.verify("salt", "hash", null));
        assertFalse(PublishedApiTokenCodec.verify("salt", "hash", ""));
        assertFalse(PublishedApiTokenCodec.verifyPlain(null, "y"));
        assertFalse(PublishedApiTokenCodec.verifyPlain("x", null));
    }

    @Test
    @DisplayName("历史兼容：明文/密文行走定长比对")
    void shouldVerifyLegacyPlainToken() {
        assertTrue(PublishedApiTokenCodec.verifyPlain("legacy-token", "legacy-token"));
        assertFalse(PublishedApiTokenCodec.verifyPlain("legacy-token", "legacy-toke"));
    }

    @Test
    @DisplayName("批量生成 200 个盐无碰撞")
    void shouldGenerateDistinctSalts() {
        Set<String> salts = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            salts.add(PublishedApiTokenCodec.newSalt());
        }
        assertEquals(200, salts.size());
    }
}
