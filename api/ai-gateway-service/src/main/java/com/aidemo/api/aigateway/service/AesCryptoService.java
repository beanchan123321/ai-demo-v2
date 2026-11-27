package com.aidemo.api.aigateway.service;

import com.aidemo.common.exception.BusinessException;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-256-GCM 密钥加解密与脱敏服务。
 */
@Slf4j
@Service
public class AesCryptoService {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;

    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${ai-gateway.aes-key:}")
    private String configuredKeyBase64;

    private SecretKey secretKey;

    public AesCryptoService() {
    }

    public AesCryptoService(String keyBase64) {
        this.configuredKeyBase64 = keyBase64;
        init();
    }

    @PostConstruct
    public void init() {
        if (StringUtils.hasText(configuredKeyBase64)) {
            byte[] keyBytes = Base64.getDecoder().decode(configuredKeyBase64.trim());
            if (keyBytes.length != 32) {
                throw new IllegalStateException("ai-gateway.aes-key 必须为 32 字节 Base64 编码");
            }
            this.secretKey = new SecretKeySpec(keyBytes, "AES");
            return;
        }
        try {
            KeyGenerator keyGen = KeyGenerator.getInstance("AES");
            keyGen.init(256, secureRandom);
            this.secretKey = keyGen.generateKey();
            log.warn("未配置 AI_GATEWAY_AES_KEY，已生成进程内临时 AES 密钥（重启后密文将无法解密）");
        } catch (Exception ex) {
            throw new IllegalStateException("初始化 AES 密钥失败", ex);
        }
    }

    public String encrypt(String plainText) {
        if (!StringUtils.hasText(plainText)) {
            return "";
        }
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            ByteBuffer buffer = ByteBuffer.allocate(iv.length + encrypted.length);
            buffer.put(iv);
            buffer.put(encrypted);
            return Base64.getEncoder().encodeToString(buffer.array());
        } catch (Exception ex) {
            throw new BusinessException(500, "API Key 加密失败");
        }
    }

    public String decrypt(String cipherText) {
        if (!StringUtils.hasText(cipherText)) {
            return "";
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(cipherText);
            if (decoded.length <= GCM_IV_LENGTH) {
                throw new BusinessException(500, "API Key 密文损坏");
            }
            ByteBuffer buffer = ByteBuffer.wrap(decoded);
            byte[] iv = new byte[GCM_IV_LENGTH];
            buffer.get(iv);
            byte[] encrypted = new byte[buffer.remaining()];
            buffer.get(encrypted);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plain = cipher.doFinal(encrypted);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(500, "API Key 解密失败");
        }
    }

    public String mask(String plainKey) {
        if (!StringUtils.hasText(plainKey)) {
            return "";
        }
        String trimmed = plainKey.trim();
        if (trimmed.length() <= 7) {
            return "****";
        }
        return trimmed.substring(0, 3) + "****" + trimmed.substring(trimmed.length() - 4);
    }
}
