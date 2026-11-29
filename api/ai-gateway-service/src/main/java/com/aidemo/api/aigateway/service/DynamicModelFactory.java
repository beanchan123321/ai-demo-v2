package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.entity.AiModelConfig;
import com.aidemo.api.aigateway.mapper.AiModelConfigMapper;
import com.aidemo.common.exception.BusinessException;
import com.openai.client.OpenAIClient;
import com.openai.client.OpenAIClientAsync;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.client.okhttp.OpenAIOkHttpClientAsync;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 动态模型客户端工厂：按 (tenantId, logicCode) 缓存 Spring AI 模型实例，支持配置变更热失效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DynamicModelFactory {

    private static final Pattern VERSIONED_BASE_URL = Pattern.compile(".*/v\\d+$");
    private static final int ERR_CODE_NOT_FOUND = 404;
    private static final int ERR_CODE_BAD_REQUEST = 400;
    private static final int DEFAULT_TIMEOUT_MS = 30_000;

    private final AiModelConfigMapper modelConfigMapper;
    private final AesCryptoService aesCryptoService;

    private final Map<String, CachedChatEntry> chatCache = new ConcurrentHashMap<>();
    private final Map<String, CachedEmbeddingEntry> embeddingCache = new ConcurrentHashMap<>();
    private final Map<String, RerankTarget> rerankCache = new ConcurrentHashMap<>();

    /**
     * 已缓存的 Chat 模型条目。
     *
     * @param config 模型配置
     * @param model Spring AI Chat 模型实例
     */
    public record CachedChatEntry(AiModelConfig config, OpenAiChatModel model) {}

    /**
     * 已缓存的 Embedding 模型条目。
     *
     * @param config 模型配置
     * @param model Spring AI Embedding 模型实例
     */
    public record CachedEmbeddingEntry(AiModelConfig config, OpenAiEmbeddingModel model) {}

    /**
     * 精排目标（通过 HTTP 直连调用）。
     *
     * @param config 模型配置
     * @param baseUrl 精排服务基础地址
     * @param apiKey 认证密钥
     */
    public record RerankTarget(AiModelConfig config, String baseUrl, String apiKey) {}

    /**
     * 获取或构建租户级 Chat 模型实例。
     *
     * @param tenantId 租户 ID
     * @param logicCode 逻辑模型编码
     * @return 缓存条目
     */
    public CachedChatEntry getChatModel(Long tenantId, String logicCode) {
        String key = cacheKey(tenantId, logicCode);
        return chatCache.computeIfAbsent(key, (String k) -> buildChatEntry(tenantId, logicCode));
    }

    /**
     * 获取或构建租户级 Embedding 模型实例。
     *
     * @param tenantId 租户 ID
     * @param logicCode 逻辑模型编码
     * @return 缓存条目
     */
    public CachedEmbeddingEntry getEmbeddingModel(Long tenantId, String logicCode) {
        String key = cacheKey(tenantId, logicCode);
        return embeddingCache.computeIfAbsent(key, (String k) -> buildEmbeddingEntry(tenantId, logicCode));
    }

    /**
     * 获取或构建租户级精排目标。
     *
     * @param tenantId 租户 ID
     * @param logicCode 逻辑模型编码
     * @return 精排目标
     */
    public RerankTarget getRerankTarget(Long tenantId, String logicCode) {
        String key = cacheKey(tenantId, logicCode);
        return rerankCache.computeIfAbsent(key, (String k) -> {
            AiModelConfig config = loadEnabledConfig(tenantId, logicCode, "RERANK");
            String trimmed = config.getBaseUrl().trim();
            while (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            return new RerankTarget(config, trimmed, resolveApiKey(config));
        });
    }

    /**
     * 使指定租户与逻辑模型编码的缓存失效（配置变更时调用）。
     *
     * @param tenantId 租户 ID
     * @param logicCode 逻辑模型编码
     */
    public void evict(Long tenantId, String logicCode) {
        String key = cacheKey(tenantId, logicCode);
        chatCache.remove(key);
        embeddingCache.remove(key);
        rerankCache.remove(key);
        log.info("已失效动态模型缓存: {}", key);
    }

    /**
     * 判断 Chat 模型是否已缓存。
     *
     * @param tenantId 租户 ID
     * @param logicCode 逻辑模型编码
     * @return 已缓存返回 true
     */
    public boolean isChatCached(Long tenantId, String logicCode) {
        return chatCache.containsKey(cacheKey(tenantId, logicCode));
    }

    /**
     * 判断 Embedding 模型是否已缓存。
     *
     * @param tenantId 租户 ID
     * @param logicCode 逻辑模型编码
     * @return 已缓存返回 true
     */
    public boolean isEmbeddingCached(Long tenantId, String logicCode) {
        return embeddingCache.containsKey(cacheKey(tenantId, logicCode));
    }

    private CachedChatEntry buildChatEntry(Long tenantId, String logicCode) {
        AiModelConfig config = loadEnabledConfig(tenantId, logicCode, "CHAT");
        String apiKey = resolveApiKey(config);
        Duration timeout;
        if (config.getTimeoutMs() != null) {
            timeout = Duration.ofMillis(config.getTimeoutMs());
        } else {
            timeout = Duration.ofMillis(DEFAULT_TIMEOUT_MS);
        }
        String baseUrl = normalizeBaseUrl(config.getBaseUrl());

        OpenAIClient syncClient = OpenAIOkHttpClient.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .timeout(timeout)
                .build();
        OpenAIClientAsync asyncClient = OpenAIOkHttpClientAsync.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .timeout(timeout)
                .build();

        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiClient(syncClient)
                .openAiClientAsync(asyncClient)
                .options(OpenAiChatOptions.builder()
                        .model(config.getActualModelName())
                        .build())
                .build();
        return new CachedChatEntry(config, chatModel);
    }

    private CachedEmbeddingEntry buildEmbeddingEntry(Long tenantId, String logicCode) {
        AiModelConfig config = loadEnabledConfig(tenantId, logicCode, "EMBEDDING");
        String apiKey = resolveApiKey(config);
        Duration timeout;
        if (config.getTimeoutMs() != null) {
            timeout = Duration.ofMillis(config.getTimeoutMs());
        } else {
            timeout = Duration.ofMillis(DEFAULT_TIMEOUT_MS);
        }
        String baseUrl = normalizeBaseUrl(config.getBaseUrl());

        OpenAIClient syncClient = OpenAIOkHttpClient.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .timeout(timeout)
                .build();

        OpenAiEmbeddingModel embeddingModel = new OpenAiEmbeddingModel(
                syncClient,
                MetadataMode.EMBED,
                OpenAiEmbeddingOptions.builder()
                        .model(config.getActualModelName())
                        .build()
        );
        return new CachedEmbeddingEntry(config, embeddingModel);
    }

    private AiModelConfig loadEnabledConfig(Long tenantId, String logicCode, String expectedType) {
        AiModelConfig config = modelConfigMapper.selectByLogicCode(tenantId, logicCode);
        if (config == null) {
            throw new BusinessException(ERR_CODE_NOT_FOUND, "未找到逻辑模型配置: " + logicCode);
        }
        if (!Integer.valueOf(1).equals(config.getIsEnabled())) {
            throw new BusinessException(ERR_CODE_BAD_REQUEST, "逻辑模型已停用: " + logicCode);
        }
        if (!expectedType.equalsIgnoreCase(config.getModelType())) {
            throw new BusinessException(ERR_CODE_BAD_REQUEST,
                    "模型类型不匹配，期望 " + expectedType + "，实际 " + config.getModelType());
        }
        return config;
    }

    private String resolveApiKey(AiModelConfig config) {
        String plain = aesCryptoService.decrypt(config.getApiKeyEncrypted());
        if (!StringUtils.hasText(plain) && "OLLAMA".equalsIgnoreCase(config.getProvider())) {
            return "ollama";
        }
        return plain;
    }

    private static String normalizeBaseUrl(String baseUrl) {
        String trimmed = baseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        // 已带版本后缀（如 /v1、智谱 /api/paas/v4）直接保留，否则补 /v1
        if (VERSIONED_BASE_URL.matcher(trimmed).matches()) {
            return trimmed;
        }
        return trimmed + "/v1";
    }

    private static String cacheKey(Long tenantId, String logicCode) {
        return tenantId + "::" + logicCode;
    }
}
