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

/**
 * 动态模型客户端工厂：按 (tenantId, logicCode) 缓存 Spring AI 模型实例，支持配置变更热失效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DynamicModelFactory {

    private final AiModelConfigMapper modelConfigMapper;
    private final AesCryptoService aesCryptoService;

    private final Map<String, CachedChatEntry> chatCache = new ConcurrentHashMap<>();
    private final Map<String, CachedEmbeddingEntry> embeddingCache = new ConcurrentHashMap<>();
    private final Map<String, RerankTarget> rerankCache = new ConcurrentHashMap<>();

    public record CachedChatEntry(AiModelConfig config, OpenAiChatModel model) {}

    public record CachedEmbeddingEntry(AiModelConfig config, OpenAiEmbeddingModel model) {}

    public record RerankTarget(AiModelConfig config, String baseUrl, String apiKey) {}

    public CachedChatEntry getChatModel(Long tenantId, String logicCode) {
        String key = cacheKey(tenantId, logicCode);
        return chatCache.computeIfAbsent(key, k -> buildChatEntry(tenantId, logicCode));
    }

    public CachedEmbeddingEntry getEmbeddingModel(Long tenantId, String logicCode) {
        String key = cacheKey(tenantId, logicCode);
        return embeddingCache.computeIfAbsent(key, k -> buildEmbeddingEntry(tenantId, logicCode));
    }

    public RerankTarget getRerankTarget(Long tenantId, String logicCode) {
        String key = cacheKey(tenantId, logicCode);
        return rerankCache.computeIfAbsent(key, k -> {
            AiModelConfig config = loadEnabledConfig(tenantId, logicCode, "RERANK");
            String trimmed = config.getBaseUrl().trim();
            while (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            return new RerankTarget(config, trimmed, resolveApiKey(config));
        });
    }

    public void evict(Long tenantId, String logicCode) {
        String key = cacheKey(tenantId, logicCode);
        chatCache.remove(key);
        embeddingCache.remove(key);
        rerankCache.remove(key);
        log.info("已失效动态模型缓存: {}", key);
    }

    public boolean isChatCached(Long tenantId, String logicCode) {
        return chatCache.containsKey(cacheKey(tenantId, logicCode));
    }

    public boolean isEmbeddingCached(Long tenantId, String logicCode) {
        return embeddingCache.containsKey(cacheKey(tenantId, logicCode));
    }

    private CachedChatEntry buildChatEntry(Long tenantId, String logicCode) {
        AiModelConfig config = loadEnabledConfig(tenantId, logicCode, "CHAT");
        String apiKey = resolveApiKey(config);
        Duration timeout = Duration.ofMillis(config.getTimeoutMs() != null ? config.getTimeoutMs() : 30000);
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
        Duration timeout = Duration.ofMillis(config.getTimeoutMs() != null ? config.getTimeoutMs() : 30000);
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
            throw new BusinessException(404, "未找到逻辑模型配置: " + logicCode);
        }
        if (!Integer.valueOf(1).equals(config.getIsEnabled())) {
            throw new BusinessException(400, "逻辑模型已停用: " + logicCode);
        }
        if (!expectedType.equalsIgnoreCase(config.getModelType())) {
            throw new BusinessException(400, "模型类型不匹配，期望 " + expectedType + "，实际 " + config.getModelType());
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

    private String normalizeBaseUrl(String baseUrl) {
        String trimmed = baseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        // 已带版本后缀（如 /v1、智谱 /api/paas/v4）直接保留，否则补 /v1
        if (trimmed.matches(".*/v\\d+$")) {
            return trimmed;
        }
        return trimmed + "/v1";
    }

    private String cacheKey(Long tenantId, String logicCode) {
        return tenantId + "::" + logicCode;
    }
}
