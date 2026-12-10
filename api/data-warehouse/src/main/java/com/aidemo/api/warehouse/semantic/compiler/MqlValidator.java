package com.aidemo.api.warehouse.semantic.compiler;

import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemRelation;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemDimensionMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemMetricMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemModelMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemRelationMapper;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticApprovalStatus;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * MQL 协议与语义强校验器：
 * 1. 严格枚举与 limit 上限校验（默认 100，最大 1000）；
 * 2. 校验所有指标已发布（PUBLISHED）；
 * 3. 校验所有维度在白名单内且通过 ACTIVE 关联关系可达，否则抛出结构化澄清异常；
 * 4. 校验过滤值与维度数据类型匹配，杜绝非法标识符或类型注入。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MqlValidator {

    public static final int DEFAULT_LIMIT = 100;
    public static final int MAX_LIMIT = 1000;

    private static final Set<String> VALID_OPS = Set.of(
            "EQ", "NEQ", "IN", "NOT_IN", "GT", "GTE", "LT", "LTE", "BETWEEN", "LIKE");
    private static final Set<String> VALID_GRANULARITIES = Set.of(
            "DAY", "WEEK", "MONTH", "QUARTER", "YEAR");
    private static final Set<String> VALID_COMPARE_TYPES = Set.of(
            "NONE", "MOM", "YOY", "WOW");
    private static final Set<String> VALID_CALC_MODES = Set.of("RATE", "DIFF");
    private static final Set<String> VALID_SORT_DIRS = Set.of("ASC", "DESC");
    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[a-zA-Z_]\\w{0,127}$");
    private static final Pattern SAFE_TABLE = Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_$.]{0,127}$");
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final SemModelMapper modelMapper;
    private final SemMetricMapper metricMapper;
    private final SemDimensionMapper dimensionMapper;
    private final SemRelationMapper relationMapper;
    private final DwDatasetTableMapper datasetTableMapper;
    private final ObjectMapper objectMapper;

    public record ValidatedMqlContext(
            MqlQuery mql,
            List<SemMetric> requestedMetrics,
            Map<String, SemMetric> allMetricsByCode,
            Map<Long, SemModel> modelsById,
            Map<Long, String> physicalTablesByModelId,
            Map<Long, List<SemDimension>> modelDimensions,
            Map<String, SemDimension> resolvedDimensionsByCode,
            List<SemRelation> activeRelations,
            boolean multiFactRequired
    ) {
    }

    public ValidatedMqlContext validate(MqlQuery mql) {
        if (mql == null) {
            throw new MqlValidationException("MQL 请求不能为空");
        }
        if (mql.getMetrics() == null || mql.getMetrics().isEmpty()) {
            throw new MqlValidationException("至少需要指定一个查询指标（metrics）");
        }
        validateLimit(mql);
        validateCompare(mql.getCompare());
        validateTimeRange(mql.getTimeRange());

        // 1. 解析并校验全部指标（含 RATIO 递归依赖）
        List<SemMetric> requestedMetrics = new ArrayList<>();
        Map<String, SemMetric> allMetricsByCode = new LinkedHashMap<>();
        for (MqlQuery.MetricRef ref : mql.getMetrics()) {
            if (ref == null || ref.getCode() == null || ref.getCode().isBlank()) {
                throw new MqlValidationException("指标编码不能为空");
            }
            SemMetric metric = resolvePublishedMetric(ref.getCode().trim(), allMetricsByCode, new HashSet<>());
            requestedMetrics.add(metric);
        }

        // 2. 加载涉及的模型与物理表
        Map<Long, SemModel> modelsById = new LinkedHashMap<>();
        Map<Long, String> physicalTablesByModelId = new LinkedHashMap<>();
        for (SemMetric m : allMetricsByCode.values()) {
            if (m.getModelId() != null && !modelsById.containsKey(m.getModelId())) {
                SemModel model = modelMapper.selectById(m.getModelId());
                if (model == null || !SemanticApprovalStatus.PUBLISHED.equalsIgnoreCase(model.getApprovalStatus())) {
                    throw new MqlValidationException("指标 [" + m.getCode() + "] 所属语义模型未发布或不存在");
                }
                modelsById.put(model.getId(), model);
                physicalTablesByModelId.put(model.getId(), resolvePhysicalTable(model));
            }
        }
        if (modelsById.isEmpty()) {
            throw new MqlValidationException("未能解析出任何有效语义模型");
        }

        // 3. 加载各模型维度与活跃关联图
        List<SemRelation> activeRelations = relationMapper.selectList(null, "ACTIVE");
        if (activeRelations == null) {
            activeRelations = List.of();
        }
        Map<Long, List<SemDimension>> modelDimensions = new LinkedHashMap<>();
        for (Long modelId : modelsById.keySet()) {
            List<SemDimension> dims = dimensionMapper.selectList(modelId, null, "ACTIVE");
            modelDimensions.put(modelId, dims != null ? dims : List.of());
        }

        // 4. 校验跨模型连通性与是否需要防扇出 CTE
        boolean multiFactRequired = modelsById.size() > 1;
        boolean hasCompare = mql.getCompare() != null
                && mql.getCompare().getType() != null
                && !"NONE".equalsIgnoreCase(mql.getCompare().getType().trim());
        if (multiFactRequired && hasCompare) {
            throw new MqlValidationException("跨模型联合查询暂不支持同环比对比（compare），请单模型查询或取消对比");
        }
        if (multiFactRequired) {
            assertModelsReachable(modelsById.keySet(), activeRelations, modelDimensions);
        }

        // 5. 校验全部维度（dimensions / timeRange.dimCode / filters）在白名单内且可解析
        Map<String, SemDimension> resolvedDims = new LinkedHashMap<>();
        if (mql.getDimensions() != null) {
            for (MqlQuery.DimensionRef d : mql.getDimensions()) {
                if (d == null || d.getCode() == null || d.getCode().isBlank()) {
                    throw new MqlValidationException("维度编码不能为空");
                }
                String dimCode = d.getCode().trim();
                SemDimension dim = resolveAndAuthorizeDimension(
                        dimCode, requestedMetrics, modelsById, modelDimensions, activeRelations);
                if (multiFactRequired) {
                    assertDimensionAlignableAcrossModels(dim, dimCode, modelsById, modelDimensions);
                }
                resolvedDims.put(dim.getCode(), dim);
            }
        }
        if (mql.getTimeRange() != null && mql.getTimeRange().getDimCode() != null
                && !mql.getTimeRange().getDimCode().isBlank()) {
            SemDimension timeDim = resolveAndAuthorizeDimension(
                    mql.getTimeRange().getDimCode().trim(), requestedMetrics, modelsById, modelDimensions, activeRelations);
            resolvedDims.put(timeDim.getCode(), timeDim);
        }
        if (mql.getFilters() != null) {
            for (MqlQuery.FilterItem f : mql.getFilters()) {
                validateFilterItem(f, requestedMetrics, modelsById, modelDimensions, activeRelations, resolvedDims);
            }
        }
        if (mql.getHaving() != null) {
            for (MqlQuery.HavingItem h : mql.getHaving()) {
                if (h == null || h.getMetricCode() == null || !allMetricsByCode.containsKey(h.getMetricCode().trim())) {
                    throw new MqlValidationException("having 中的指标未在查询中声明: " + (h != null ? h.getMetricCode() : null));
                }
                validateOp(h.getOp());
            }
        }
        validateSortWhitelist(mql, requestedMetrics);

        return new ValidatedMqlContext(
                mql, requestedMetrics, allMetricsByCode, modelsById, physicalTablesByModelId,
                modelDimensions, resolvedDims, activeRelations, multiFactRequired);
    }

    private void validateLimit(MqlQuery mql) {
        if (mql.getLimit() == null) {
            mql.setLimit(DEFAULT_LIMIT);
            return;
        }
        if (mql.getLimit() <= 0 || mql.getLimit() > MAX_LIMIT) {
            throw new MqlValidationException("limit 必须在 1~" + MAX_LIMIT + " 之间，当前值: " + mql.getLimit());
        }
    }

    private void validateCompare(MqlQuery.CompareSpec compare) {
        if (compare == null || compare.getType() == null || compare.getType().isBlank()) {
            return;
        }
        String type = compare.getType().trim().toUpperCase(Locale.ROOT);
        if (!VALID_COMPARE_TYPES.contains(type)) {
            throw new MqlValidationException("不支持的 compare.type: " + compare.getType());
        }
        if (!"NONE".equals(type) && compare.getCalcMode() != null && !compare.getCalcMode().isBlank()) {
            String mode = compare.getCalcMode().trim().toUpperCase(Locale.ROOT);
            if (!VALID_CALC_MODES.contains(mode)) {
                throw new MqlValidationException("不支持的 compare.calcMode: " + compare.getCalcMode());
            }
        }
    }

    private void validateTimeRange(MqlQuery.TimeRange tr) {
        if (tr == null) {
            return;
        }
        if (tr.getGranularity() != null && !tr.getGranularity().isBlank()) {
            String gran = tr.getGranularity().trim().toUpperCase(Locale.ROOT);
            if (!VALID_GRANULARITIES.contains(gran)) {
                throw new MqlValidationException("不支持的时间粒度 granularity: " + tr.getGranularity());
            }
        }
        if (tr.getStart() != null && !tr.getStart().isBlank()) {
            parseDateOrDateTime(tr.getStart().trim(), "timeRange.start");
        }
        if (tr.getEnd() != null && !tr.getEnd().isBlank()) {
            parseDateOrDateTime(tr.getEnd().trim(), "timeRange.end");
        }
    }

    private void validateSortWhitelist(MqlQuery mql, List<SemMetric> requestedMetrics) {
        validateSort(mql.getSort());
        if (mql.getSort() == null || mql.getSort().isEmpty()) {
            return;
        }
        Set<String> allowedFields = new LinkedHashSet<>();
        if (mql.getDimensions() != null) {
            for (MqlQuery.DimensionRef d : mql.getDimensions()) {
                if (d != null && d.getCode() != null) {
                    allowedFields.add(d.getCode().trim());
                }
            }
        }
        String compareType = (mql.getCompare() != null && mql.getCompare().getType() != null
                && !"NONE".equalsIgnoreCase(mql.getCompare().getType().trim()))
                ? mql.getCompare().getType().trim().toLowerCase(Locale.ROOT) : null;
        for (SemMetric m : requestedMetrics) {
            allowedFields.add(m.getCode());
            if (compareType != null) {
                allowedFields.add(m.getCode() + "_prev");
                allowedFields.add(m.getCode() + "_" + compareType + "_rate");
                allowedFields.add(m.getCode() + "_" + compareType + "_diff");
            }
        }
        for (MqlQuery.SortItem s : mql.getSort()) {
            String field = s.getField().trim();
            if (!allowedFields.contains(field)) {
                throw new MqlValidationException("排序字段 [" + field + "] 不在本次查询合法输出列中");
            }
        }
    }

    private void assertDimensionAlignableAcrossModels(
            SemDimension baseDim,
            String dimCode,
            Map<Long, SemModel> modelsById,
            Map<Long, List<SemDimension>> modelDimensions) {
        String conformedKey = baseDim.getConformedKey();
        for (Long mid : modelsById.keySet()) {
            boolean matched = false;
            for (SemDimension d : modelDimensions.getOrDefault(mid, List.of())) {
                if (dimCode.equals(d.getCode())
                        || (conformedKey != null && !conformedKey.isBlank() && conformedKey.equals(d.getConformedKey()))) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                throw new MqlValidationException(
                        "跨模型查询的分组维度 [" + dimCode + "] 必须在所有涉及模型中均可对齐（同编码或同 conformed_key）");
            }
        }
    }

    private void validateSort(List<MqlQuery.SortItem> sort) {
        if (sort == null) {
            return;
        }
        for (MqlQuery.SortItem s : sort) {
            if (s == null || s.getField() == null || !SAFE_IDENTIFIER.matcher(s.getField().trim()).matches()) {
                throw new MqlValidationException("非法排序字段: " + (s != null ? s.getField() : null));
            }
            if (s.getDirection() != null && !s.getDirection().isBlank()) {
                String dir = s.getDirection().trim().toUpperCase(Locale.ROOT);
                if (!VALID_SORT_DIRS.contains(dir)) {
                    throw new MqlValidationException("非法排序方向: " + s.getDirection());
                }
            }
        }
    }

    private SemMetric resolvePublishedMetric(String code, Map<String, SemMetric> acc, Set<String> visiting) {
        if (acc.containsKey(code)) {
            return acc.get(code);
        }
        if (!visiting.add(code)) {
            throw new MqlValidationException("指标依赖存在循环引用: " + code);
        }
        SemMetric metric = metricMapper.selectByCode(code);
        if (metric == null) {
            throw new MqlValidationException("未找到指标 [" + code + "]，请确认指标编码是否正确");
        }
        if (!SemanticApprovalStatus.PUBLISHED.equalsIgnoreCase(metric.getApprovalStatus())) {
            throw new MqlValidationException("指标 [" + code + "] 当前状态为 " + metric.getApprovalStatus() + "，仅允许查询已发布指标");
        }
        acc.put(code, metric);

        if ("RATIO".equalsIgnoreCase(metric.getMetricType()) || "DERIVED".equalsIgnoreCase(metric.getMetricType())) {
            for (String refCode : parseStringArray(metric.getRefMetricCodesJson())) {
                resolvePublishedMetric(refCode, acc, visiting);
            }
        }
        visiting.remove(code);
        return metric;
    }

    private String resolvePhysicalTable(SemModel model) {
        DwDatasetTable table = datasetTableMapper.selectById(model.getDatasetId());
        if (table == null) {
            throw new MqlValidationException("语义模型 [" + model.getCode() + "] 绑定的数据集不存在: " + model.getDatasetId());
        }
        String physical = table.getDorisTable();
        if ((physical == null || physical.isBlank()) && table.getInfo() != null) {
            try {
                JsonNode info = objectMapper.readTree(table.getInfo());
                if (info.hasNonNull("table")) {
                    physical = info.get("table").asText();
                }
            } catch (Exception ignored) {
                // fallback below
            }
        }
        if (physical == null || !SAFE_TABLE.matcher(physical.trim()).matches()) {
            throw new MqlValidationException("语义模型 [" + model.getCode() + "] 未配置合法物理表名");
        }
        return physical.trim();
    }

    private void assertModelsReachable(
            Set<Long> modelIds,
            List<SemRelation> activeRelations,
            Map<Long, List<SemDimension>> modelDimensions) {
        if (modelIds.size() <= 1) {
            return;
        }
        // 可通过 ACTIVE sem_relation 连通，或各自拥有相同的公共一致性维度 conformed_key
        Set<String> commonKeys = null;
        for (Long mid : modelIds) {
            Set<String> keys = new HashSet<>();
            for (SemDimension d : modelDimensions.getOrDefault(mid, List.of())) {
                if (d.getConformedKey() != null && !d.getConformedKey().isBlank()) {
                    keys.add(d.getConformedKey().trim());
                }
            }
            if (commonKeys == null) {
                commonKeys = keys;
            } else {
                commonKeys.retainAll(keys);
            }
        }
        if (commonKeys != null && !commonKeys.isEmpty()) {
            return;
        }

        // 检查活跃关联图连通性
        Map<Long, Set<Long>> adj = new HashMap<>();
        for (SemRelation r : activeRelations) {
            adj.computeIfAbsent(r.getLeftModelId(), k -> new HashSet<>()).add(r.getRightModelId());
            adj.computeIfAbsent(r.getRightModelId(), k -> new HashSet<>()).add(r.getLeftModelId());
        }
        Long start = modelIds.iterator().next();
        Set<Long> visited = new HashSet<>();
        ArrayDeque<Long> queue = new ArrayDeque<>();
        queue.add(start);
        visited.add(start);
        while (!queue.isEmpty()) {
            Long curr = queue.poll();
            for (Long next : adj.getOrDefault(curr, Set.of())) {
                if (visited.add(next)) {
                    queue.add(next);
                }
            }
        }
        if (!visited.containsAll(modelIds)) {
            throw new MqlValidationException("所选跨模型指标之间缺少已启用的关联关系或公共一致性维度，无法安全关联计算");
        }
    }

    private SemDimension resolveAndAuthorizeDimension(
            String dimCode,
            List<SemMetric> requestedMetrics,
            Map<Long, SemModel> modelsById,
            Map<Long, List<SemDimension>> modelDimensions,
            List<SemRelation> activeRelations) {
        if (!SAFE_IDENTIFIER.matcher(dimCode).matches()) {
            throw new MqlValidationException("非法维度编码: " + dimCode);
        }
        // 白名单检查：若指标配置了 allowedDimCodesJson，则必须命中
        for (SemMetric m : requestedMetrics) {
            List<String> allowed = parseStringArray(m.getAllowedDimCodesJson());
            if (!allowed.isEmpty() && !allowed.contains(dimCode)) {
                throw new MqlValidationException(
                        "指标 [" + m.getName() + "] 不支持按维度 [" + dimCode + "] 分组或筛选",
                        true, allowed);
            }
        }
        // 仅在已涉及模型中查找该维度（未实现维度表 JOIN 前禁止放行邻接模型维度）
        for (Long modelId : modelsById.keySet()) {
            for (SemDimension d : modelDimensions.getOrDefault(modelId, List.of())) {
                if (dimCode.equals(d.getCode())) {
                    return d;
                }
            }
        }
        throw new MqlValidationException("维度 [" + dimCode + "] 不存在或不属于所选指标所属模型");
    }

    private void validateFilterItem(
            MqlQuery.FilterItem f,
            List<SemMetric> requestedMetrics,
            Map<Long, SemModel> modelsById,
            Map<Long, List<SemDimension>> modelDimensions,
            List<SemRelation> activeRelations,
            Map<String, SemDimension> resolvedDims) {
        if (f == null || f.getDimCode() == null || f.getDimCode().isBlank()) {
            throw new MqlValidationException("过滤条件维度编码不能为空");
        }
        validateOp(f.getOp());
        SemDimension dim = resolveAndAuthorizeDimension(
                f.getDimCode().trim(), requestedMetrics, modelsById, modelDimensions, activeRelations);
        resolvedDims.put(dim.getCode(), dim);

        String op = f.getOp().trim().toUpperCase(Locale.ROOT);
        if ("IN".equals(op) || "NOT_IN".equals(op)) {
            if (!(f.getValue() instanceof Collection<?> col) || col.isEmpty()) {
                throw new MqlValidationException("IN/NOT_IN 过滤值必须为非空数组: " + f.getDimCode());
            }
            for (Object elem : col) {
                validateTypedScalar(dim, elem);
            }
        } else if ("BETWEEN".equals(op)) {
            if (!(f.getValue() instanceof List<?> list) || list.size() != 2) {
                throw new MqlValidationException("BETWEEN 过滤值必须为长度为 2 的数组: " + f.getDimCode());
            }
            validateTypedScalar(dim, list.get(0));
            validateTypedScalar(dim, list.get(1));
        } else {
            validateTypedScalar(dim, f.getValue());
        }
    }

    private void validateOp(String rawOp) {
        if (rawOp == null || !VALID_OPS.contains(rawOp.trim().toUpperCase(Locale.ROOT))) {
            throw new MqlValidationException("不支持的过滤操作符: " + rawOp);
        }
    }

    private void validateTypedScalar(SemDimension dim, Object val) {
        if (val == null) {
            throw new MqlValidationException("过滤条件值不能为空: " + dim.getCode());
        }
        String dataType = dim.getDataType() == null ? "STRING" : dim.getDataType().trim().toUpperCase(Locale.ROOT);
        if ("INT".equals(dataType) || "BIGINT".equals(dataType)) {
            if (!(val instanceof Number)) {
                try {
                    Long.parseLong(String.valueOf(val).trim());
                } catch (NumberFormatException ex) {
                    throw new MqlValidationException("维度 [" + dim.getCode() + "] 需要数值类型过滤值");
                }
            }
        } else if ("DATE".equals(dataType) || "DATETIME".equals(dataType)) {
            parseDateOrDateTime(String.valueOf(val).trim(), dim.getCode());
        }
    }

    private static void parseDateOrDateTime(String text, String field) {
        try {
            if (text.length() <= 10) {
                LocalDate.parse(text);
            } else {
                LocalDateTime.parse(text, DATETIME_FMT);
            }
        } catch (Exception ex) {
            throw new MqlValidationException("字段 [" + field + "] 日期格式非法（期望 yyyy-MM-dd 或 yyyy-MM-dd HH:mm:ss）: " + text);
        }
    }

    public List<String> parseStringArray(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            log.debug("解析 JSON 字符串数组失败: json={}", json, ex);
            return List.of();
        }
    }
}
