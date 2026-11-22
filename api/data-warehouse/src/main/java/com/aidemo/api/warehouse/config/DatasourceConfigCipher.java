//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - 整改架构债 A7：手工 JSON 统一走 JsonMapperFactory（补齐 JavaTime/忽略未知字段），禁止再 new ObjectMapper
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3077/S3010/S3776/S135：crypto 改 AtomicReference、去冗余局部变量、scan/walk 拆分对象与数组处理、合并循环 continue
package com.aidemo.api.warehouse.config;

import com.aidemo.common.util.SecretCrypto;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 数据源连接配置的敏感字段加解密（落库加密 / 使用时解密）。
 *
 * <p>configuration 是整块 JSON，密码可能出现在顶层（password）、SSH 段（ssh.password）、
 * API 认证段（auth.password / clientSecret / keyValue）以及请求头（Authorization / X-API-Key）。
 * 因此这里按字段名递归遍历，而不是写死某几个路径。</p>
 *
 * <p>密文带 {@code ENCv1:} 前缀，历史明文读取时原样返回，可平滑迁移。</p>
 */
//@AI-GEN:2026-10-22 [NEW] by [Bolt]
@Slf4j
@Component
public class DatasourceConfigCipher {

    /** 需要加密的字段名（已归一化：小写且去掉 - 和 _） */
    private static final Set<String> SECRET_KEYS = Set.of(
            "password", "sshpassword", "clientsecret", "keyvalue", "authkeyvalue",
            "accesstoken", "accesskeysecret", "secret", "token", "authorization",
            "cookie", "xapikey", "apikey", "refreshtoken", "privatekey");

    // 【等保2.0】禁止代码内置兜底密钥：未配置直接启动失败，避免"漏配即等同明文"
    private static final ObjectMapper MAPPER = JsonMapperFactory.create();

    private static final AtomicReference<SecretCrypto> CRYPTO = new AtomicReference<>();

    public DatasourceConfigCipher(@Value("${warehouse.secret-key:}") String configuredKey) {
        if (configuredKey == null || configuredKey.isBlank()) {
            throw new IllegalStateException("[DatasourceConfigCipher] 未配置 warehouse.secret-key，"
                    + "请通过环境变量 DATASOURCE_SECRET_KEY 注入（见 .env.example）；"
                    + "该密钥用于 SM4/CBC 加密数据源凭据，更换会导致历史密文无法解密");
        }
        CRYPTO.set(new SecretCrypto(configuredKey, "warehouse.secret-key"));
        log.info("[DatasourceConfigCipher] 数据源配置加密已启用，算法=SM4/CBC");
    }

    @PostConstruct
    void check() {
        if (CRYPTO.get() == null) {
            throw new IllegalStateException("数据源配置加密密钥未初始化");
        }
    }

    /**
     * 供 MyBatis TypeHandler 静态调用（无 Spring 上下文时的兜底）
     */
    public static SecretCrypto crypto() {
        SecretCrypto current = CRYPTO.get();
        if (current != null) {
            return current;
        }
        synchronized (DatasourceConfigCipher.class) {
            current = CRYPTO.get();
            if (current != null) {
                return current;
            }
            String env = System.getenv("DATASOURCE_SECRET_KEY");
            if (env == null || env.isBlank()) {
                throw new IllegalStateException(
                        "未配置 DATASOURCE_SECRET_KEY，无法初始化数据源凭据加密密钥");
            }
            SecretCrypto created = new SecretCrypto(env, "环境变量");
            CRYPTO.set(created);
            return created;
        }
    }

    /** 加密 JSON 中的敏感字段（幂等） */
    public static String encrypt(String json) {
        return transform(json, true);
    }

    /** 解密 JSON 中的敏感字段（历史明文原样保留） */
    public static String decrypt(String json) {
        return transform(json, false);
    }

    /**
     * 是否存在未加密的敏感字段（迁移任务判断用）
     */
    public static boolean hasPlaintextSecrets(String json) {
        if (json == null || json.isBlank()) {
            return false;
        }
        try {
            return scan(MAPPER.readTree(json));
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean scan(JsonNode node) {
        if (node == null) {
            return false;
        }
        if (node.isObject()) {
            return scanObject(node);
        }
        if (node.isArray()) {
            return scanArray(node);
        }
        return false;
    }

    private static boolean scanObject(JsonNode node) {
        var fields = node.fields();
        while (fields.hasNext()) {
            var entry = fields.next();
            JsonNode value = entry.getValue();
            if (value.isTextual() && isSecretKey(entry.getKey())) {
                String text = value.asText();
                if (!text.isBlank() && !text.matches("\\*+") && !crypto().isEncrypted(text)) {
                    return true;
                }
            } else if (value.isContainerNode() && scan(value)) {
                return true;
            }
        }
        return false;
    }

    private static boolean scanArray(JsonNode node) {
        for (JsonNode item : node) {
            if (item.isContainerNode() && scan(item)) {
                return true;
            }
        }
        return false;
    }

    private static String transform(String json, boolean encrypt) {
        if (json == null || json.isBlank()) {
            return json;
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            if (!root.isContainerNode()) {
                return json;
            }
            walk(root, encrypt);
            return MAPPER.writeValueAsString(root);
        } catch (Exception e) {
            // 非 JSON 配置：不能盲目加解密，按原值保存/返回，并在日志里明确告警
            log.warn("[DatasourceConfigCipher] 配置不是合法 JSON，跳过加解密：{}", e.getMessage());
            return json;
        }
    }

    private static void walk(JsonNode node, boolean encrypt) {
        if (node.isObject()) {
            walkObject(node, encrypt);
        } else if (node.isArray()) {
            walkArray(node, encrypt);
        }
    }

    private static void walkObject(JsonNode node, boolean encrypt) {
        ObjectNode object = (ObjectNode) node;
        Set<String> names = new LinkedHashSet<>();
        object.fieldNames().forEachRemaining(names::add);
        for (String name : names) {
            JsonNode value = object.get(name);
            if (value == null) {
                continue;
            }
            if (value.isContainerNode()) {
                walk(value, encrypt);
            } else if (value.isTextual() && isSecretKey(name) && needsTransform(value.asText())) {
                String text = value.asText();
                object.put(name, encrypt ? crypto().encrypt(text) : crypto().decrypt(text));
            }
        }
    }

    private static void walkArray(JsonNode node, boolean encrypt) {
        for (JsonNode item : node) {
            if (item.isContainerNode()) {
                walk(item, encrypt);
            }
        }
    }

    /** 空串与已掩码（纯星号）值不需要加解密 */
    private static boolean needsTransform(String text) {
        return !text.isBlank() && !text.matches("\\*+");
    }

    private static boolean isSecretKey(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        String normalized = name.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
        return SECRET_KEYS.contains(normalized);
    }

    /**
     * 配置密钥（供 TypeHandler 无 Spring 上下文时使用）
     */
    public static void configure(String key) {
        CRYPTO.set(new SecretCrypto(key, "显式配置"));
    }
}
