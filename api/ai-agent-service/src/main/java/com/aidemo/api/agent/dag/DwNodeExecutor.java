package com.aidemo.api.agent.dag;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * DAG 数仓 / 本体节点执行器：
 * <ul>
 *   <li>接收来自 {@link AgentExecutionContext} 注入的 {@code entity_type} 与 {@code entity_ids}，
 *       经 Ontology {@code entity-binding} 解析物理主键列并做参数化分批查询；</li>
 *   <li>若上游为 {@code ALIAS_RESOLVE} 得到的候选名称（{@code id_kind=CANDIDATE_NAME}），
 *       先按 {@code displayField} 到 Doris 反查主键；同名多义时抛出 {@link AmbiguousEntityException} 交由编排器澄清；</li>
 *   <li>支持普通并行查询（{@code preview-objects}）。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DwNodeExecutor implements DagNodeExecutor {

    private final InternalServiceClient serviceClient;
    private final AiAgentProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public DagPlan.AgentKind supportedKind() {
        return DagPlan.AgentKind.DW;
    }

    @Override
    public AgentEvidence execute(DagPlan.DagNode node, Map<String, Object> resolvedInput,
                                 AgentExecutionContext execCtx, TenantContext.Ctx tenantCtx, String traceId) {
        Map<String, Object> params = mergeParams(node.params(), resolvedInput);
        if (params.get("mql") != null) {
            return executeSemanticMqlQuery(node.stepId(), params, tenantCtx, traceId);
        }
        Object rawIds = params.get("entity_ids");
        String entityType = str(params.get("entity_type"));
        if (entityType == null) {
            entityType = str(params.get("entityType"));
        }
        if (rawIds != null && entityType != null) {
            return executeEntityQuery(node.stepId(), entityType, params, tenantCtx, traceId);
        }
        return executePreviewQuery(node.stepId(), params, tenantCtx, traceId);
    }

    private AgentEvidence executeSemanticMqlQuery(String stepId, Map<String, Object> params,
                                                  TenantContext.Ctx tenantCtx, String traceId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("mql", params.get("mql"));
        if (tenantCtx != null && tenantCtx.userId() > 0) {
            body.put("userId", tenantCtx.userId());
        }
        if (traceId != null) {
            body.put("traceId", traceId);
        }
        JsonNode data = serviceClient.postJson(InternalServiceClient.SVC_DW, "/internal/warehouse/semantic/mql",
                body, tenantCtx, traceId);
        String querySource = str(data.path("querySource").asText(null));
        JsonNode rows = data.path("data");
        StringBuilder summary = new StringBuilder();
        summary.append("DW semantic_mql(").append(querySource != null ? querySource : "SEMANTIC").append("): ");
        summary.append("rows=").append(rows.isArray() ? rows.size() : 0);
        if (rows.isArray() && !rows.isEmpty()) {
            String rowsJson = rows.toString();
            summary.append(", data=").append(rowsJson.length() > 3000 ? rowsJson.substring(0, 3000) + "..." : rowsJson);
        }
        if (data.has("metricDefinitions") && data.get("metricDefinitions").isArray()) {
            summary.append(", metricDefinitions=").append(data.get("metricDefinitions"));
        }
        if (data.has("drilldownContext") && !data.get("drilldownContext").isNull()) {
            summary.append(", drilldownContext=").append(data.get("drilldownContext"));
        }
        if (data.has("ontologyBindings") && data.get("ontologyBindings").isArray() && !data.get("ontologyBindings").isEmpty()) {
            summary.append(", ontologyBindings=").append(data.get("ontologyBindings"));
        }
        AgentEvidence.ExtractedEntities extracted = extractOntologyBindingsEntities(data, rows);
        List<AgentEvidence.CitationRef> citations = List.of(
                new AgentEvidence.CitationRef("SEMANTIC", "mql", "Semantic MQL", List.of()));
        return new AgentEvidence(stepId, AgentEvidence.SourceType.DATA_WAREHOUSE,
                summary.toString(), data, citations, extracted);
    }

    private AgentEvidence executeEntityQuery(String stepId, String entityType, Map<String, Object> params,
                                             TenantContext.Ctx tenantCtx, String traceId) {
        InternalServiceClient.EntityBindingInfo binding = serviceClient.fetchEntityBinding(entityType, tenantCtx, traceId);
        if (binding == null) {
            throw new BusinessException(404, "Entity binding not configured: " + entityType);
        }
        List<String> ids = toStringList(params.get("entity_ids"));
        if (ids.isEmpty()) {
            ObjectNode empty = objectMapper.createObjectNode();
            empty.put("totalRows", 0);
            return new AgentEvidence(stepId, AgentEvidence.SourceType.DATA_WAREHOUSE,
                    "No upstream entity_ids for " + entityType + "; DW query skipped.", empty, List.of(), null);
        }
        String idKind = str(params.get("id_kind"));
        if ("CANDIDATE_NAME".equalsIgnoreCase(idKind)) {
            ids = resolveAliasToPrimaryKeys(binding, ids, tenantCtx, traceId);
            if (ids.isEmpty()) {
                ObjectNode empty = objectMapper.createObjectNode();
                empty.put("totalRows", 0);
                return new AgentEvidence(stepId, AgentEvidence.SourceType.DATA_WAREHOUSE,
                        "No DW records matched candidate names for " + entityType + ".", empty, List.of(), null);
            }
        }
        int topN = properties.getDag() != null ? properties.getDag().getDwTopN() : 5;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("datasetOrTable", binding.datasetOrTable());
        body.put("pkField", binding.primaryKeyField());
        body.put("entityIds", ids);
        body.put("topN", params.get("topN") != null ? params.get("topN") : topN);
        if (params.get("fields") instanceof List<?> fields) {
            body.put("fields", fields);
        }
        if (binding.rowScopeField() != null && !binding.rowScopeField().isBlank() && params.get("rowScope") != null) {
            body.put("rowScope", params.get("rowScope"));
        }

        JsonNode data = serviceClient.postJson(InternalServiceClient.SVC_DW, "/internal/ontology/entity-query",
                body, tenantCtx, traceId);
        int totalRows = data.path("totalRows").asInt(0);
        int requested = data.path("requestedIds").asInt(ids.size());
        int matched = data.path("matchedIds").asInt(0);
        int missing = data.path("missingIds").asInt(0);
        int batches = data.path("batches").asInt(1);

        String datasetName = str(data.path("datasetName").asText(null));
        StringBuilder summary = new StringBuilder();
        summary.append("DW entity_query(").append(datasetName != null ? datasetName : entityType).append("): ")
                .append("requested=").append(requested).append(", batches=").append(batches)
                .append(", matched=").append(matched).append(", missing=").append(missing)
                .append(", totalRows=").append(totalRows).append('.');
        JsonNode topRows = data.path("topRows");
        if (topRows.isArray() && !topRows.isEmpty()) {
            summary.append(" top").append(topRows.size()).append('=').append(topRows);
        }

        String citationTitle = datasetName != null ? datasetName : entityType;
        List<AgentEvidence.CitationRef> citations = List.of(
                new AgentEvidence.CitationRef("DATASET", binding.datasetOrTable(), citationTitle, List.of()));
        return new AgentEvidence(stepId, AgentEvidence.SourceType.DATA_WAREHOUSE,
                summary.toString(), data, citations, null);
    }

    /**
     * ALIAS_RESOLVE（如人名）：按 displayField 精确反查物理主键；若同一候选名命中多个不同主键，抛出歧义异常供澄清。
     */
    private List<String> resolveAliasToPrimaryKeys(InternalServiceClient.EntityBindingInfo binding,
                                                   List<String> candidateNames,
                                                   TenantContext.Ctx tenantCtx, String traceId) {
        if (binding.displayField() == null || binding.displayField().isBlank()) {
            throw new BusinessException(400, "Entity " + binding.classCode() + " missing displayField for alias resolution");
        }
        Set<String> resolvedPks = new LinkedHashSet<>();
        for (String name : candidateNames) {
            Map<String, Object> req = new LinkedHashMap<>();
            req.put("datasetOrTable", binding.datasetOrTable());
            req.put("filters", Map.of(binding.displayField(), name));
            req.put("pageNum", 1);
            req.put("pageSize", 10);
            JsonNode resp = serviceClient.postJson(InternalServiceClient.SVC_DW, "/internal/ontology/preview-objects",
                    req, tenantCtx, traceId);
            JsonNode records = resp.path("records");
            if (!records.isArray() || records.isEmpty()) {
                continue;
            }
            Set<String> pksForName = new LinkedHashSet<>();
            for (JsonNode row : records) {
                String pk = textIgnoreCase(row, binding.primaryKeyField());
                if (pk != null && !pk.isBlank()) {
                    pksForName.add(pk);
                }
            }
            if (pksForName.size() > 1) {
                throw new AmbiguousEntityException(binding.classCode(), name, new ArrayList<>(pksForName));
            }
            resolvedPks.addAll(pksForName);
        }
        return new ArrayList<>(resolvedPks);
    }

    private AgentEvidence executePreviewQuery(String stepId, Map<String, Object> params,
                                              TenantContext.Ctx tenantCtx, String traceId) {
        String dataset = str(params.get("datasetOrTable"));
        if (dataset == null) {
            throw new BusinessException(400, "DW parallel query requires datasetOrTable");
        }
        JsonNode data = serviceClient.postJson(InternalServiceClient.SVC_DW, "/internal/ontology/preview-objects",
                params, tenantCtx, traceId);
        int total = data.path("total").asInt(0);
        String datasetName = str(data.path("datasetName").asText(null));
        String displayDataset = datasetName != null ? datasetName : "数据仓数据集";
        JsonNode records = data.path("records");
        String summary = "DW preview(" + displayDataset + "): total=" + total + ", records="
                + (records.isArray() ? records : "[]");
        if (data.has("ontologyBindings") && data.get("ontologyBindings").isArray() && !data.get("ontologyBindings").isEmpty()) {
            summary += ", ontologyBindings=" + data.get("ontologyBindings");
        }
        AgentEvidence.ExtractedEntities extracted = extractOntologyBindingsEntities(data, records);
        List<AgentEvidence.CitationRef> citations = List.of(
                new AgentEvidence.CitationRef("DATASET", dataset, displayDataset, List.of()));
        return new AgentEvidence(stepId, AgentEvidence.SourceType.DATA_WAREHOUSE,
                summary, data, citations, extracted);
    }

    private static AgentEvidence.ExtractedEntities extractOntologyBindingsEntities(JsonNode data, JsonNode rows) {
        if (data == null || !data.has("ontologyBindings") || !data.get("ontologyBindings").isArray()
                || data.get("ontologyBindings").isEmpty()) {
            return null;
        }
        JsonNode firstBinding = data.get("ontologyBindings").get(0);
        String dimCode = str(firstBinding.path("dimCode").asText(null));
        String objectCode = str(firstBinding.path("ontologyObjectCode").asText(null));
        if (dimCode == null || objectCode == null) {
            return null;
        }
        Set<String> ids = new LinkedHashSet<>();
        if (rows != null && rows.isArray()) {
            for (JsonNode row : rows) {
                String val = textIgnoreCase(row, dimCode);
                if (val != null && !val.isBlank()) {
                    ids.add(val);
                }
            }
        }
        List<String> idList = new ArrayList<>(ids);
        return new AgentEvidence.ExtractedEntities(
                objectCode, "PRIMARY_KEY", idList, true, false, idList.size());
    }

    private static String textIgnoreCase(JsonNode row, String field) {
        if (row.has(field)) {
            return row.get(field).asText();
        }
        var it = row.fields();
        while (it.hasNext()) {
            var e = it.next();
            if (e.getKey().equalsIgnoreCase(field)) {
                return e.getValue().asText();
            }
        }
        return null;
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

    private static List<String> toStringList(Object val) {
        if (!(val instanceof Collection<?> col)) {
            return List.of();
        }
        List<String> out = new ArrayList<>(col.size());
        for (Object o : col) {
            if (o != null && !String.valueOf(o).isBlank()) {
                out.add(String.valueOf(o).trim());
            }
        }
        return out;
    }

    private static String str(Object o) {
        if (o == null) {
            return null;
        }
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? null : s;
    }

    public static class AmbiguousEntityException extends RuntimeException {
        private final String entityType;
        private final String candidateName;
        private final List<String> matchedPrimaryKeys;

        public AmbiguousEntityException(String entityType, String candidateName, List<String> matchedPrimaryKeys) {
            super("Ambiguous entity candidate: " + entityType + "=" + candidateName);
            this.entityType = entityType;
            this.candidateName = candidateName;
            this.matchedPrimaryKeys = matchedPrimaryKeys;
        }

        public String entityType() {
            return entityType;
        }

        public String candidateName() {
            return candidateName;
        }

        public List<String> matchedPrimaryKeys() {
            return matchedPrimaryKeys;
        }
    }
}
