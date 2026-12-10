package com.aidemo.api.agent.dag;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DAG KB 节点执行器：支持 {@code ENTITY_RECALL_MODE}（实体主键三路并集召回）与 {@code QA_MODE}（常规知识检索）。
 */
@Component
@RequiredArgsConstructor
public class KbNodeExecutor implements DagNodeExecutor {

    public static final String MODE_ENTITY_RECALL = "ENTITY_RECALL_MODE";
    public static final String MODE_QA = "QA_MODE";

    private final InternalServiceClient serviceClient;
    private final AiAgentProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public DagPlan.AgentKind supportedKind() {
        return DagPlan.AgentKind.KB;
    }

    @Override
    public AgentEvidence execute(DagPlan.DagNode node, Map<String, Object> resolvedInput,
                                 AgentExecutionContext execCtx, TenantContext.Ctx tenantCtx, String traceId) {
        Map<String, Object> params = mergeParams(node.params(), resolvedInput);
        String retrievalMode = str(params.get("retrievalMode"));
        String entityType = str(params.get("entityType"));
        boolean entityRecall = MODE_ENTITY_RECALL.equalsIgnoreCase(retrievalMode)
                || (retrievalMode == null && entityType != null);
        if (entityRecall) {
            return executeEntityRecall(node.stepId(), params, tenantCtx, traceId);
        }
        return executeQa(node.stepId(), params, tenantCtx, traceId);
    }

    private AgentEvidence executeEntityRecall(String stepId, Map<String, Object> params,
                                              TenantContext.Ctx tenantCtx, String traceId) {
        String entityType = str(params.get("entityType"));
        String query = str(params.get("query"));
        if (entityType == null || query == null) {
            throw new BusinessException(400, "ENTITY_RECALL_MODE requires entityType and query");
        }
        // 先核对 Ontology KnowledgeEntityBinding；未配置时直接报错，不降级猜测
        InternalServiceClient.EntityBindingInfo binding = serviceClient.fetchEntityBinding(entityType, tenantCtx, traceId);
        if (binding == null) {
            throw new BusinessException(404, "Entity binding not configured: " + entityType);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", query);
        body.put("entityType", entityType);
        if (params.get("kbId") != null) {
            body.put("kbId", params.get("kbId"));
        }
        int defaultTopK = properties.getDag() != null ? properties.getDag().getEntityRecallTopK() : 100;
        body.put("topK", params.get("topK") != null ? params.get("topK") : defaultTopK);
        if (params.get("bizEntity") != null) {
            body.put("bizEntity", params.get("bizEntity"));
        }
        if ("ALIAS_RESOLVE".equalsIgnoreCase(binding.idStrategy())) {
            body.put("idKindHint", "CANDIDATE_NAME");
        }

        JsonNode data = serviceClient.postJson(InternalServiceClient.SVC_KB, "/internal/kb/entity-recall",
                body, tenantCtx, traceId);
        List<String> entityIds = readStringList(data.path("entityIds"));
        String idKind = data.path("idKind").asText("PRIMARY_KEY");
        boolean truncated = data.path("truncated").asBoolean(false);
        int total = data.path("totalBeforeTruncate").asInt(entityIds.size());
        int topK = data.path("topK").asInt(defaultTopK);
        List<AgentEvidence.CitationRef> citations = readCitations(data.path("citations"));

        // summary 严禁写入 entityIds 列表，仅写入统计数与截断提示
        String summary = "KB entity_recall(" + entityType + "): count=" + entityIds.size()
                + ", idKind=" + idKind
                + ", truncated=" + truncated + (truncated ? " (topK=" + topK + ")" : "") + ".";

        AgentEvidence.ExtractedEntities extracted = new AgentEvidence.ExtractedEntities(
                entityType, idKind, entityIds, "PRIMARY_KEY".equals(idKind), truncated, total);
        return new AgentEvidence(stepId, AgentEvidence.SourceType.KNOWLEDGE_BASE, summary, data, citations, extracted);
    }

    private AgentEvidence executeQa(String stepId, Map<String, Object> params,
                                    TenantContext.Ctx tenantCtx, String traceId) {
        String query = str(params.get("query"));
        if (query == null) {
            throw new BusinessException(400, "KB QA_MODE requires query");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", query);
        String kbIdStr = str(params.get("kbId"));
        if (kbIdStr != null) {
            body.put("kbId", Long.valueOf(kbIdStr));
        }
        body.put("topK", params.get("topK") != null ? params.get("topK") : 5);
        if (params.get("rerankEnabled") != null) {
            body.put("rerankEnabled", params.get("rerankEnabled"));
        }
        JsonNode data = serviceClient.postJson(InternalServiceClient.SVC_KB, "/api/kb/retrieval/debug",
                body, tenantCtx, traceId);
        List<String> snippets = new ArrayList<>();
        List<AgentEvidence.CitationRef> citations = new ArrayList<>();
        if (data.path("hits").isArray()) {
            for (JsonNode h : data.get("hits")) {
                String title = h.path("docTitle").asText("");
                snippets.add("[" + title + "] " + h.path("content").asText(""));
                long chunkId = h.path("chunkId").asLong(0L);
                citations.add(new AgentEvidence.CitationRef("CHUNK", h.path("docId").asText(""),
                        title, chunkId > 0 ? List.of(chunkId) : List.of()));
            }
        }
        String summary = snippets.isEmpty() ? "KB returned no matching passages."
                : String.join("\n", snippets.subList(0, Math.min(5, snippets.size())));
        return new AgentEvidence(stepId, AgentEvidence.SourceType.KNOWLEDGE_BASE, summary, data, citations, null);
    }

    private static Map<String, Object> mergeParams(Map<String, Object> base, Map<String, Object> resolved) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (base != null) {
            m.putAll(base);
        }
        if (resolved != null) {
            m.putAll(resolved);
        }
        return m;
    }

    private static String str(Object o) {
        if (o == null) {
            return null;
        }
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? null : s;
    }

    private static List<String> readStringList(JsonNode arr) {
        if (!arr.isArray()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        arr.forEach(n -> {
            if (!n.isNull()) {
                out.add(n.asText());
            }
        });
        return List.copyOf(out);
    }

    private static List<Long> readLongList(JsonNode arr) {
        if (!arr.isArray()) {
            return List.of();
        }
        List<Long> out = new ArrayList<>();
        arr.forEach(n -> out.add(n.asLong()));
        return List.copyOf(out);
    }

    private static List<AgentEvidence.CitationRef> readCitations(JsonNode arr) {
        if (!arr.isArray()) {
            return List.of();
        }
        List<AgentEvidence.CitationRef> out = new ArrayList<>();
        for (JsonNode c : arr) {
            out.add(new AgentEvidence.CitationRef(
                    c.path("kind").asText("CHUNK"),
                    c.path("id").asText(""),
                    null,
                    readLongList(c.path("chunkIds"))));
        }
        return out;
    }
}
