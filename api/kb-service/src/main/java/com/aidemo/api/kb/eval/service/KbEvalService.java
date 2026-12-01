package com.aidemo.api.kb.eval.service;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.eval.entity.KbEvalCase;
import com.aidemo.api.kb.eval.entity.KbEvalRun;
import com.aidemo.api.kb.eval.mapper.KbEvalMapper;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.pipeline.KbRetrievalService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 轻量 RAG 黄金评测集服务：用例管理、一键跑批（Hit Rate@5 / 关键词命中率 / 平均耗时）与双次回归对比。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KbEvalService {

    private static final int TOP_K_AT_5 = 5;

    private final KbEvalMapper evalMapper;
    private final KbBaseService baseService;
    private final KbRetrievalService retrievalService;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public List<KbEvalCase> listCases(long kbId) {
        long tenantId = TenantContext.tenantId();
        baseService.get(kbId);
        return evalMapper.selectCasesByKb(tenantId, kbId);
    }

    @Transactional(rollbackFor = Exception.class)
    public KbEvalCase createCase(long kbId, String question, List<Long> expectedDocIds,
                                 List<String> expectedKeywords, Boolean enabled) {
        long tenantId = TenantContext.tenantId();
        baseService.get(kbId);
        if (question == null || question.isBlank()) {
            throw new BusinessException(400, "评测问题不能为空");
        }
        KbEvalCase item = new KbEvalCase();
        item.setId(idGenerator.nextId());
        item.setTenantId(tenantId);
        item.setKbId(kbId);
        item.setQuestion(question.trim());
        item.setExpectedDocIds(toJson(expectedDocIds != null ? expectedDocIds : List.of()));
        item.setExpectedKeywords(toJson(expectedKeywords != null ? expectedKeywords : List.of()));
        item.setEnabled(enabled != null ? enabled : Boolean.TRUE);
        evalMapper.insertCase(item);
        return item;
    }

    @Transactional(rollbackFor = Exception.class)
    public KbEvalCase updateCase(long id, String question, List<Long> expectedDocIds,
                                 List<String> expectedKeywords, Boolean enabled) {
        long tenantId = TenantContext.tenantId();
        KbEvalCase existing = Checks.found(evalMapper.selectCaseById(tenantId, id), "评测用例");
        baseService.get(existing.getKbId());
        if (question != null && !question.isBlank()) {
            existing.setQuestion(question.trim());
        }
        if (expectedDocIds != null) {
            existing.setExpectedDocIds(toJson(expectedDocIds));
        }
        if (expectedKeywords != null) {
            existing.setExpectedKeywords(toJson(expectedKeywords));
        }
        if (enabled != null) {
            existing.setEnabled(enabled);
        }
        evalMapper.updateCase(existing);
        return existing;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteCase(long id) {
        long tenantId = TenantContext.tenantId();
        KbEvalCase existing = Checks.found(evalMapper.selectCaseById(tenantId, id), "评测用例");
        baseService.get(existing.getKbId());
        evalMapper.deleteCase(tenantId, id);
    }

    @Transactional(rollbackFor = Exception.class)
    public KbEvalRun runEval(long kbId) {
        long tenantId = TenantContext.tenantId();
        Set<String> aclRoles = TenantContext.aclRoles();
        KbBase base = baseService.get(kbId);

        List<KbEvalCase> cases = evalMapper.selectEnabledCasesByKb(tenantId, kbId);
        if (cases == null || cases.isEmpty()) {
            throw new BusinessException(400, "当前知识库没有已启用的黄金评测用例");
        }

        int docHits = 0;
        int kwHits = 0;
        long totalLatency = 0L;
        List<Map<String, Object>> details = new ArrayList<>();

        for (KbEvalCase evalCase : cases) {
            long start = System.currentTimeMillis();
            RetrievalDtos.RetrievalContext ctx = safeRetrieve(tenantId, aclRoles, kbId, evalCase.getQuestion());
            long elapsed = Math.max(0L, System.currentTimeMillis() - start);
            totalLatency += elapsed;

            List<Long> expectedDocs = parseLongList(evalCase.getExpectedDocIds());
            List<String> expectedKws = parseStringList(evalCase.getExpectedKeywords());

            List<Long> top5DocIds = extractTop5DocIds(ctx);
            String mergedText = extractSearchableText(ctx);

            boolean docHit = evaluateDocHit(expectedDocs, top5DocIds, expectedKws, mergedText);
            boolean kwHit = evaluateKeywordHit(expectedKws, mergedText);
            if (docHit) docHits++;
            if (kwHit) kwHits++;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("caseId", evalCase.getId());
            row.put("question", evalCase.getQuestion());
            row.put("docHit", docHit);
            row.put("keywordHit", kwHit);
            row.put("hitDocIds", top5DocIds);
            row.put("latencyMs", elapsed);
            details.add(row);
        }

        int total = cases.size();
        BigDecimal hitRate = BigDecimal.valueOf((double) docHits / total).setScale(4, RoundingMode.HALF_UP);
        BigDecimal kwRate = BigDecimal.valueOf((double) kwHits / total).setScale(4, RoundingMode.HALF_UP);
        long avgLatency = Math.round((double) totalLatency / total);

        KbEvalRun run = new KbEvalRun();
        run.setId(idGenerator.nextId());
        run.setTenantId(tenantId);
        run.setKbId(kbId);
        run.setConfigSnapshotJson(toJson(buildConfigSnapshot(base)));
        run.setTotalCases(total);
        run.setHitRateAt5(hitRate);
        run.setKeywordHitRate(kwRate);
        run.setAvgLatencyMs(avgLatency);
        run.setDetailJson(toJson(details));
        evalMapper.insertRun(run);
        return run;
    }

    public List<KbEvalRun> listRuns(long kbId) {
        long tenantId = TenantContext.tenantId();
        baseService.get(kbId);
        return evalMapper.selectRunsByKb(tenantId, kbId);
    }

    public Map<String, Object> compareRuns(long baseRunId, long targetRunId) {
        long tenantId = TenantContext.tenantId();
        KbEvalRun baseRun = Checks.found(evalMapper.selectRunById(tenantId, baseRunId), "基准评测记录");
        KbEvalRun targetRun = Checks.found(evalMapper.selectRunById(tenantId, targetRunId), "目标评测记录");
        baseService.get(baseRun.getKbId());
        baseService.get(targetRun.getKbId());

        BigDecimal hitDelta = targetRun.getHitRateAt5().subtract(baseRun.getHitRateAt5()).setScale(4, RoundingMode.HALF_UP);
        BigDecimal kwDelta = targetRun.getKeywordHitRate().subtract(baseRun.getKeywordHitRate()).setScale(4, RoundingMode.HALF_UP);
        long latencyDelta = targetRun.getAvgLatencyMs() - baseRun.getAvgLatencyMs();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("baseRun", baseRun);
        out.put("targetRun", targetRun);
        out.put("hitRateDelta", hitDelta);
        out.put("keywordHitRateDelta", kwDelta);
        out.put("latencyDeltaMs", latencyDelta);
        return out;
    }

    private RetrievalDtos.RetrievalContext safeRetrieve(long tenantId, Set<String> aclRoles, long kbId, String question) {
        try {
            RetrievalDtos.RetrievalContext ctx = retrievalService.retrieve(tenantId, aclRoles, kbId, null, question);
            return ctx != null ? ctx : new RetrievalDtos.RetrievalContext();
        } catch (Exception ex) {
            log.warn("评测检索异常（已降级空结果）: kbId={}, err={}", kbId, ex.getMessage());
            return new RetrievalDtos.RetrievalContext();
        }
    }

    private static List<Long> extractTop5DocIds(RetrievalDtos.RetrievalContext ctx) {
        if (ctx.getMergedPassages() == null) {
            return List.of();
        }
        return ctx.getMergedPassages().stream()
                .map(RetrievalDtos.MergedPassage::docId)
                .filter(id -> id > 0)
                .distinct()
                .limit(TOP_K_AT_5)
                .toList();
    }

    private static String extractSearchableText(RetrievalDtos.RetrievalContext ctx) {
        StringBuilder sb = new StringBuilder();
        if (ctx.getMergedPassages() != null) {
            ctx.getMergedPassages().stream().limit(TOP_K_AT_5).forEach(p -> {
                if (p.text() != null) {
                    sb.append(p.text()).append('\n');
                }
            });
        }
        if (ctx.getWikiHits() != null) {
            ctx.getWikiHits().stream().limit(TOP_K_AT_5).forEach(w -> {
                if (w.title() != null) sb.append(w.title()).append('\n');
                if (w.summary() != null) sb.append(w.summary()).append('\n');
            });
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    private static boolean evaluateDocHit(List<Long> expectedDocs, List<Long> top5DocIds,
                                          List<String> expectedKws, String mergedText) {
        if (!expectedDocs.isEmpty()) {
            return expectedDocs.stream().anyMatch(top5DocIds::contains);
        }
        if (!expectedKws.isEmpty()) {
            return evaluateKeywordHit(expectedKws, mergedText);
        }
        return !top5DocIds.isEmpty();
    }

    private static boolean evaluateKeywordHit(List<String> expectedKws, String mergedText) {
        if (expectedKws.isEmpty()) {
            return mergedText != null && !mergedText.isBlank();
        }
        if (mergedText == null || mergedText.isBlank()) {
            return false;
        }
        return expectedKws.stream()
                .filter(k -> k != null && !k.isBlank())
                .anyMatch(k -> mergedText.contains(k.trim().toLowerCase(Locale.ROOT)));
    }

    private static Map<String, Object> buildConfigSnapshot(KbBase base) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("ragChunkSize", base.getRagChunkSize());
        snap.put("ragChunkOverlap", base.getRagChunkOverlap());
        snap.put("ragTopK", base.getRagTopK());
        snap.put("ragVectorWeight", base.getRagVectorWeight());
        snap.put("ragBm25Weight", base.getRagBm25Weight());
        snap.put("ragRerankEnabled", base.getRagRerankEnabled());
        snap.put("ragRerankThreshold", base.getRagRerankThreshold());
        snap.put("ragModelLogicCode", base.getRagModelLogicCode());
        return snap;
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private List<Long> parseLongList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Long>>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<String> parseStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {}).stream()
                    .filter(s -> s != null && !s.isBlank())
                    .collect(Collectors.toList());
        } catch (Exception ex) {
            return List.of();
        }
    }
}
