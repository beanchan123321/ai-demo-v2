package com.aidemo.api.warehouse.semantic.askdata.router;

import com.aidemo.api.warehouse.semantic.askdata.guardrail.SemanticGuardrailService;
import com.aidemo.api.warehouse.semantic.compiler.MqlQuery;
import com.aidemo.api.warehouse.semantic.compiler.MqlValidationException;
import com.aidemo.api.warehouse.semantic.compiler.MqlValidator;
import com.aidemo.api.warehouse.semantic.compiler.SemanticQueryCompiler;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemGoldenQa;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemDimensionMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemGoldenQaMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemMetricMapper;
import com.aidemo.api.warehouse.semantic.sync.SemanticRetrievalClient;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.api.warehouse.vo.QueryResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 双路问数路由器：
 * <ul>
 *   <li>{@code askdata.semantic.enabled=false} 时直接返回 empty，100% 走存量 Dataset 链路；</li>
 *   <li>开启时通过 {@link SemanticRetrievalClient} 召回指标/维度 + GoldenQA Few-shot 生成 MQL，
 *       经 {@link MqlValidator} 校验（允许最多 1 次轻量自修复）→ {@link SemanticQueryCompiler} 编译执行；</li>
 *   <li>若未命中指标或自修复仍失败，优雅降级至存量 Dataset 路径并记录原因日志。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SemanticAskDataRouter {

    private static final int TOP_K_METRICS = 10;
    private static final int TOP_K_DIMS = 15;
    private static final int TOP_K_QA = 3;

    private final SemanticRetrievalClient retrievalClient;
    private final SemGoldenQaMapper goldenQaMapper;
    private final MqlValidator mqlValidator;
    private final SemanticQueryCompiler compiler;
    private final SemanticGuardrailService guardrailService;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private ChatClient chatClient;
    @Autowired(required = false)
    private SemMetricMapper semMetricMapper;
    @Autowired(required = false)
    private SemDimensionMapper semDimensionMapper;

    @Value("${askdata.semantic.enabled:false}")
    private boolean semanticEnabled;

    public boolean isSemanticEnabled() {
        return semanticEnabled;
    }

    /**
     * 尝试走语义层路径（NL2MQL）；若开关关闭或判定需回退 Dataset 兜底轨则返回 empty。
     */
    public Optional<QueryResponse> tryRouteSemantic(String question, Long userId, String traceId) {
        if (!semanticEnabled || question == null || question.isBlank()) {
            return Optional.empty();
        }
        List<SemanticRetrievalClient.SemanticHit> metricHits =
                retrievalClient.search(question, List.of("METRIC"), TOP_K_METRICS);
        if (metricHits == null || metricHits.isEmpty()) {
            log.info("[AskDataRouter] 未命中已发布语义指标，降级走 DATASET 链路: question={}", question);
            return Optional.empty();
        }
        List<SemanticRetrievalClient.SemanticHit> dimHits =
                retrievalClient.search(question, List.of("DIMENSION"), TOP_K_DIMS);
        List<SemGoldenQa> fewShots = goldenQaMapper.selectList("SEMANTIC", "ACTIVE", null);
        if (fewShots != null && fewShots.size() > TOP_K_QA) {
            fewShots = fewShots.subList(0, TOP_K_QA);
        }

        if (chatClient == null) {
            log.warn("[AskDataRouter] ChatClient 不可用，降级走 DATASET 链路");
            return Optional.empty();
        }

        MqlQuery candidate = generateMql(question, metricHits, dimHits, fewShots, null);
        if (candidate == null) {
            log.warn("[AskDataRouter] NL2MQL 未生成有效 JSON，降级走 DATASET 链路");
            return Optional.empty();
        }

        MqlValidator.ValidatedMqlContext validated;
        try {
            validated = mqlValidator.validate(candidate);
        } catch (MqlValidationException firstErr) {
            log.info("[AskDataRouter] MQL 首轮校验未通过，触发 1 次轻量自修复: err={}", firstErr.getMessage());
            MqlQuery repaired = generateMql(question, metricHits, dimHits, fewShots, firstErr.getMessage());
            if (repaired == null) {
                log.warn("[AskDataRouter] MQL 自修复返回空，降级走 DATASET 链路");
                return Optional.empty();
            }
            try {
                validated = mqlValidator.validate(repaired);
            } catch (MqlValidationException secondErr) {
                log.warn("[AskDataRouter] MQL 自修复仍未通过校验，降级走 DATASET 链路: err={}", secondErr.getMessage());
                return Optional.empty();
            }
        }

        return Optional.of(executeValidatedMql(validated, userId, traceId));
    }

    /**
     * 确定性执行已提供的 MQL（免 LLM，供外部/BI 直接调用）。
     */
    public QueryResponse executeMql(MqlQuery mql, Long userId, String traceId) {
        MqlValidator.ValidatedMqlContext validated = mqlValidator.validate(mql);
        return executeValidatedMql(validated, userId, traceId);
    }

    private QueryResponse executeValidatedMql(
            MqlValidator.ValidatedMqlContext validated,
            Long userId,
            String traceId) {
        SqlParamInjector.UserContext userCtx = guardrailService.loadUserContext(userId);
        SemanticQueryCompiler.CompiledSqlResult compiled = compiler.compile(validated, userCtx);
        List<Map<String, Object>> rows = guardrailService.executeCompiled(compiled, traceId);

        QueryResponse resp = new QueryResponse();
        resp.setData(rows);
        resp.setFields(guardrailService.extractFieldMeta(rows, validated));
        resp.setSql(compiled.sql());
        resp.setQuerySource("SEMANTIC");
        resp.setAppliedMql(validated.mql());
        resp.setMetricDefinitions(buildMetricDefinitions(validated.requestedMetrics()));
        resp.setDrilldownContext(buildDrilldownContext(validated));
        resp.setOntologyBindings(buildOntologyBindings(validated));
        return resp;
    }

    private MqlQuery generateMql(
            String question,
            List<SemanticRetrievalClient.SemanticHit> metricHits,
            List<SemanticRetrievalClient.SemanticHit> dimHits,
            List<SemGoldenQa> fewShots,
            String repairError) {
        try {
            StringBuilder sys = new StringBuilder();
            sys.append("你是企业级语义层 NL2MQL 翻译器，请严格只输出一段合法的 MQL v1.0 JSON，不要输出 Markdown 代码块或任何解释。\n");
            sys.append("候选指标(含 allowedDimCodesJson/formulaDesc/modelId): ")
                    .append(objectMapper.writeValueAsString(enrichMetricHits(metricHits))).append('\n');
            sys.append("候选维度(含 dictMappingJson/dataType/modelId): ")
                    .append(objectMapper.writeValueAsString(enrichDimHits(dimHits))).append('\n');
            if (fewShots != null && !fewShots.isEmpty()) {
                sys.append("参考示例: ");
                for (SemGoldenQa qa : fewShots) {
                    sys.append("[Q=").append(qa.getQuestion()).append(", MQL=").append(qa.getExpectedMqlJson()).append("] ");
                }
                sys.append('\n');
            }

            StringBuilder usr = new StringBuilder();
            if (repairError != null && !repairError.isBlank()) {
                usr.append("上一轮校验报错，请据此修正: ").append(repairError).append('\n');
            }
            usr.append("用户问题: ").append(question);

            String raw = chatClient.prompt()
                    .system(sys.toString())
                    .user(usr.toString())
                    .call()
                    .content();
            if (raw == null || raw.isBlank()) {
                return null;
            }
            String cleaned = stripCodeFence(raw);
            return objectMapper.readValue(cleaned, MqlQuery.class);
        } catch (Exception ex) {
            log.warn("[AskDataRouter] 生成/解析 MQL 失败: err={}", ex.getMessage());
            return null;
        }
    }

    private List<Map<String, Object>> enrichMetricHits(List<SemanticRetrievalClient.SemanticHit> hits) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (hits == null) {
            return out;
        }
        for (SemanticRetrievalClient.SemanticHit h : hits) {
            Map<String, Object> item = new java.util.LinkedHashMap<>();
            item.put("code", h.code());
            item.put("name", h.name());
            item.put("modelId", h.modelId());
            if (semMetricMapper != null && h.code() != null) {
                SemMetric m = semMetricMapper.selectByCode(h.code());
                if (m != null) {
                    item.put("modelId", m.getModelId());
                    item.put("allowedDimCodesJson", m.getAllowedDimCodesJson());
                    item.put("formulaDesc", m.getFormulaDesc());
                    item.put("synonymsJson", m.getSynonymsJson());
                }
            }
            out.add(item);
        }
        return out;
    }

    private List<Map<String, Object>> enrichDimHits(List<SemanticRetrievalClient.SemanticHit> hits) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (hits == null) {
            return out;
        }
        for (SemanticRetrievalClient.SemanticHit h : hits) {
            Map<String, Object> item = new java.util.LinkedHashMap<>();
            item.put("code", h.code());
            item.put("name", h.name());
            item.put("modelId", h.modelId());
            if (semDimensionMapper != null && h.modelId() != null && h.code() != null) {
                List<SemDimension> list = semDimensionMapper.selectList(h.modelId(), h.code(), "ACTIVE");
                if (list != null) {
                    for (SemDimension d : list) {
                        if (h.code().equals(d.getCode())) {
                            item.put("dataType", d.getDataType());
                            item.put("dictMappingJson", d.getDictMappingJson());
                            item.put("synonymsJson", d.getSynonymsJson());
                            break;
                        }
                    }
                }
            }
            out.add(item);
        }
        return out;
    }

    private static String stripCodeFence(String raw) {
        String s = raw.trim();
        if (s.startsWith("```")) {
            int firstNewline = s.indexOf('\n');
            int lastFence = s.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) {
                return s.substring(firstNewline + 1, lastFence).trim();
            }
        }
        return s;
    }

    private static List<QueryResponse.MetricDefinitionMeta> buildMetricDefinitions(List<SemMetric> metrics) {
        List<QueryResponse.MetricDefinitionMeta> defs = new ArrayList<>(metrics.size());
        for (SemMetric m : metrics) {
            defs.add(new QueryResponse.MetricDefinitionMeta(
                    m.getCode(), m.getName(), m.getFormulaDesc(), m.getUnit()));
        }
        return defs;
    }

    private static QueryResponse.DrilldownContext buildDrilldownContext(MqlValidator.ValidatedMqlContext validated) {
        SemMetric primaryMetric = validated.requestedMetrics().get(0);
        Long datasetId = null;
        if (primaryMetric.getModelId() != null) {
            SemModel model = validated.modelsById().get(primaryMetric.getModelId());
            datasetId = model != null ? model.getDatasetId() : null;
        }
        List<QueryResponse.DrilldownFilter> appliedFilters = new ArrayList<>();
        if (validated.mql().getFilters() != null) {
            for (MqlQuery.FilterItem f : validated.mql().getFilters()) {
                SemDimension dim = validated.resolvedDimensionsByCode().get(f.getDimCode());
                String field = dim != null ? dim.getExpr() : f.getDimCode();
                String dimCode = dim != null ? dim.getCode() : f.getDimCode();
                appliedFilters.add(new QueryResponse.DrilldownFilter(field, dimCode, f.getOp(), f.getValue()));
            }
        }
        QueryResponse.DrilldownTimeRange tr = null;
        if (validated.mql().getTimeRange() != null && validated.mql().getTimeRange().getDimCode() != null) {
            SemDimension timeDim = validated.resolvedDimensionsByCode().get(validated.mql().getTimeRange().getDimCode());
            String field = timeDim != null ? timeDim.getExpr() : validated.mql().getTimeRange().getDimCode();
            String dimCode = timeDim != null ? timeDim.getCode() : validated.mql().getTimeRange().getDimCode();
            tr = new QueryResponse.DrilldownTimeRange(
                    field, dimCode, validated.mql().getTimeRange().getStart(), validated.mql().getTimeRange().getEnd());
        }
        return new QueryResponse.DrilldownContext(
                datasetId != null, datasetId, primaryMetric.getCode(), appliedFilters, tr);
    }

    private static List<QueryResponse.OntologyBindingRef> buildOntologyBindings(MqlValidator.ValidatedMqlContext validated) {
        List<QueryResponse.OntologyBindingRef> list = new ArrayList<>();
        for (SemDimension d : validated.resolvedDimensionsByCode().values()) {
            if (d.getOntologyObjectCode() != null && !d.getOntologyObjectCode().isBlank()) {
                list.add(new QueryResponse.OntologyBindingRef(d.getCode(), d.getOntologyObjectCode()));
            }
        }
        return list;
    }
}
