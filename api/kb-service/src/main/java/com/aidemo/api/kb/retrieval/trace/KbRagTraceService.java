package com.aidemo.api.kb.retrieval.trace;

import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.util.SensitiveTextMasker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 全链路 RAG Trace 可观测服务（#24 解决坏例归因黑盒）。
 */
@Slf4j
@Service
public class KbRagTraceService {

    private KbRagTraceMapper traceMapper;
    private SnowflakeIdGenerator idGenerator = new SnowflakeIdGenerator(1, 1);
    private ObjectMapper objectMapper = new ObjectMapper();

    @Autowired(required = false)
    public void setTraceMapper(KbRagTraceMapper traceMapper) {
        this.traceMapper = traceMapper;
    }

    @Autowired(required = false)
    public void setIdGenerator(SnowflakeIdGenerator idGenerator) {
        if (idGenerator != null) {
            this.idGenerator = idGenerator;
        }
    }

    @Autowired(required = false)
    public void setObjectMapper(ObjectMapper objectMapper) {
        if (objectMapper != null) {
            this.objectMapper = objectMapper;
        }
    }

    public void recordTrace(long tenantId, String traceId, Long sessionId, Long kbId, long userId,
                            String rawQuery, RetrievalDtos.RetrievalContext ctx, String systemPrompt) {
        if (traceMapper == null || !StringUtils.hasText(traceId) || ctx == null) {
            return;
        }
        try {
            RetrievalDtos.RetrievalTrace t = ctx.getTrace();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", idGenerator.nextId());
            row.put("tenantId", tenantId);
            row.put("traceId", traceId);
            row.put("sessionId", sessionId);
            row.put("kbId", kbId);
            row.put("userId", userId);
            row.put("rawQuery", truncate(maskSensitive(rawQuery), 1000));
            row.put("rewrittenQuery", truncate(maskSensitive(t.getRewrittenQuery()), 1000));
            row.put("preFilterJson", safeJson(Map.of(
                    "appliedPreFilter", t.getAppliedPreFilter() != null ? t.getAppliedPreFilter() : "",
                    "entityFilterFallback", t.isEntityFilterFallback(),
                    "semanticCacheHit", t.isSemanticCacheHit())));
            row.put("recallDetailJson", safeJson(Map.of(
                    "wikiHits", ctx.getWikiHits(),
                    "graphPaths", ctx.getGraphPaths(),
                    "recallSummary", t.getRecallSummary() != null ? t.getRecallSummary() : "")));
            row.put("rerankDetailJson", safeJson(Map.of(
                    "rerankTriggered", t.isRerankTriggered(),
                    "rerankDegraded", t.isRerankDegraded(),
                    "rejected", t.isRejected(),
                    "needClarify", t.isNeedClarify(),
                    "conflictDetected", t.isConflictDetected(),
                    "mergedPassages", ctx.getMergedPassages().stream()
                            .map(p -> Map.of("docId", p.docId(), "chunkIds", p.chunkIds()))
                            .toList())));
            row.put("promptSummary", truncate(maskSensitive(systemPrompt), 1500));
            row.put("routeTarget", t.getRouteTarget() != null ? t.getRouteTarget() : "KB");
            row.put("pathMode", t.getPathMode() != null ? t.getPathMode() : "AGENTIC_PARALLEL");
            row.put("latencyMs", t.getRetrievalLatencyMs());
            traceMapper.insert(row);
        } catch (Exception ex) {
            log.warn("写入 RAG Trace 失败（已降级忽略）: traceId={}, err={}", traceId, ex.getMessage());
        }
    }

    public Map<String, Object> getByTraceId(long tenantId, String traceId) {
        if (traceMapper == null || !StringUtils.hasText(traceId)) {
            return null;
        }
        return traceMapper.selectByTraceId(tenantId, traceId);
    }

    public List<Map<String, Object>> listRecent(long tenantId, int limit) {
        if (traceMapper == null) {
            return List.of();
        }
        return traceMapper.selectRecent(tenantId, Math.max(1, Math.min(limit, 100)));
    }

    private String safeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private static String maskSensitive(String s) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        String masked = SensitiveTextMasker.maskPhone(s);
        masked = SensitiveTextMasker.maskResidentIdCards(masked);
        return SensitiveTextMasker.maskApiKeys(masked);
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
