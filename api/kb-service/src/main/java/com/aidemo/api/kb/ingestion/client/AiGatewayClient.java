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

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.http.client.JdkClientHttpRequestFactory;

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
    private static final String HEADER_AI_PRIORITY = "X-Ai-Priority";
    private static final String CALLER_SERVICE_KB = "kb-service";
    private static final String MSG_GATEWAY_EMPTY = "网关响应为空";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration SYNC_READ_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration STREAM_READ_TIMEOUT = Duration.ofSeconds(120);
    private static final Set<String> OFFLINE_BIZ_SCENES = Set.of(
            "kb-kg-extract", "kb-wiki-synthesize", "kb-foreign-summary", "kb-vlm-parse"
    );

    private final RestClient restClient;
    private final HttpClient streamHttpClient;
    private final IngestionProperties properties;
    private final String internalToken;

    public AiGatewayClient(IngestionProperties properties,
                           @Value("${aidemo.internal-token:}") String internalToken) {
        this.properties = properties;
        this.internalToken = internalToken;
        HttpClient syncClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(syncClient);
        requestFactory.setReadTimeout(SYNC_READ_TIMEOUT);
        this.restClient = RestClient.builder()
                .baseUrl(properties.getAiGateway().getBaseUrl())
                .requestFactory(requestFactory)
                .build();
        this.streamHttpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
    }

    private static final int EMBED_BATCH_SIZE = 64;
    private static final int EMBED_MAX_BATCH_CHARS = 32_000;

    public EmbeddingResult embed(long tenantId, String bizScene, List<String> texts) {
        return embed(tenantId, bizScene, properties.getAiGateway().getEmbedLogicCode(), texts);
    }

    public EmbeddingResult embed(long tenantId, String bizScene, String logicCode, List<String> texts) {
        Integer dim = properties.getMilvus().getDimension() > 0 ? properties.getMilvus().getDimension() : null;
        List<List<String>> batches = partitionEmbedBatches(texts, EMBED_BATCH_SIZE, EMBED_MAX_BATCH_CHARS);
        if (batches.isEmpty()) {
            EmbeddingResult empty = new EmbeddingResult();
            empty.setVectors(List.of());
            empty.setTotalTokens(0);
            return empty;
        }
        if (batches.size() == 1) {
            return invokeEmbedBatch(tenantId, bizScene, logicCode, batches.getFirst(), dim);
        }
        EmbeddingResult merged = new EmbeddingResult();
        List<float[]> allVectors = new java.util.ArrayList<>(texts.size());
        int totalTokens = 0;
        for (List<String> batch : batches) {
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

    public static List<List<String>> partitionEmbedBatches(List<String> texts, int maxItems, int maxChars) {
        List<List<String>> batches = new java.util.ArrayList<>();
        if (texts == null || texts.isEmpty()) {
            return batches;
        }
        List<String> current = new java.util.ArrayList<>();
        int currentChars = 0;
        for (String text : texts) {
            int len = text != null ? text.length() : 0;
            if (!current.isEmpty() && (current.size() >= maxItems || currentChars + len > maxChars)) {
                batches.add(current);
                current = new java.util.ArrayList<>();
                currentChars = 0;
            }
            current.add(text != null ? text : "");
            currentChars += len;
        }
        if (!current.isEmpty()) {
            batches.add(current);
        }
        return batches;
    }

    private EmbeddingResult invokeEmbedBatch(long tenantId, String bizScene, String logicCode,
                                             List<String> texts, Integer dimensions) {
        EmbeddingPayload payload = new EmbeddingPayload(logicCode, texts, dimensions);
        RestClient.RequestBodySpec spec = restClient.post()
                .uri("/internal/ai/v1/embeddings")
                .contentType(MediaType.APPLICATION_JSON)
                .header(HEADER_TENANT_ID, String.valueOf(tenantId))
                .header(HEADER_CALLER_SERVICE, CALLER_SERVICE_KB)
                .header(HEADER_BIZ_SCENE, bizScene)
                .header(HEADER_AI_PRIORITY, resolvePriority(bizScene));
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
        return chatCompletionWithImages(
                tenantId, bizScene, logicCode, systemPrompt, userPrompt, temperature, jsonSchema, null);
    }

    /** 多模态图片消息透传（image_url data URI，归入 OFFLINE 优先级与对应 logicCode 熔断器）。 */
    public ChatResult chatCompletionWithImages(long tenantId,
                                               String bizScene,
                                               String logicCode,
                                               String systemPrompt,
                                               String userPrompt,
                                               Double temperature,
                                               String jsonSchema,
                                               List<String> imageUrls) {
        ChatPayload payload = new ChatPayload(
                logicCode, systemPrompt, userPrompt, temperature, jsonSchema, imageUrls);
        RestClient.RequestBodySpec spec = restClient.post()
                .uri("/internal/ai/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .header(HEADER_TENANT_ID, String.valueOf(tenantId))
                .header(HEADER_CALLER_SERVICE, CALLER_SERVICE_KB)
                .header(HEADER_BIZ_SCENE, bizScene)
                .header(HEADER_AI_PRIORITY, resolvePriority(bizScene));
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
                .header(HEADER_BIZ_SCENE, bizScene)
                .header(HEADER_AI_PRIORITY, resolvePriority(bizScene));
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
        streamChat(tenantId, bizScene, logicCode, systemPrompt, userPrompt, temperature, onDelta, new AtomicBoolean(false));
    }

    public void streamChat(long tenantId,
                           String bizScene,
                           String logicCode,
                           String systemPrompt,
                           String userPrompt,
                           Double temperature,
                           java.util.function.Consumer<String> onDelta,
                           AtomicBoolean cancelled) {
        AtomicBoolean cancelFlag = cancelled != null ? cancelled : new AtomicBoolean(false);
        try {
            ChatPayload payload = new ChatPayload(logicCode, systemPrompt, userPrompt, temperature, null);
            String json = new tools.jackson.databind.ObjectMapper().writeValueAsString(payload);
            java.net.http.HttpResponse<InputStream> response = streamHttpClient.send(
                    buildStreamRequest(tenantId, bizScene, json),
                    java.net.http.HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() >= 400) {
                try (InputStream errStream = response.body()) {
                    // close immediately
                }
                throw new BusinessException(502, "调用 ai-gateway chat/stream 失败: HTTP " + response.statusCode());
            }
            try (InputStream bodyStream = response.body();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(bodyStream, StandardCharsets.UTF_8))) {
                String line;
                while (!cancelFlag.get() && !Thread.currentThread().isInterrupted()
                        && (line = reader.readLine()) != null) {
                    dispatchDelta(line, onDelta);
                }
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            // S2142：保留中断信号，交由上层线程池感知取消
            Thread.currentThread().interrupt();
            throw new BusinessException(502, "流式调用 ai-gateway 被中断: " + ex.getMessage());
        } catch (Exception ex) {
            if (cancelFlag.get()) {
                log.debug("客户端断连触发上游流式读取主动中止: err={}", ex.getMessage());
                return;
            }
            throw new BusinessException(502, "流式调用 ai-gateway 失败: " + ex.getMessage());
        }
    }

    /** 组装流式调用请求（S3776：从 streamChat 抽出以降低认知复杂度，行为不变） */
    private java.net.http.HttpRequest buildStreamRequest(long tenantId, String bizScene, String json) {
        java.net.http.HttpRequest.Builder reqBuilder = java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create(properties.getAiGateway().getBaseUrl() + "/internal/ai/v1/chat/stream"))
                .timeout(STREAM_READ_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .header(HEADER_TENANT_ID, String.valueOf(tenantId))
                .header(HEADER_CALLER_SERVICE, CALLER_SERVICE_KB)
                .header(HEADER_BIZ_SCENE, bizScene)
                .header(HEADER_AI_PRIORITY, resolvePriority(bizScene));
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

    private static String resolvePriority(String bizScene) {
        return (bizScene != null && OFFLINE_BIZ_SCENES.contains(bizScene.trim())) ? "OFFLINE" : "INTERACTIVE";
    }

    public record EmbeddingPayload(String logicCode, List<String> texts, Integer dimensions) {}

    public record ChatPayload(String logicCode, String systemPrompt, String userPrompt,
                              Double temperature, String jsonSchema, List<String> imageUrls) {
        public ChatPayload(String logicCode, String systemPrompt, String userPrompt,
                           Double temperature, String jsonSchema) {
            this(logicCode, systemPrompt, userPrompt, temperature, jsonSchema, null);
        }
    }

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
