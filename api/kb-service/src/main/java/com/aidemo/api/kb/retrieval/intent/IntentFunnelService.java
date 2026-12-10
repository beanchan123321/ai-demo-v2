package com.aidemo.api.kb.retrieval.intent;

import com.aidemo.api.kb.common.util.AiResultJsonCleaner;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.graph.OntologySchemaBuilder;
import com.aidemo.api.kb.retrieval.dto.IntentResult;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Set;

/**
 * 两级意图分析漏斗：
 * L1 (规则 + intent-fast) -> 拦截闲聊；
 * L2 (intent-router + 本体 Schema 注入) -> 输出 Query 改写、核心实体与多跳判定。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IntentFunnelService {

    private static final String BIZ_SCENE_L1 = "kb-intent-l1";
    private static final String BIZ_SCENE_L2 = "kb-intent-l2";
    private static final Set<String> CHITCHAT_KEYWORDS = Set.of(
            "你好", "您好", "嗨", "hi", "hello", "谢谢", "感谢", "再见", "拜拜", "你是谁"
    );
    private static final java.util.regex.Pattern COMPARE_OR_AGG_PATTERN = java.util.regex.Pattern.compile(
            "(对比|比较|区别|差异|汇总|统计|分别|所有|全部)");
    private static final java.util.regex.Pattern COMPARE_PATTERN = java.util.regex.Pattern.compile(
            "(对比|比较|区别|差异|vs|VS)");
    private static final java.util.regex.Pattern ENUM_PATTERN = java.util.regex.Pattern.compile(
            "(汇总|统计|分别|所有|全部|清单|有哪些|列出)");
    private static final java.util.regex.Pattern SCOPE_TOKEN_PATTERN = java.util.regex.Pattern.compile(
            "([A-Za-z0-9]+[-_][A-Za-z0-9_-]+|[A-Za-z]{2,}\\d{2,}[A-Za-z0-9-]*|[一二三四五六七八九十]+级)");
    private static final List<String> NEGATION_QUALIFIERS = List.of(
            "不得", "严禁", "禁止", "除了", "除外", "仅限", "不适用", "不能", "不可", "不要", "不是", "没有", "未", "不", "非", "无", "只"
    );
    private static final java.util.regex.Pattern REALTIME_OR_CALC_PATTERN = java.util.regex.Pattern.compile(
            "(我的(?:当前|本月|今年|实时|剩余)|实时(?:数据|余额|库存|订单)|计算|求和|平均值|税后|折算|总计)");

    private static final String L1_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "intent": { "type": "string", "enum": ["CHITCHAT", "WIKI_LOOKUP", "COMPLEX_QA"] }
              },
              "required": ["intent"],
              "additionalProperties": false
            }
            """;

    private static final String L2_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "rewrittenQuery": { "type": "string" },
                "entities": { "type": "array", "items": { "type": "string" } },
                "targetScopeKeys": { "type": "array", "items": { "type": "string" } },
                "queryShape": { "type": "string", "enum": ["SINGLE_ENTITY", "COMPARISON", "ENUMERATION"] },
                "categoryIds": { "type": "array", "items": { "type": "integer" } },
                "needGraph": { "type": "boolean" },
                "needDetail": { "type": "boolean" }
              },
              "required": ["rewrittenQuery", "entities", "categoryIds", "needGraph", "needDetail"],
              "additionalProperties": false
            }
            """;

    private final AiGatewayClient aiGatewayClient;
    private final OntologySchemaBuilder ontologySchemaBuilder;
    private final IngestionProperties properties;
    private final ObjectMapper objectMapper;

    public IntentResult analyze(long tenantId, String query) {
        String trimmed = query != null ? query.trim() : "";
        if (!StringUtils.hasText(trimmed) || isRuleChitchat(trimmed)) {
            IntentResult res = new IntentResult();
            res.setL1Intent(IntentResult.L1Intent.CHITCHAT);
            res.setRewrittenQuery(trimmed);
            return res;
        }

        IntentResult.L1Intent l1 = classifyL1(tenantId, trimmed);
        if (l1 == IntentResult.L1Intent.CHITCHAT) {
            IntentResult res = new IntentResult();
            res.setL1Intent(IntentResult.L1Intent.CHITCHAT);
            res.setRewrittenQuery(trimmed);
            return res;
        }

        return routeL2(tenantId, trimmed, l1);
    }

    private boolean isRuleChitchat(String q) {
        String lower = q.toLowerCase();
        return CHITCHAT_KEYWORDS.contains(lower);
    }

    private IntentResult.L1Intent classifyL1(long tenantId, String query) {
        try {
            AiGatewayClient.ChatResult res = aiGatewayClient.chatCompletion(
                    tenantId, BIZ_SCENE_L1,
                    properties.getAiGateway().getIntentFastLogicCode(),
                    "你是企业知识库意图初筛分类器。判断用户输入属于 CHITCHAT(闲聊/寒暄)、WIKI_LOOKUP(概念/百科查询) 还是 COMPLEX_QA(复杂业务/规则/多跳推理问答)。",
                    query, 0.0, L1_SCHEMA);
            if (res != null && StringUtils.hasText(res.getContent())) {
                L1Output out = objectMapper.readValue(AiResultJsonCleaner.clean(res.getContent()), L1Output.class);
                if (out.getIntent() != null) {
                    return IntentResult.L1Intent.valueOf(out.getIntent());
                }
            }
        } catch (Exception ex) {
            log.warn("L1 意图分类降级为 COMPLEX_QA: {}", ex.getMessage());
        }
        return IntentResult.L1Intent.COMPLEX_QA;
    }

    private IntentResult routeL2(long tenantId, String query, IntentResult.L1Intent l1) {
        OntologySchemaBuilder.OntologySnapshot ontology = ontologySchemaBuilder.buildForTenant(tenantId);
        String basePrompt = properties.getAiGateway().getIntentL2SystemPrompt();
        String sysPrompt = (StringUtils.hasText(basePrompt) ? basePrompt : "")
                + (ontology.empty() ? "" : "\n" + ontology.promptDescription());
        try {
            AiGatewayClient.ChatResult res = aiGatewayClient.chatCompletion(
                    tenantId, BIZ_SCENE_L2,
                    properties.getAiGateway().getIntentRouterLogicCode(),
                    sysPrompt, query, 0.0, L2_SCHEMA);
            if (res != null && StringUtils.hasText(res.getContent())) {
                L2Output out = objectMapper.readValue(AiResultJsonCleaner.clean(res.getContent()), L2Output.class);
                IntentResult intent = new IntentResult();
                intent.setL1Intent(l1);
                String candidateRewrite = StringUtils.hasText(out.getRewrittenQuery()) ? out.getRewrittenQuery() : query;
                intent.setRewrittenQuery(preserveNegationAndQualifiers(query, candidateRewrite));
                intent.setEntities(out.getEntities() != null ? out.getEntities() : List.of());
                intent.setTargetScopeKeys(out.getTargetScopeKeys() != null ? out.getTargetScopeKeys() : List.of());
                if (StringUtils.hasText(out.getQueryShape())) {
                    try {
                        intent.setQueryShape(IntentResult.QueryShape.valueOf(out.getQueryShape().trim().toUpperCase()));
                    } catch (IllegalArgumentException ignored) {
                        intent.setQueryShape(IntentResult.QueryShape.SINGLE_ENTITY);
                    }
                }
                intent.setCategoryIds(out.getCategoryIds() != null ? out.getCategoryIds() : List.of());
                intent.setNeedGraph(out.isNeedGraph());
                intent.setNeedDetail(out.isNeedDetail());
                enrichRoutingAndSubQueries(intent, query);
                return intent;
            }
        } catch (Exception ex) {
            log.warn("L2 语义路由降级为原始查询: {}", ex.getMessage());
        }
        IntentResult fallback = new IntentResult();
        fallback.setL1Intent(l1);
        fallback.setRewrittenQuery(query);
        fallback.setNeedDetail(l1 == IntentResult.L1Intent.COMPLEX_QA);
        enrichRoutingAndSubQueries(fallback, query);
        return fallback;
    }

    /** 否定与限定词保真校验（B3-1）：若原句含否定/排除/限定词而改写结果全部丢失，则强制回退原句。 */
    static String preserveNegationAndQualifiers(String rawQuery, String rewrittenQuery) {
        if (!StringUtils.hasText(rawQuery) || !StringUtils.hasText(rewrittenQuery)) {
            return StringUtils.hasText(rewrittenQuery) ? rewrittenQuery : rawQuery;
        }
        List<String> requiredTokens = new java.util.ArrayList<>();
        for (String token : NEGATION_QUALIFIERS) {
            if (rawQuery.contains(token)) {
                requiredTokens.add(token);
            }
        }
        if (requiredTokens.isEmpty()) {
            return rewrittenQuery;
        }
        for (String token : requiredTokens) {
            if (rewrittenQuery.contains(token)) {
                return rewrittenQuery;
            }
        }
        log.warn("L2 改写丢失原句否定/限定词 {}，强制回退原问句保真: raw={}, rewritten={}",
                requiredTokens, rawQuery, rewrittenQuery);
        return rawQuery;
    }

    /** 补全横向对比/全局汇总子查询拆解、查询形态与 targetScopeKeys 提取。 */
    private static void enrichRoutingAndSubQueries(IntentResult intent, String rawQuery) {
        String base = StringUtils.hasText(intent.getRewrittenQuery()) ? intent.getRewrittenQuery() : rawQuery;
        if (!StringUtils.hasText(base)) {
            return;
        }
        if (intent.getQueryShape() == IntentResult.QueryShape.SINGLE_ENTITY) {
            if (COMPARE_PATTERN.matcher(base).find()) {
                intent.setQueryShape(IntentResult.QueryShape.COMPARISON);
            } else if (ENUM_PATTERN.matcher(base).find()) {
                intent.setQueryShape(IntentResult.QueryShape.ENUMERATION);
            }
        }
        if (intent.getTargetScopeKeys() == null || intent.getTargetScopeKeys().isEmpty()) {
            java.util.List<String> extractedScopes = new java.util.ArrayList<>();
            java.util.regex.Matcher m = SCOPE_TOKEN_PATTERN.matcher(rawQuery != null ? rawQuery : base);
            while (m.find()) {
                String tok = m.group(1);
                if (!extractedScopes.contains(tok)) {
                    extractedScopes.add(tok);
                }
            }
            if (!extractedScopes.isEmpty()) {
                intent.setTargetScopeKeys(extractedScopes);
            }
        }
        if (REALTIME_OR_CALC_PATTERN.matcher(base).find()) {
            intent.setNeedRealtimeData(true);
            intent.setRouteTarget(base.contains("计算") || base.contains("求和") || base.contains("平均")
                    ? "CALC_TOOL" : "ONTOLOGY_DW");
        }
        if (COMPARE_OR_AGG_PATTERN.matcher(base).find()) {
            intent.setNeedGraph(true);
            if (!"CALC_TOOL".equals(intent.getRouteTarget()) && !"ONTOLOGY_DW".equals(intent.getRouteTarget())) {
                intent.setRouteTarget("WIKI_GRAPH");
            }
            if (intent.getSubQueries() == null || intent.getSubQueries().isEmpty()) {
                intent.setSubQueries(splitComparisonSubQueries(base));
            }
        }
    }

    private static List<String> splitComparisonSubQueries(String query) {
        String cleaned = query.replaceAll("(?:有什么区别|怎么对比|区别是什么|的差异|对比|比较|分别)", " ").trim();
        String[] parts = cleaned.split("[与和及、,，/]+");
        List<String> subs = new java.util.ArrayList<>();
        for (String p : parts) {
            String t = p.trim();
            if (t.length() >= 2 && subs.size() < 4) {
                subs.add(t);
            }
        }
        return subs.size() >= 2 ? subs : List.of(query);
    }

    @Data
    public static class L1Output {
        private String intent;
    }

    @Data
    public static class L2Output {
        private String rewrittenQuery;
        private List<String> entities;
        private List<String> targetScopeKeys;
        private String queryShape;
        private List<Long> categoryIds;
        private boolean needGraph;
        private boolean needDetail;
    }
}
