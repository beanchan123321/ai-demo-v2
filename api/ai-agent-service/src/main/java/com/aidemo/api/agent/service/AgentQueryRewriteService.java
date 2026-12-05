package com.aidemo.api.agent.service;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.dto.QueryRewriteResult;
import com.aidemo.api.agent.dto.QueryRewriteResult.DomainIntent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 前置问题重写与意图识别服务：
 * 1. 结合最近若干轮对话历史消解指代；
 * 2. 由模型判定意图清晰度与易混风险；
 * 3. 模型不可用或解析失败时平滑降级返回原始 query。
 *
 * <p>本类只保留通用编排形状（历史截断、JSON 清洗、降级顺序）。提示词、问候语快捷路径、
 * 模型别名链全部来自 {@code ai-agent.intent.*} 配置：换模型或改口径只改配置，不改代码。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentQueryRewriteService {

    static final String BIZ_SCENE = "agent-query-rewrite";

    /** 历史对话最多带入的条数，避免提示词随会话无限增长。 */
    private static final int MAX_HISTORY_MESSAGES = 6;
    /** 单条历史消息的最大字符数，超出截断并标注省略。 */
    private static final int MAX_HISTORY_CHARS = 300;
    /** 候选意图最多返回条数。 */
    private static final int MAX_CANDIDATE_OPTIONS = 2;

    private static final String HISTORY_PLACEHOLDER = "{history}";
    private static final String QUESTION_PLACEHOLDER = "{question}";
    private static final String THRESHOLD_PLACEHOLDER = "{threshold}";

    /** 输出契约：与评测集共用同一份资源，避免线上与评测各写一份 schema 而漂移。 */
    private static final String SCHEMA_RESOURCE = "/agent/intent-rewrite-schema.json";
    private static final String REWRITE_JSON_SCHEMA = readClasspathResource(SCHEMA_RESOURCE);

    /**
     * 内置结构化兜底提示词：只在 {@code ai-agent.intent.rewrite-system-prompt} 未配置时使用。
     *
     * <p>只描述输出契约与枚举语义，不含业务话术；业务口径的权威文本在配置中心。
     */
    private static final String DEFAULT_REWRITE_SYSTEM_PROMPT = """
            You are the pre-intent understanding and query rewriting assistant of an enterprise intelligence hub.
            Return exactly one JSON object and nothing else.
            1. When conversation history is present, resolve pronouns and references so that rewrittenQuery is
               self-contained; otherwise keep the original meaning.
            2. Classify domainIntent as one of ADMIN_OPS, KB_QA, MONITOR_TRIAGE, CHITCHAT, AMBIGUOUS.
            3. Provide confidence (0.0-1.0) and ambiguous (boolean). Generic verbs without a concrete action must be
               classified as AMBIGUOUS with ambiguous=true and confidence <= 0.55.
            4. When ambiguous is true or confidence is below {threshold}, return at most 2 candidateOptions;
               otherwise return an empty array.
            """;

    private static final String DEFAULT_PROMPT_WITH_HISTORY = HISTORY_PLACEHOLDER + "\n" + QUESTION_PLACEHOLDER;
    private static final String DEFAULT_PROMPT_WITHOUT_HISTORY = QUESTION_PLACEHOLDER;

    private final AiGatewayClient aiGatewayClient;
    private final AiAgentProperties properties;
    private final ObjectMapper objectMapper;
    /** 兜底提示词告警只打一次，避免每次请求都刷日志。 */
    private final AtomicBoolean fallbackPromptWarned = new AtomicBoolean(false);

    public QueryRewriteResult rewrite(String sessionId, List<String> recentMessages, String userQuery) {
        return rewrite(sessionId, recentMessages, userQuery, properties.getDefaultTenantId(), "");
    }

    public QueryRewriteResult rewrite(String sessionId, List<String> recentMessages, String userQuery,
                                      long tenantId, String traceId) {
        return rewriteWithAliases(sessionId, recentMessages, userQuery, tenantId, traceId,
                properties.resolveRewriteModelAliases());
    }

    /**
     * 用指定的模型别名链做一次意图判定。
     *
     * <p>线上路径传 {@code ai-agent.intent.rewrite-model-aliases} 解析出的链；评测路径传待比较的
     * 别名，使「换模型」可以用同一套题量化对比，而不需要改代码或改配置再重启。
     */
    public QueryRewriteResult rewriteWithAliases(String sessionId, List<String> recentMessages, String userQuery,
                                                 long tenantId, String traceId, List<String> modelAliases) {
        if (userQuery == null || userQuery.isBlank()) {
            return fallback(userQuery);
        }
        String trimmed = userQuery.trim();
        boolean hasHistory = recentMessages != null && !recentMessages.isEmpty();

        // 可选的延迟优化：仅当运维显式配置了问候语集合时才短路，默认空集即完全走模型。
        if (!hasHistory && isQuickGreeting(trimmed)) {
            return new QueryRewriteResult(trimmed, DomainIntent.CHITCHAT, 0.95, false, List.of(), true);
        }

        List<String> aliases = modelAliases == null ? List.of() : modelAliases;
        if (aliases.isEmpty()) {
            log.warn("意图判定未配置模型别名（ai-agent.intent.rewrite-model-aliases），"
                    + "跳过模型判定并回退原始 query: sessionId={}", sessionId);
            return fallback(trimmed);
        }

        String systemPrompt = resolveSystemPrompt();
        String userPrompt = buildUserPrompt(recentMessages, trimmed, hasHistory);
        String safeTraceId = traceId == null ? "" : traceId;
        List<String> failures = new ArrayList<>();
        for (String alias : aliases) {
            try {
                AiGatewayClient.ChatResult res = aiGatewayClient.chat(
                        tenantId, safeTraceId, BIZ_SCENE, alias, systemPrompt, userPrompt, REWRITE_JSON_SCHEMA);
                if (res == null || res.content() == null || res.content().isBlank()) {
                    failures.add(alias + ":empty-response");
                    log.warn("意图判定模型返回空响应，尝试下一个别名: sessionId={}, alias={}", sessionId, alias);
                    continue;
                }
                return parseResult(res.content(), trimmed);
            } catch (Exception ex) {
                failures.add(alias + ":" + ex.getMessage());
                log.warn("意图判定模型调用异常，尝试下一个别名: sessionId={}, alias={}, err={}",
                        sessionId, alias, ex.getMessage());
            }
        }
        log.warn("全部意图判定模型均不可用，回退原始 query: sessionId={}, failures={}", sessionId, failures);
        return fallback(trimmed);
    }

    private boolean isQuickGreeting(String trimmed) {
        Set<String> greetings = properties.resolveQuickGreetings();
        return !greetings.isEmpty() && greetings.contains(trimmed.toLowerCase(Locale.ROOT));
    }

    private String resolveSystemPrompt() {
        String prompt = properties.resolveRewriteSystemPrompt();
        if (prompt.isEmpty()) {
            if (fallbackPromptWarned.compareAndSet(false, true)) {
                log.warn("未配置 ai-agent.intent.rewrite-system-prompt，使用内置结构化兜底提示词");
            }
            prompt = DEFAULT_REWRITE_SYSTEM_PROMPT;
        }
        return prompt.replace(THRESHOLD_PLACEHOLDER, String.valueOf(properties.getRewriteConfidenceThreshold()));
    }

    private String buildUserPrompt(List<String> recentMessages, String question, boolean hasHistory) {
        String template = hasHistory
                ? orDefault(properties.resolveUserPromptWithHistoryTemplate(), DEFAULT_PROMPT_WITH_HISTORY)
                : orDefault(properties.resolveUserPromptWithoutHistoryTemplate(), DEFAULT_PROMPT_WITHOUT_HISTORY);
        String history = hasHistory ? renderHistory(recentMessages) : "";
        return template.replace(HISTORY_PLACEHOLDER, history).replace(QUESTION_PLACEHOLDER, question);
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isEmpty() ? fallback : value;
    }

    private static String readClasspathResource(String path) {
        try (InputStream in = AgentQueryRewriteService.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Missing classpath resource: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read classpath resource: " + path, ex);
        }
    }

    private static String renderHistory(List<String> recentMessages) {
        StringBuilder sb = new StringBuilder();
        int start = Math.max(0, recentMessages.size() - MAX_HISTORY_MESSAGES);
        for (int i = start; i < recentMessages.size(); i++) {
            String line = recentMessages.get(i);
            if (line == null || line.isBlank()) {
                continue;
            }
            String snippet = line.trim();
            if (snippet.length() > MAX_HISTORY_CHARS) {
                snippet = snippet.substring(0, MAX_HISTORY_CHARS) + "...";
            }
            sb.append(snippet).append('\n');
        }
        return sb.toString().stripTrailing();
    }

    private QueryRewriteResult parseResult(String rawContent, String rawQuery) throws Exception {
        String cleaned = rawContent.trim();
        if (cleaned.startsWith("```")) {
            int firstNl = cleaned.indexOf('\n');
            int lastFence = cleaned.lastIndexOf("```");
            if (firstNl > 0 && lastFence > firstNl) {
                cleaned = cleaned.substring(firstNl + 1, lastFence).trim();
            }
        }
        JsonNode node = objectMapper.readTree(cleaned);
        if (node.isObject() && "object".equalsIgnoreCase(node.path("type").asText(""))
                && node.has("properties") && node.get("properties").isObject()) {
            node = node.get("properties");
        }
        String rewritten = node.path("rewrittenQuery").asText("").trim();
        if (rewritten.isEmpty()) {
            rewritten = rawQuery;
        }
        DomainIntent intent = parseIntent(node.path("domainIntent").asText("AMBIGUOUS"));
        double confidence = node.has("confidence") && node.get("confidence").isNumber()
                ? Math.max(0.0, Math.min(1.0, node.get("confidence").asDouble()))
                : 1.0;
        boolean ambiguous = node.path("ambiguous").asBoolean(false);
        List<String> candidates = new ArrayList<>();
        JsonNode candNode = node.path("candidateOptions");
        if (candNode.isArray() && (ambiguous || confidence < properties.getRewriteConfidenceThreshold())) {
            for (JsonNode item : candNode) {
                if (candidates.size() >= MAX_CANDIDATE_OPTIONS) {
                    break;
                }
                String opt = item.asText("").trim();
                if (!opt.isEmpty()) {
                    candidates.add(opt);
                }
            }
        }
        boolean skipOntology = intent == DomainIntent.CHITCHAT
                && !ambiguous && confidence >= properties.getRewriteConfidenceThreshold();
        return new QueryRewriteResult(rewritten, intent, confidence, ambiguous, List.copyOf(candidates), skipOntology);
    }

    private static DomainIntent parseIntent(String raw) {
        if (raw == null || raw.isBlank()) {
            return DomainIntent.AMBIGUOUS;
        }
        try {
            return DomainIntent.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return DomainIntent.AMBIGUOUS;
        }
    }

    private static QueryRewriteResult fallback(String rawQuery) {
        return new QueryRewriteResult(rawQuery == null ? "" : rawQuery, DomainIntent.AMBIGUOUS, 1.0, false, List.of(), false);
    }
}
