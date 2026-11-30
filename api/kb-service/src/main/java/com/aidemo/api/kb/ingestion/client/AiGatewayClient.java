package com.aidemo.api.kb.ingestion.client;

import com.aidemo.api.kb.common.trace.TraceContext;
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

    // Sonar S1192：请求头/服务标识提取常量
    private static final String HEADER_TENANT_ID = "X-Tenant-Id";
    private static final String HEADER_CALLER_SERVICE = "X-Caller-Service";
    private static final String HEADER_BIZ_SCENE = "X-Biz-Scene";
    private static final String HEADER_INTERNAL_TOKEN = "X-Internal-Token";
    private static final String CALLER_SERVICE_KB = "kb-service";
    private static final String MSG_GATEWAY_EMPTY = "网关响应为空";

    private final RestClient restClient;
    private final IngestionProperties properties;
    private final String internalToken;

    public AiGatewayClient(IngestionProperties properties,
                           @Value("${aidemo.internal-token:}") String internalToken) {
        this.properties = properties;
        this.internalToken = internalToken;
        this.restClient = RestClient.builder()
                .baseUrl(properties.getAiGateway().getBaseUrl())
                .build();
    }

    private static final int EMBED_BATCH_SIZE = 64;

    public EmbeddingResult embed(long tenantId, String bizScene, List<String> texts) {
        return embed(tenantId, bizScene, properties.getAiGateway().getEmbedLogicCode(), texts);
    }

    public EmbeddingResult embed(long tenantId, String bizScene, String logicCode, List<String> texts) {
        Integer dim = properties.getMilvus().getDimension() > 0 ? properties.getMilvus().getDimension() : null;
        if (texts.size() <= EMBED_BATCH_SIZE) {
            return invokeEmbedBatch(tenantId, bizScene, logicCode, texts, dim);
        }
        EmbeddingResult merged = new EmbeddingResult();
        List<float[]> allVectors = new java.util.ArrayList<>(texts.size());
        int totalTokens = 0;
        for (int i = 0; i < texts.size(); i += EMBED_BATCH_SIZE) {
            List<String> batch = texts.subList(i, Math.min(i + EMBED_BATCH_SIZE, texts.size()));
            EmbeddingResult part = invokeEmbedBatch(tenantId, bizScene, logicCode, batch, dim);
            merged.setModel(part.getModel());
            if (part.getVectors() != null) {
                allVectors.addAll(part.getVectors());
            }
            if (part.getTotalTokens() != null) {
                totalTokens += part.getTotalTokens();
            }
        }
        merged.setVectors(allVectors);
        merged.setTotalTokens(totalTokens);
        return merged;
    }

    private EmbeddingResult invokeEmbedBatch(long tenantId, String bizScene, String logicCode,
                                             List<String> texts, Integer dimensions) {
        EmbeddingPayload payload = new EmbeddingPayload(logicCode, texts, dimensions);
        RestClient.RequestBodySpec spec = restClient.post()
                .uri("/internal/ai/v1/embeddings")
                .contentType(MediaType.APPLICATION_JSON)
                .header(HEADER_TENANT_ID, String.valueOf(tenantId))
                .header(HEADER_CALLER_SERVICE, CALLER_SERVICE_KB)
                .header(HEADER_BIZ_SCENE, bizScene);
        if (StringUtils.hasText(internalToken)) {
            spec.header(HEADER_INTERNAL_TOKEN, internalToken);
        }
        if (StringUtils.hasText(TraceContext.get())) {
            spec.header(TraceContext.TRACE_HEADER, TraceContext.get());
        }
        Result<EmbeddingResult> resp = spec.body(payload)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        if (resp == null || resp.getCode() != 200 || resp.getData() == null) {
            String msg = resp != null ? resp.getMessage() : MSG_GATEWAY_EMPTY;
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
                .header(HEADER_TENANT_ID, String.valueOf(tenantId))
                .header(HEADER_CALLER_SERVICE, CALLER_SERVICE_KB)
                .header(HEADER_BIZ_SCENE, bizScene);
        if (StringUtils.hasText(internalToken)) {
            spec.header(HEADER_INTERNAL_TOKEN, internalToken);
        }
        if (StringUtils.hasText(TraceContext.get())) {
            spec.header(TraceContext.TRACE_HEADER, TraceContext.get());
        }
        Result<ChatResult> resp = spec.body(payload)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        if (resp == null || resp.getCode() != 200 || resp.getData() == null) {
            String msg = resp != null ? resp.getMessage() : MSG_GATEWAY_EMPTY;
            throw new BusinessException(502, "调用 ai-gateway chat/completions 失败: " + msg);
        }
        return resp.getData();
    }

    public RerankResult rerank(long tenantId, String bizScene, String query, List<String> documents, int topN) {
        return rerank(tenantId, bizScene, properties.getAiGateway().getRerankLogicCode(), query, documents, topN);
    }

    public RerankResult rerank(long tenantId,
                               String bizScene,
                               String logicCode,
                               String query,
                               List<String> documents,
                               int topN) {
        RerankPayload payload = new RerankPayload(logicCode, query, documents, topN);
        RestClient.RequestBodySpec spec = restClient.post()
                .uri("/internal/ai/v1/rerank")
                .contentType(MediaType.APPLICATION_JSON)
                .header(HEADER_TENANT_ID, String.valueOf(tenantId))
                .header(HEADER_CALLER_SERVICE, CALLER_SERVICE_KB)
                .header(HEADER_BIZ_SCENE, bizScene);
        if (StringUtils.hasText(internalToken)) {
            spec.header(HEADER_INTERNAL_TOKEN, internalToken);
        }
        if (StringUtils.hasText(TraceContext.get())) {
            spec.header(TraceContext.TRACE_HEADER, TraceContext.get());
        }
        Result<RerankResult> resp = spec.body(payload)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        if (resp == null || resp.getCode() != 200 || resp.getData() == null) {
            String msg = resp != null ? resp.getMessage() : MSG_GATEWAY_EMPTY;
            throw new BusinessException(502, "调用 ai-gateway rerank 失败: " + msg);
        }
        return resp.getData();
    }

    public void streamChat(long tenantId,
                           String bizScene,
                           String logicCode,
                           String systemPrompt,
                           String userPrompt,
                           Double temperature,
                           java.util.function.Consumer<String> onDelta) {
        try {
            ChatPayload payload = new ChatPayload(logicCode, systemPrompt, userPrompt, temperature, null);
            String json = new tools.jackson.databind.ObjectMapper().writeValueAsString(payload);
            java.net.http.HttpClient client = java.net.http.HttpClient.newHttpClient();
            java.net.http.HttpResponse<java.util.stream.Stream<String>> response = client.send(
                    buildStreamRequest(tenantId, bizScene, json),
                    java.net.http.HttpResponse.BodyHandlers.ofLines());
            if (response.statusCode() >= 400) {
                throw new BusinessException(502, "调用 ai-gateway chat/stream 失败: HTTP " + response.statusCode());
            }
            response.body().forEach(line -> dispatchDelta(line, onDelta));
        } catch (BusinessException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            // S2142：保留中断信号，交由上层线程池感知取消
            Thread.currentThread().interrupt();
            throw new BusinessException(502, "流式调用 ai-gateway 被中断: " + ex.getMessage());
        } catch (Exception ex) {
            throw new BusinessException(502, "流式调用 ai-gateway 失败: " + ex.getMessage());
        }
    }

    /** 组装流式调用请求（S3776：从 streamChat 抽出以降低认知复杂度，行为不变） */
    private java.net.http.HttpRequest buildStreamRequest(long tenantId, String bizScene, String json) {
        java.net.http.HttpRequest.Builder reqBuilder = java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create(properties.getAiGateway().getBaseUrl() + "/internal/ai/v1/chat/stream"))
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .header(HEADER_TENANT_ID, String.valueOf(tenantId))
                .header(HEADER_CALLER_SERVICE, CALLER_SERVICE_KB)
                .header(HEADER_BIZ_SCENE, bizScene);
        if (StringUtils.hasText(internalToken)) {
            reqBuilder.header(HEADER_INTERNAL_TOKEN, internalToken);
        }
        if (StringUtils.hasText(TraceContext.get())) {
            reqBuilder.header(TraceContext.TRACE_HEADER, TraceContext.get());
        }
        return reqBuilder.POST(java.net.http.HttpRequest.BodyPublishers.ofString(json)).build();
    }

    /** 解析单行 SSE 并回调非空 data 段（S3776：从 streamChat 抽出，行为不变） */
    private static void dispatchDelta(String line, java.util.function.Consumer<String> onDelta) {
        if (line == null || !line.startsWith("data:")) {
            return;
        }
        String data = line.substring(5);
        if (!data.isEmpty() && data.charAt(0) == ' ') {
            data = data.substring(1);
        }
        if (!data.isEmpty()) {
            onDelta.accept(data);
        }
    }

    public record EmbeddingPayload(String logicCode, List<String> texts, Integer dimensions) {}

    public record ChatPayload(String logicCode, String systemPrompt, String userPrompt,
                              Double temperature, String jsonSchema) {}

    public record RerankPayload(String logicCode, String query, List<String> documents, Integer topN) {}

    @Data
    public static class RerankResult {
        private String model;
        private List<RerankItem> results;
    }

    @Data
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class RerankItem {
        private Integer index;
        private Double score;
    }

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
