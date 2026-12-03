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

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 前置问题重写与轻量意图识别服务：
 * 1. 结合最近 3~5 轮对话历史消解指代；
 * 2. 判定意图清晰度与易混风险；
 * 3. 网关异常或解析失败时平滑降级返回原始 query。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentQueryRewriteService {

    static final String BIZ_SCENE = "agent-query-rewrite";

    private static final Set<String> SIMPLE_GREETINGS = Set.of(
            "你好", "您好", "hi", "hello", "hey", "早上好", "下午好", "晚上好", "谢谢", "感谢", "再见");

    private static final String REWRITE_JSON_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "rewrittenQuery": {"type": "string"},
                "domainIntent": {"type": "string", "enum": ["ADMIN_OPS", "KB_QA", "MONITOR_TRIAGE", "CHITCHAT", "AMBIGUOUS"]},
                "confidence": {"type": "number"},
                "ambiguous": {"type": "boolean"},
                "candidateOptions": {
                  "type": "array",
                  "items": {"type": "string"}
                }
              },
              "required": ["rewrittenQuery", "domainIntent", "confidence", "ambiguous"]
            }
            """;

    private static final String SYSTEM_PROMPT = """
            你是企业智能中枢的前置意图理解与问题重写助手。
            任务：
            1. 若存在历史对话，请结合最近对话消解指代词（如“他”、“这个账号”、“刚才那个”），输出语义完整独立的 rewrittenQuery；若无历史或原句已完整，保持原意。
            2. 判定 domainIntent：ADMIN_OPS（明确指定了具体动作的组织/用户/角色/权限操作）、KB_QA（制度/文档/知识问答）、MONITOR_TRIAGE（告警/排障）、CHITCHAT（寒暄闲聊）、AMBIGUOUS（意图模糊、缺少具体动作动词或命中易混语义）。
            3. 给出 confidence（0.0~1.0）与 ambiguous（boolean）：
               - 只要用户使用了泛化模糊动词（如“处理一下张三的账号”、“搞一下这个用户”、“帮我弄一下权限”、“看下那个问题”），未明确指出具体操作（如停用账号 vs 离职回收 vs 重置密码 vs 查询详情），必须判定为 domainIntent="AMBIGUOUS"、ambiguous=true、confidence <= 0.55！
            4. 仅当 ambiguous=true 或 confidence < 0.7 时，在 candidateOptions 中给出最多 2 个最可能的候选意图描述（简短清晰，如 ["停用张三的账号", "离职回收张三的账号与权限"]）；否则返回空数组。
            """;

    private final AiGatewayClient aiGatewayClient;
    private final AiAgentProperties properties;
    private final ObjectMapper objectMapper;

    public QueryRewriteResult rewrite(String sessionId, List<String> recentMessages, String userQuery) {
        return rewrite(sessionId, recentMessages, userQuery, properties.getDefaultTenantId(), "");
    }

    public QueryRewriteResult rewrite(String sessionId, List<String> recentMessages, String userQuery,
                                      long tenantId, String traceId) {
        if (userQuery == null || userQuery.isBlank()) {
            return fallback(userQuery);
        }
        String trimmed = userQuery.trim();
        boolean hasHistory = recentMessages != null && !recentMessages.isEmpty();

        // 单轮快速放行：无历史且为明确简单问候时直接标记纯闲聊并跳过本体工具
        if (!hasHistory && SIMPLE_GREETINGS.contains(trimmed.toLowerCase())) {
            return new QueryRewriteResult(trimmed, DomainIntent.CHITCHAT, 0.95, false, List.of(), true);
        }

        StringBuilder userPrompt = new StringBuilder();
        if (hasHistory) {
            userPrompt.append("【历史对话】\n");
            int start = Math.max(0, recentMessages.size() - 6);
            for (int i = start; i < recentMessages.size(); i++) {
                String line = recentMessages.get(i);
                if (line != null && !line.isBlank()) {
                    String snippet = line.trim();
                    if (snippet.length() > 300) {
                        snippet = snippet.substring(0, 300) + "...";
                    }
                    userPrompt.append(snippet).append('\n');
                }
            }
            userPrompt.append('\n');
        }
        userPrompt.append("【最新问题】\n").append(trimmed);

        try {
            AiGatewayClient.ChatResult res = aiGatewayClient.chat(
                    tenantId, traceId == null ? "" : traceId, BIZ_SCENE,
                    properties.getRewriteModelAlias(), SYSTEM_PROMPT, userPrompt.toString(), REWRITE_JSON_SCHEMA);
            if (res == null || res.content() == null || res.content().isBlank()) {
                log.warn("前置重写返回空响应，降级使用原始 query: sessionId={}", sessionId);
                return fallback(trimmed);
            }
            return parseResult(res.content(), trimmed);
        } catch (Exception ex) {
            log.warn("前置问题重写异常，降级使用原始 query: sessionId={}, err={}", sessionId, ex.getMessage());
            return fallback(trimmed);
        }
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
                if (candidates.size() >= 2) {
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
