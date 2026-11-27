package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.dto.ChatCompletionRequest;
import com.aidemo.api.aigateway.dto.ChatCompletionResponse;
import com.aidemo.api.aigateway.dto.EmbeddingRequest;
import com.aidemo.api.aigateway.dto.EmbeddingResponse;
import com.aidemo.api.aigateway.dto.RerankRequest;
import com.aidemo.api.aigateway.dto.RerankResponse;
import com.aidemo.api.aigateway.entity.AiModelConfig;
import com.aidemo.common.exception.BusinessException;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 内部 AI 统一调用服务：集成护栏拦截、租户配额熔断、TraceId 透传与用量审计。
 */
@Service
public class AiInvokeService {

    private final DynamicModelFactory dynamicModelFactory;
    private final UsageLogService usageLogService;
    private final GuardrailService guardrailService;
    private final TenantQuotaService tenantQuotaService;

    public AiInvokeService(DynamicModelFactory dynamicModelFactory, UsageLogService usageLogService) {
        this(dynamicModelFactory, usageLogService, new GuardrailService(List.of()), null);
    }

    @Autowired
    public AiInvokeService(DynamicModelFactory dynamicModelFactory,
                           UsageLogService usageLogService,
                           GuardrailService guardrailService,
                           TenantQuotaService tenantQuotaService) {
        this.dynamicModelFactory = dynamicModelFactory;
        this.usageLogService = usageLogService;
        this.guardrailService = guardrailService;
        this.tenantQuotaService = tenantQuotaService;
    }

    public EmbeddingResponse embed(Long tenantId,
                                   String traceId,
                                   String callerService,
                                   String bizScene,
                                   EmbeddingRequest req) {
        long start = System.currentTimeMillis();
        String actualModel = null;
        try {
            if (tenantQuotaService != null) {
                tenantQuotaService.checkQuotaBeforeCall(tenantId);
            }
            DynamicModelFactory.CachedEmbeddingEntry entry =
                    dynamicModelFactory.getEmbeddingModel(tenantId, req.getLogicCode());
            AiModelConfig config = entry.config();
            actualModel = config.getActualModelName();

            OpenAiEmbeddingOptions.Builder optBuilder = OpenAiEmbeddingOptions.builder().model(actualModel);
            if (req.getDimensions() != null && req.getDimensions() > 0) {
                optBuilder.dimensions(req.getDimensions());
            }
            org.springframework.ai.embedding.EmbeddingResponse response = entry.model().call(
                    new org.springframework.ai.embedding.EmbeddingRequest(req.getTexts(), optBuilder.build()));
            List<float[]> vectors = response.getResults().stream().map(Embedding::getOutput).toList();
            int totalTokens = response.getMetadata() != null && response.getMetadata().getUsage() != null
                    ? response.getMetadata().getUsage().getTotalTokens() : 0;
            if (tenantQuotaService != null) {
                tenantQuotaService.recordTokenUsage(tenantId, totalTokens);
            }
            usageLogService.recordAsync(tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                    actualModel, totalTokens, 0, System.currentTimeMillis() - start, "SUCCESS", null);
            return new EmbeddingResponse(actualModel, vectors, totalTokens);
        } catch (RuntimeException ex) {
            usageLogService.recordAsync(tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                    actualModel, 0, 0, System.currentTimeMillis() - start, "FAILED", ex.getMessage());
            throw ex;
        }
    }

    public ChatCompletionResponse chat(Long tenantId,
                                       String traceId,
                                       String callerService,
                                       String bizScene,
                                       ChatCompletionRequest req) {
        long start = System.currentTimeMillis();
        String actualModel = null;
        try {
            if (tenantQuotaService != null) {
                tenantQuotaService.checkQuotaBeforeCall(tenantId);
            }
            if (guardrailService != null) {
                try {
                    guardrailService.checkInput(req.getUserPrompt());
                } catch (BusinessException blocked) {
                    usageLogService.recordAsync(tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                            null, 0, 0, System.currentTimeMillis() - start, "BLOCKED", blocked.getMessage());
                    throw blocked;
                }
            }
            DynamicModelFactory.CachedChatEntry entry =
                    dynamicModelFactory.getChatModel(tenantId, req.getLogicCode());
            actualModel = entry.config().getActualModelName();

            Prompt prompt = buildPrompt(actualModel, req);
            ChatResponse response = entry.model().call(prompt);
            String rawContent = response.getResult() != null && response.getResult().getOutput() != null
                    ? response.getResult().getOutput().getText() : "";
            String safeContent = guardrailService != null ? guardrailService.sanitizeOutput(rawContent) : rawContent;

            Usage usage = response.getMetadata() != null ? response.getMetadata().getUsage() : null;
            int inputTokens = usage != null && usage.getPromptTokens() != null ? usage.getPromptTokens() : 0;
            int outputTokens = usage != null && usage.getCompletionTokens() != null ? usage.getCompletionTokens() : 0;
            if (tenantQuotaService != null) {
                tenantQuotaService.recordTokenUsage(tenantId, (long) inputTokens + outputTokens);
            }
            usageLogService.recordAsync(tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                    actualModel, inputTokens, outputTokens, System.currentTimeMillis() - start, "SUCCESS", null);
            return new ChatCompletionResponse(actualModel, safeContent, inputTokens, outputTokens);
        } catch (BusinessException ex) {
            if (!ex.getMessage().contains("护栏")) {
                usageLogService.recordAsync(tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                        actualModel, 0, 0, System.currentTimeMillis() - start, "FAILED", ex.getMessage());
            }
            throw ex;
        } catch (RuntimeException ex) {
            usageLogService.recordAsync(tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                    actualModel, 0, 0, System.currentTimeMillis() - start, "FAILED", ex.getMessage());
            throw ex;
        }
    }

    public Flux<ServerSentEvent<String>> stream(Long tenantId,
                                                String traceId,
                                                String callerService,
                                                String bizScene,
                                                ChatCompletionRequest req) {
        long start = System.currentTimeMillis();
        if (tenantQuotaService != null) {
            tenantQuotaService.checkQuotaBeforeCall(tenantId);
        }
        if (guardrailService != null) {
            try {
                guardrailService.checkInput(req.getUserPrompt());
            } catch (BusinessException blocked) {
                usageLogService.recordAsync(tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                        null, 0, 0, System.currentTimeMillis() - start, "BLOCKED", blocked.getMessage());
                throw blocked;
            }
        }
        DynamicModelFactory.CachedChatEntry entry =
                dynamicModelFactory.getChatModel(tenantId, req.getLogicCode());
        String actualModel = entry.config().getActualModelName();
        Prompt prompt = buildPrompt(actualModel, req);
        AtomicInteger inputTokens = new AtomicInteger(0);
        AtomicInteger outputTokens = new AtomicInteger(0);

        return entry.model().stream(prompt)
                .map(resp -> {
                    Usage usage = resp.getMetadata() != null ? resp.getMetadata().getUsage() : null;
                    if (usage != null) {
                        if (usage.getPromptTokens() != null && usage.getPromptTokens() > 0) {
                            inputTokens.set(usage.getPromptTokens());
                        }
                        if (usage.getCompletionTokens() != null && usage.getCompletionTokens() > 0) {
                            outputTokens.set(usage.getCompletionTokens());
                        }
                    }
                    String text = resp.getResult() != null && resp.getResult().getOutput() != null
                            ? resp.getResult().getOutput().getText() : "";
                    String safeText = guardrailService != null && text != null
                            ? guardrailService.sanitizeOutput(text) : (text != null ? text : "");
                    return ServerSentEvent.<String>builder()
                            .event("delta")
                            .data(safeText)
                            .build();
                })
                .doOnComplete(() -> {
                    if (tenantQuotaService != null) {
                        tenantQuotaService.recordTokenUsage(tenantId, (long) inputTokens.get() + outputTokens.get());
                    }
                    usageLogService.recordAsync(
                            tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                            actualModel, inputTokens.get(), outputTokens.get(),
                            System.currentTimeMillis() - start, "SUCCESS", null);
                })
                .doOnError(err -> usageLogService.recordAsync(
                        tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                        actualModel, 0, 0,
                        System.currentTimeMillis() - start, "FAILED", err.getMessage()));
    }

    public RerankResponse rerank(Long tenantId,
                                 String callerService,
                                 String bizScene,
                                 RerankRequest req) {
        return rerank(tenantId, null, callerService, bizScene, req);
    }

    @SuppressWarnings("unchecked")
    public RerankResponse rerank(Long tenantId,
                                 String traceId,
                                 String callerService,
                                 String bizScene,
                                 RerankRequest req) {
        long start = System.currentTimeMillis();
        String actualModel = null;
        try {
            if (tenantQuotaService != null) {
                tenantQuotaService.checkQuotaBeforeCall(tenantId);
            }
            DynamicModelFactory.RerankTarget target =
                    dynamicModelFactory.getRerankTarget(tenantId, req.getLogicCode());
            actualModel = target.config().getActualModelName();
            int topN = req.getTopN() != null && req.getTopN() > 0
                    ? Math.min(req.getTopN(), req.getDocuments().size())
                    : req.getDocuments().size();

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", actualModel);
            body.put("query", req.getQuery());
            body.put("documents", req.getDocuments());
            body.put("top_n", topN);

            Map<String, Object> raw = invokeRerankEndpoint(target, body);
            List<Map<String, Object>> rawResults = raw != null
                    ? (List<Map<String, Object>>) raw.getOrDefault("results", List.of())
                    : List.of();
            List<RerankResponse.RerankItem> items = rawResults.stream()
                    .map(r -> new RerankResponse.RerankItem(
                            ((Number) r.get("index")).intValue(),
                            ((Number) r.getOrDefault("relevance_score", r.getOrDefault("score", 0.0))).doubleValue()))
                    .sorted(Comparator.comparingDouble(RerankResponse.RerankItem::getScore).reversed())
                    .limit(topN)
                    .toList();

            usageLogService.recordAsync(tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                    actualModel, 0, 0, System.currentTimeMillis() - start, "SUCCESS", null);
            return new RerankResponse(actualModel, items);
        } catch (RuntimeException ex) {
            usageLogService.recordAsync(tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                    actualModel, 0, 0, System.currentTimeMillis() - start, "FAILED", ex.getMessage());
            throw ex;
        }
    }

    private Prompt buildPrompt(String actualModel, ChatCompletionRequest req) {
        List<Message> messages = new ArrayList<>();
        String sysPrompt = req.getSystemPrompt();
        if (StringUtils.hasText(req.getJsonSchema())) {
            String schemaHint = "\n请严格只输出符合以下 JSON Schema 的纯 JSON 对象，禁止输出 ```json 代码块或任何额外解释：\n"
                    + req.getJsonSchema();
            sysPrompt = StringUtils.hasText(sysPrompt) ? sysPrompt + schemaHint : schemaHint.trim();
        }
        if (StringUtils.hasText(sysPrompt)) {
            messages.add(new SystemMessage(sysPrompt));
        }
        messages.add(new UserMessage(req.getUserPrompt()));

        OpenAiChatOptions.Builder optBuilder = OpenAiChatOptions.builder().model(actualModel);
        if (req.getTemperature() != null) {
            optBuilder.temperature(req.getTemperature());
        }
        if (StringUtils.hasText(req.getJsonSchema())) {
            optBuilder.outputSchema(req.getJsonSchema());
        }
        return new Prompt(messages, optBuilder.build());
    }

    protected Map<String, Object> invokeRerankEndpoint(DynamicModelFactory.RerankTarget target,
                                                       Map<String, Object> body) {
        String url = target.baseUrl().endsWith("/rerank") ? target.baseUrl() : target.baseUrl() + "/rerank";
        RestClient.RequestBodySpec spec = RestClient.create()
                .post()
                .uri(url)
                .contentType(MediaType.APPLICATION_JSON);
        if (StringUtils.hasText(target.apiKey())) {
            spec.header("Authorization", "Bearer " + target.apiKey());
        }
        Map<String, Object> resp = spec.body(body)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        if (resp == null) {
            throw new BusinessException(502, "精排模型返回为空");
        }
        return resp;
    }
}
