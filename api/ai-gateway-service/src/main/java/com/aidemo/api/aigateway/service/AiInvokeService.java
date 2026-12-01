package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.dto.ChatCompletionRequest;
import com.aidemo.api.aigateway.dto.ChatCompletionResponse;
import com.aidemo.api.aigateway.dto.EmbeddingRequest;
import com.aidemo.api.aigateway.dto.EmbeddingResponse;
import com.aidemo.api.aigateway.dto.RerankRequest;
import com.aidemo.api.aigateway.dto.RerankResponse;
import com.aidemo.api.aigateway.entity.AiModelConfig;
import com.aidemo.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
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
@Slf4j
@Service
public class AiInvokeService {

    private static final String STATUS_SUCCESS = "SUCCESS";
    private static final String STATUS_FAILED = "FAILED";
    private static final String STATUS_BLOCKED = "BLOCKED";
    private static final int ERR_CODE_BAD_GATEWAY = 502;

    private final DynamicModelFactory dynamicModelFactory;
    private final UsageLogService usageLogService;
    private final GuardrailService guardrailService;
    private final TenantQuotaService tenantQuotaService;

    /**
     * 简化构造器：使用空护栏与空配额（测试或无治理场景）。
     *
     * @param dynamicModelFactory 动态模型工厂
     * @param usageLogService 用量审计服务
     */
    public AiInvokeService(DynamicModelFactory dynamicModelFactory, UsageLogService usageLogService) {
        this(dynamicModelFactory, usageLogService, new GuardrailService(List.of()), null);
    }

    /**
     * 完整构造器。
     *
     * @param dynamicModelFactory 动态模型工厂
     * @param usageLogService 用量审计服务
     * @param guardrailService 护栏服务
     * @param tenantQuotaService 租户配额服务
     */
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

    /**
     * 调用 Embedding 模型，包含配额检查、护栏跳过、Token 统计与审计。
     *
     * @param tenantId 租户 ID
     * @param traceId 追踪 ID
     * @param callerService 调用方服务标识
     * @param bizScene 业务场景标识
     * @param req Embedding 请求
     * @return Embedding 响应
     */
    public EmbeddingResponse embed(Long tenantId,
                                   String traceId,
                                   String callerService,
                                   String bizScene,
                                   EmbeddingRequest req) {
        long start = System.currentTimeMillis();
        String actualModel = null;
        try {
            checkTenantQuota(tenantId);
            DynamicModelFactory.CachedEmbeddingEntry entry =
                    dynamicModelFactory.getEmbeddingModel(tenantId, req.getLogicCode());
            actualModel = entry.config().getActualModelName();

            OpenAiEmbeddingOptions.Builder optBuilder = OpenAiEmbeddingOptions.builder().model(actualModel);
            if (req.getDimensions() != null && req.getDimensions() > 0) {
                optBuilder.dimensions(req.getDimensions());
            }
            org.springframework.ai.embedding.EmbeddingResponse response = entry.model().call(
                    new org.springframework.ai.embedding.EmbeddingRequest(req.getTexts(), optBuilder.build()));
            List<float[]> vectors = response.getResults().stream().map(Embedding::getOutput).toList();
            Usage embedUsage = null;
            if (response.getMetadata() != null) {
                embedUsage = response.getMetadata().getUsage();
            }
            int totalTokens = totalTokensOf(embedUsage);
            recordTokenUsage(tenantId, totalTokens);
            long latencyMs = System.currentTimeMillis() - start;
            usageLogService.recordAsync(tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                    actualModel, totalTokens, 0, latencyMs, STATUS_SUCCESS, null);
            log.info("AI Embedding 调用完成: tenantId={}, traceId={}, logicCode={}, model={}, tokens={}, latencyMs={}",
                    tenantId, traceId, req.getLogicCode(), actualModel, totalTokens, latencyMs);
            return new EmbeddingResponse(actualModel, vectors, totalTokens);
        } catch (RuntimeException ex) {
            log.warn("AI Embedding 调用失败: tenantId={}, traceId={}, logicCode={}, err={}",
                    tenantId, traceId, req.getLogicCode(), ex.getMessage());
            recordFailure(new AuditContext(tenantId, traceId, callerService, bizScene,
                    req.getLogicCode(), actualModel, start), ex);
            throw ex;
        }
    }

    /**
     * 同步调用 Chat 模型，包含配额、输入护栏、输出脱敏、Token 统计与审计。
     *
     * @param tenantId 租户 ID
     * @param traceId 追踪 ID
     * @param callerService 调用方服务标识
     * @param bizScene 业务场景标识
     * @param req Chat 请求
     * @return Chat 响应
     */
    public ChatCompletionResponse chat(Long tenantId,
                                       String traceId,
                                       String callerService,
                                       String bizScene,
                                       ChatCompletionRequest req) {
        long start = System.currentTimeMillis();
        String actualModel = null;
        try {
            checkTenantQuota(tenantId);
            checkGuardrailInput(tenantId, traceId, callerService, bizScene, req, start);
            DynamicModelFactory.CachedChatEntry entry =
                    dynamicModelFactory.getChatModel(tenantId, req.getLogicCode());
            actualModel = entry.config().getActualModelName();

            Prompt prompt = buildPrompt(actualModel, req);
            ChatResponse response = entry.model().call(prompt);
            String rawContent = textOf(response);
            String safeContent = sanitize(rawContent);

            Usage usage = null;
            if (response.getMetadata() != null) {
                usage = response.getMetadata().getUsage();
            }
            int inputTokens = promptTokensOf(usage);
            int outputTokens = completionTokensOf(usage);
            long totalTokensUsed = inputTokens;
            totalTokensUsed += outputTokens;
            recordTokenUsage(tenantId, totalTokensUsed);
            long latencyMs = System.currentTimeMillis() - start;
            usageLogService.recordAsync(tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                    actualModel, inputTokens, outputTokens, latencyMs, STATUS_SUCCESS, null);
            log.info("AI Chat 调用完成: tenantId={}, traceId={}, logicCode={}, model={}, inTokens={}, outTokens={}, latencyMs={}",
                    tenantId, traceId, req.getLogicCode(), actualModel, inputTokens, outputTokens, latencyMs);
            return new ChatCompletionResponse(actualModel, safeContent, inputTokens, outputTokens);
        } catch (BusinessException ex) {
            log.warn("AI Chat 业务阻断: tenantId={}, traceId={}, logicCode={}, reason={}",
                    tenantId, traceId, req.getLogicCode(), ex.getMessage());
            if (!ex.getMessage().contains("护栏")) {
                recordFailure(new AuditContext(tenantId, traceId, callerService, bizScene,
                        req.getLogicCode(), actualModel, start), ex);
            }
            throw ex;
        } catch (RuntimeException ex) {
            log.error("AI Chat 调用异常: tenantId={}, traceId={}, logicCode={}",
                    tenantId, traceId, req.getLogicCode(), ex);
            recordFailure(new AuditContext(tenantId, traceId, callerService, bizScene,
                    req.getLogicCode(), actualModel, start), ex);
            throw ex;
        }
    }

    /**
     * 流式调用 Chat 模型（SSE），逐块脱敏并在完成/失败时审计。
     *
     * @param tenantId 租户 ID
     * @param traceId 追踪 ID
     * @param callerService 调用方服务标识
     * @param bizScene 业务场景标识
     * @param req Chat 请求
     * @return SSE 事件流
     */
    public Flux<ServerSentEvent<String>> stream(Long tenantId,
                                                String traceId,
                                                String callerService,
                                                String bizScene,
                                                ChatCompletionRequest req) {
        long start = System.currentTimeMillis();
        checkTenantQuota(tenantId);
        checkGuardrailInput(tenantId, traceId, callerService, bizScene, req, start);
        DynamicModelFactory.CachedChatEntry entry =
                dynamicModelFactory.getChatModel(tenantId, req.getLogicCode());
        String actualModel = entry.config().getActualModelName();
        Prompt prompt = buildPrompt(actualModel, req);
        AtomicInteger inputTokens = new AtomicInteger(0);
        AtomicInteger outputTokens = new AtomicInteger(0);

        return entry.model().stream(prompt)
                .map(resp -> toDeltaEvent(resp, inputTokens, outputTokens))
                .doOnComplete(() -> completeStream(new StreamCompletion(tenantId, traceId, callerService,
                        bizScene, req.getLogicCode(), actualModel, inputTokens, outputTokens, start)))
                .doOnError(err -> usageLogService.recordAsync(
                        tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                        actualModel, 0, 0,
                        System.currentTimeMillis() - start, STATUS_FAILED, err.getMessage()));
    }

    /**
     * 精排调用（不带 traceId 的兼容重载）。
     *
     * @param tenantId 租户 ID
     * @param callerService 调用方服务标识
     * @param bizScene 业务场景标识
     * @param req 精排请求
     * @return 精排响应
     */
    public RerankResponse rerank(Long tenantId,
                                 String callerService,
                                 String bizScene,
                                 RerankRequest req) {
        return rerank(tenantId, null, callerService, bizScene, req);
    }

    /**
     * 精排调用：通过 HTTP 直连精排服务，包含配额检查、排序截断与审计。
     *
     * @param tenantId 租户 ID
     * @param traceId 追踪 ID
     * @param callerService 调用方服务标识
     * @param bizScene 业务场景标识
     * @param req 精排请求
     * @return 精排响应
     */
    public RerankResponse rerank(Long tenantId,
                                 String traceId,
                                 String callerService,
                                 String bizScene,
                                 RerankRequest req) {
        long start = System.currentTimeMillis();
        String actualModel = null;
        try {
            checkTenantQuota(tenantId);
            DynamicModelFactory.RerankTarget target =
                    dynamicModelFactory.getRerankTarget(tenantId, req.getLogicCode());
            actualModel = target.config().getActualModelName();
            int topN = resolveTopN(req);

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", actualModel);
            body.put("query", req.getQuery());
            body.put("documents", req.getDocuments());
            body.put("top_n", topN);

            Map<String, Object> raw = invokeRerankEndpoint(target, body);
            List<RerankResponse.RerankItem> items = extractRerankResults(raw)
                    .stream()
                    .map(AiInvokeService::toRerankItem)
                    .sorted(Comparator.comparingDouble(RerankResponse.RerankItem::getScore).reversed())
                    .limit(topN)
                    .toList();

            usageLogService.recordAsync(tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                    actualModel, 0, 0, System.currentTimeMillis() - start, STATUS_SUCCESS, null);
            return new RerankResponse(actualModel, items);
        } catch (RuntimeException ex) {
            recordFailure(new AuditContext(tenantId, traceId, callerService, bizScene,
                    req.getLogicCode(), actualModel, start), ex);
            throw ex;
        }
    }

    private void checkTenantQuota(Long tenantId) {
        if (tenantQuotaService != null) {
            tenantQuotaService.checkQuotaBeforeCall(tenantId);
        }
    }

    private void recordTokenUsage(Long tenantId, long tokens) {
        if (tenantQuotaService != null) {
            tenantQuotaService.recordTokenUsage(tenantId, tokens);
        }
    }

    private void checkGuardrailInput(Long tenantId,
                                     String traceId,
                                     String callerService,
                                     String bizScene,
                                     ChatCompletionRequest req,
                                     long start) {
        if (guardrailService == null) {
            return;
        }
        try {
            guardrailService.checkInput(req.getUserPrompt());
        } catch (BusinessException blocked) {
            usageLogService.recordAsync(tenantId, traceId, callerService, bizScene, req.getLogicCode(),
                    null, 0, 0, System.currentTimeMillis() - start, STATUS_BLOCKED, blocked.getMessage());
            throw blocked;
        }
    }

    /** 审计上下文（S107 参数打包）：失败/完成落库所需的调用方信息与起始时间 */
    private record AuditContext(Long tenantId, String traceId, String callerService,
                                String bizScene, String logicCode, String actualModel, long start) {
    }

    /** 流式调用完成审计上下文（S107 参数打包） */
    private record StreamCompletion(Long tenantId, String traceId, String callerService,
                                    String bizScene, String logicCode, String actualModel,
                                    AtomicInteger inputTokens, AtomicInteger outputTokens, long start) {
    }

    private void recordFailure(AuditContext ctx, RuntimeException ex) {
        usageLogService.recordAsync(ctx.tenantId(), ctx.traceId(), ctx.callerService(), ctx.bizScene(),
                ctx.logicCode(), ctx.actualModel(), 0, 0,
                System.currentTimeMillis() - ctx.start(), STATUS_FAILED, ex.getMessage());
    }

    private ServerSentEvent<String> toDeltaEvent(ChatResponse resp,
                                                 AtomicInteger inputTokens,
                                                 AtomicInteger outputTokens) {
        Usage usage = null;
        if (resp.getMetadata() != null) {
            usage = resp.getMetadata().getUsage();
        }
        if (promptTokensOf(usage) > 0) {
            inputTokens.set(promptTokensOf(usage));
        }
        if (completionTokensOf(usage) > 0) {
            outputTokens.set(completionTokensOf(usage));
        }
        String text = textOf(resp);
        String safeText = sanitize(text);
        return ServerSentEvent.<String>builder()
                .event("delta")
                .data(safeText)
                .build();
    }

    private void completeStream(StreamCompletion c) {
        // S2184：两个 AtomicInteger 相加会先在 int 域求和再扩宽，先转 long 避免溢出
        long totalTokensUsed = (long) c.inputTokens().get() + c.outputTokens().get();
        recordTokenUsage(c.tenantId(), totalTokensUsed);
        usageLogService.recordAsync(
                c.tenantId(), c.traceId(), c.callerService(), c.bizScene(), c.logicCode(),
                c.actualModel(), c.inputTokens().get(), c.outputTokens().get(),
                System.currentTimeMillis() - c.start(), STATUS_SUCCESS, null);
    }

    private String sanitize(String text) {
        if (guardrailService != null && text != null) {
            return guardrailService.sanitizeOutput(text);
        }
        if (text == null) {
            return "";
        }
        return text;
    }

    private static int resolveTopN(RerankRequest req) {
        if (req.getTopN() != null && req.getTopN() > 0) {
            return Math.min(req.getTopN(), req.getDocuments().size());
        }
        return req.getDocuments().size();
    }

    private static List<Map<String, Object>> extractRerankResults(Map<String, Object> raw) {
        if (raw == null) {
            return List.of();
        }
        Object results = raw.getOrDefault("results", List.of());
        List<Map<String, Object>> typed = new ArrayList<>();
        if (results instanceof List<?> rawList) {
            for (Object item : rawList) {
                if (item instanceof Map<?, ?> mapItem) {
                    typed.add(toStringKeyMap(mapItem));
                }
            }
        }
        return typed;
    }

    private static RerankResponse.RerankItem toRerankItem(Map<String, Object> raw) {
        int index = ((Number) raw.get("index")).intValue();
        double score = ((Number) raw.getOrDefault("relevance_score", raw.getOrDefault("score", 0.0))).doubleValue();
        return new RerankResponse.RerankItem(index, score);
    }

    private static Map<String, Object> toStringKeyMap(Map<?, ?> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            if (entry.getKey() != null) {
                result.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        return result;
    }

    private static String textOf(ChatResponse resp) {
        if (resp.getResult() != null && resp.getResult().getOutput() != null) {
            String text = resp.getResult().getOutput().getText();
            if (text != null) {
                return text;
            }
        }
        return "";
    }

    private static int totalTokensOf(Usage usage) {
        if (usage == null) {
            return 0;
        }
        return usage.getTotalTokens();
    }

    private static int promptTokensOf(Usage usage) {
        if (usage != null && usage.getPromptTokens() != null) {
            return usage.getPromptTokens();
        }
        return 0;
    }

    private static int completionTokensOf(Usage usage) {
        if (usage != null && usage.getCompletionTokens() != null) {
            return usage.getCompletionTokens();
        }
        return 0;
    }

    private Prompt buildPrompt(String actualModel, ChatCompletionRequest req) {
        List<Message> messages = new ArrayList<>();
        String sysPrompt = req.getSystemPrompt();
        if (StringUtils.hasText(req.getJsonSchema())) {
            String schemaHint = "\n请严格只输出符合以下 JSON Schema 的纯 JSON 对象，禁止输出 ```json 代码块或任何额外解释：\n"
                    + req.getJsonSchema();
            sysPrompt = buildSysPrompt(sysPrompt, schemaHint);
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

    private static String buildSysPrompt(String sysPrompt, String schemaHint) {
        if (StringUtils.hasText(sysPrompt)) {
            return sysPrompt + schemaHint;
        }
        return schemaHint.trim();
    }

    /**
     * 调用精排服务 HTTP 端点（测试通过子类覆写以模拟外部服务）。
     *
     * @param target 精排目标
     * @param body 请求体
     * @return 精排原始响应
     */
    protected Map<String, Object> invokeRerankEndpoint(DynamicModelFactory.RerankTarget target,
                                                       Map<String, Object> body) {
        String url = buildRerankUrl(target.baseUrl());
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
            throw new BusinessException(ERR_CODE_BAD_GATEWAY, "精排模型返回为空");
        }
        return resp;
    }

    private static String buildRerankUrl(String baseUrl) {
        if (baseUrl.endsWith("/rerank")) {
            return baseUrl;
        }
        return baseUrl + "/rerank";
    }
}
