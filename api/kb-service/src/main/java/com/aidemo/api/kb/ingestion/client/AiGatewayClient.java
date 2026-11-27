package com.aidemo.api.kb.ingestion.client;

import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.List;

/**
 * ai-gateway-service 内部调用客户端（基于 Spring RestClient，透传租户与服务鉴权头）。
 */
@Slf4j
@Component
public class AiGatewayClient {

    private final RestClient restClient;
    private final IngestionProperties properties;
    private final String internalToken;

    public AiGatewayClient(RestClient.Builder restClientBuilder,
                           IngestionProperties properties,
                           @Value("${aidemo.internal-token:}") String internalToken) {
        this.properties = properties;
        this.internalToken = internalToken;
        this.restClient = restClientBuilder
                .baseUrl(properties.getAiGateway().getBaseUrl())
                .build();
    }

    public EmbeddingResult embed(long tenantId, String bizScene, List<String> texts) {
        return embed(tenantId, bizScene, properties.getAiGateway().getEmbedLogicCode(), texts);
    }

    public EmbeddingResult embed(long tenantId, String bizScene, String logicCode, List<String> texts) {
        EmbeddingPayload payload = new EmbeddingPayload(logicCode, texts);
        RestClient.RequestBodySpec spec = restClient.post()
                .uri("/internal/ai/v1/embeddings")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Tenant-Id", String.valueOf(tenantId))
                .header("X-Caller-Service", "kb-service")
                .header("X-Biz-Scene", bizScene);
        if (StringUtils.hasText(internalToken)) {
            spec.header("X-Internal-Token", internalToken);
        }
        Result<EmbeddingResult> resp = spec.body(payload)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        if (resp == null || resp.getCode() != 200 || resp.getData() == null) {
            String msg = resp != null ? resp.getMessage() : "网关响应为空";
            throw new BusinessException(502, "调用 ai-gateway embeddings 失败: " + msg);
        }
        return resp.getData();
    }

    public ChatResult chatCompletion(long tenantId,
                                     String bizScene,
                                     String systemPrompt,
                                     String userPrompt,
                                     Double temperature,
                                     String jsonSchema) {
        return chatCompletion(tenantId, bizScene,
                properties.getAiGateway().getExtractLogicCode(),
                systemPrompt, userPrompt, temperature, jsonSchema);
    }

    public ChatResult chatCompletion(long tenantId,
                                     String bizScene,
                                     String logicCode,
                                     String systemPrompt,
                                     String userPrompt,
                                     Double temperature,
                                     String jsonSchema) {
        ChatPayload payload = new ChatPayload(logicCode, systemPrompt, userPrompt, temperature, jsonSchema);
        RestClient.RequestBodySpec spec = restClient.post()
                .uri("/internal/ai/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Tenant-Id", String.valueOf(tenantId))
                .header("X-Caller-Service", "kb-service")
                .header("X-Biz-Scene", bizScene);
        if (StringUtils.hasText(internalToken)) {
            spec.header("X-Internal-Token", internalToken);
        }
        Result<ChatResult> resp = spec.body(payload)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        if (resp == null || resp.getCode() != 200 || resp.getData() == null) {
            String msg = resp != null ? resp.getMessage() : "网关响应为空";
            throw new BusinessException(502, "调用 ai-gateway chat/completions 失败: " + msg);
        }
        return resp.getData();
    }

    public record EmbeddingPayload(String logicCode, List<String> texts) {}

    public record ChatPayload(String logicCode, String systemPrompt, String userPrompt,
                              Double temperature, String jsonSchema) {}

    @Data
    public static class EmbeddingResult {
        private String model;
        private List<float[]> vectors;
        private Integer totalTokens;
    }

    @Data
    public static class ChatResult {
        private String model;
        private String content;
        private Integer inputTokens;
        private Integer outputTokens;
    }
}
