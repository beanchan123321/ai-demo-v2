//@AI-GEN:2026-11-29 [NEW] by [GLM] CHB ADV-152 Sonar 存量修复：从 AuthFilter 抽出等保身份头签名（HMAC-SHA256），降低 S1200 类耦合
package com.aidemo.gateway.filter;

import lombok.extern.slf4j.Slf4j;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 【等保2.0】身份头签名工具：HMAC-SHA256(userId + ":" + ts, internalToken)，十六进制小写。
 * 与下游 ServletRequestUtil 校验、data-bi DataWarehouseClient 同构签名对齐。
 */
@Slf4j
final class IdentitySigner {

    /** HMAC 算法名（与网关/下游约定一致） */
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private IdentitySigner() {
    }

    /**
     * 计算身份头签名；internalToken 未配置或算法不可用时返回空串（与原 AuthFilter 行为一致）。
     */
    static String sign(String internalToken, String userId, String ts) {
        if (internalToken == null || internalToken.isBlank()) {
            return "";
        }
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(internalToken.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            byte[] raw = mac.doFinal((userId + ":" + ts).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            log.warn("身份头签名失败: {}", e.getMessage(), e);
            return "";
        }
    }

    /** 计算租户签名：HMAC-SHA256(userId + ":" + tenantId + ":" + ts, internalToken) */
    static String signTenant(String internalToken, String userId, String tenantId, String ts) {
        return com.aidemo.common.util.ServletRequestUtil.signTenant(internalToken, userId, tenantId, ts);
    }
}