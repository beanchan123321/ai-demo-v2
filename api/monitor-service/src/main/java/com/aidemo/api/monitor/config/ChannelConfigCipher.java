//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S135：encrypt/decrypt 循环守卫合并（判定条件不变，脱敏类行为保持）
package com.aidemo.api.monitor.config;

import com.aidemo.common.util.SecretCrypto;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 通知渠道配置的敏感字段加解密 / 脱敏。
 *
 * <p>存库前：{@link #encryptConfig(String)} 把 password、accessKeySecret、webhookUrl 等凭据加密；
 * 使用时：{@link #decryptConfig(String)} 解出明文交给 SMTP/Webhook 客户端；
 * 返回前端：{@link #maskConfig(String)} 只给 ******，前端回存时由 mergeMaskedSecrets 沿用库中密文。</p>
 *
 * <p>密文带 ENCv1: 前缀，历史明文数据读取时按原样使用，重启后由迁移任务自动加密，不需要停机刷库。</p>
 */
//@AI-GEN:2026-10-22 [NEW] by CHB（渠道凭据加密存储，使用时解密）
@Slf4j
@Component
public final class ChannelConfigCipher {

    /** 落库需要加密的配置字段：凭据类字段 + 可能携带 token 的 webhook 地址 */
    public static final List<String> SECRET_KEYS = List.of(
            "password", "secretKey", "accessKeySecret", "accessToken",
            "secret", "token", "webhookSecret", "webhookUrl");

    /** 前端回显与回存使用的掩码占位符 */
    public static final String MASK = "******";

    /** 全掩码占位符（如 ******）匹配模式，静态编译避免重复创建正则 */
    private static final Pattern MASK_PATTERN = Pattern.compile("\\*+");

    // 【等保2.0】禁止代码内置兜底密钥：未配置直接启动失败，避免"漏配即等同明文"
    private final SecretCrypto crypto;
    private final ObjectMapper mapper = JsonMapperFactory.create();

    /**
     * 构造渠道凭据加解密组件。
     *
     * <p>密钥必须通过配置项注入，未配置时直接启动失败（等保2.0：禁止内置兜底密钥）。</p>
     *
     * @param configuredKey 渠道凭据加密密钥（monitor.channel.secret-key）
     * @param keySource 密钥来源描述，用于启动日志审计
     */
    public ChannelConfigCipher(
            @Value("${monitor.channel.secret-key:}") String configuredKey,
            @Value("${monitor.channel.secret-key-source:配置项}") String keySource) {
        if (configuredKey == null || configuredKey.isBlank()) {
            throw new IllegalStateException("[ChannelConfigCipher] 未配置 monitor.channel.secret-key，"
                    + "请通过环境变量 MONITOR_CHANNEL_SECRET_KEY 注入（见 .env.example）；"
                    + "该密钥用于 SM4/CBC 加密通知渠道凭据，更换会导致历史密文无法解密");
        }
        String key = configuredKey;
        this.crypto = new SecretCrypto(key, keySource);
        log.info("[ChannelConfigCipher] 渠道凭据加密已启用，算法=SM4/CBC，密钥来源={}", this.crypto.getKeySource());
    }

    /**
     * 加密配置 JSON 中的敏感字段（幂等：已加密值跳过）
     *
     * @param configJson 渠道配置 JSON
     * @return 敏感字段加密后的 JSON；解析失败或无需加密时原样返回
     */
    public String encryptConfig(String configJson) {
        Map<String, Object> config = parse(configJson);
        if (config == null) {
            return configJson;
        }
        boolean changed = false;
        for (String key : SECRET_KEYS) {
            Object value = config.get(key);
            if (value != null) {
                String text = String.valueOf(value);
                // 非 blank/掩码/密文 才加密（S135：守卫合并，判定条件不变）
                if (!text.isBlank() && !MASK_PATTERN.matcher(text).matches() && !SecretCrypto.isEncrypted(text)) {
                    config.put(key, crypto.encrypt(text));
                    changed = true;
                }
            }
        }
        if (changed) {
            return write(config);
        }
        return configJson;
    }

    /**
     * 解密配置 JSON 中的敏感字段；历史明文（无 ENCv1: 前缀）原样返回
     *
     * @param configJson 渠道配置 JSON
     * @return 敏感字段解密后的 JSON；历史明文或解析失败时原样返回
     */
    public String decryptConfig(String configJson) {
        Map<String, Object> config = parse(configJson);
        if (config == null) {
            return configJson;
        }
        boolean changed = false;
        for (String key : SECRET_KEYS) {
            Object value = config.get(key);
            if (value != null) {
                String text = String.valueOf(value);
                if (SecretCrypto.isEncrypted(text)) {
                    config.put(key, crypto.decrypt(text));
                    changed = true;
                }
            }
        }
        if (changed) {
            return write(config);
        }
        return configJson;
    }

    /**
     * 对外展示用：敏感字段统一替换为掩码
     *
     * @param configJson 渠道配置 JSON
     * @return 敏感字段掩码后的 JSON；解析失败或无敏感字段时原样返回
     */
    public String maskConfig(String configJson) {
        Map<String, Object> config = parse(configJson);
        if (config == null) {
            return configJson;
        }
        boolean changed = false;
        for (String key : SECRET_KEYS) {
            Object value = config.get(key);
            if (value != null && !String.valueOf(value).isBlank()) {
                config.put(key, MASK);
                changed = true;
            }
        }
        if (changed) {
            return write(config);
        }
        return configJson;
    }

    /**
     * 配置中是否存在未加密的敏感字段（供迁移任务与自检使用）
     *
     * @param configJson 渠道配置 JSON
     * @return 仍为明文的敏感字段名列表；解析失败时返回空列表
     */
    public List<String> plaintextSecretKeys(String configJson) {
        Map<String, Object> config = parse(configJson);
        if (config == null) {
            return List.of();
        }
        return SECRET_KEYS.stream()
                .filter((String key) -> {
                    Object value = config.get(key);
                    if (value == null) {
                        return false;
                    }
                    String text = String.valueOf(value);
                    return !text.isBlank() && !MASK_PATTERN.matcher(text).matches()
                            && !SecretCrypto.isEncrypted(text);
                })
                .toList();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parse(String configJson) {
        if (configJson == null || configJson.isBlank()) {
            return null;
        }
        try {
            return mapper.readValue(configJson, LinkedHashMap.class);
        } catch (Exception e) {
            log.warn("[ChannelConfigCipher] 渠道配置解析失败，按原值处理：{}", e.getMessage());
            return null;
        }
    }

    private String write(Map<String, Object> config) {
        try {
            return mapper.writeValueAsString(config);
        } catch (Exception e) {
            throw new IllegalStateException("渠道配置序列化失败：" + e.getMessage(), e);
        }
    }
}
