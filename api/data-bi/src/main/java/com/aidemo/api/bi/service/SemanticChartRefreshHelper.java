package com.aidemo.api.bi.service;

import com.aidemo.api.bi.client.DataWarehouseClient;
import com.aidemo.api.bi.vo.ChartVO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code SEMANTIC_MQL} 图表免 AI 刷新与下钻辅助器：
 * 解析 {@code bi_chart_view.advanced_config} 中的 {@code queryMode} 与 {@code mqlSpec}，
 * 将看板筛选器（{@code panelFilters} / {@code filters}）与动态时间范围安全合并覆盖至 MQL，
 * 直接调用 {@code data-warehouse} 确定性执行/下钻接口（不经过 LLM）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SemanticChartRefreshHelper {

    public static final String MODE_SEMANTIC_MQL = "SEMANTIC_MQL";
    public static final String KEY_QUERY_MODE = "queryMode";
    public static final String KEY_MQL_SPEC = "mqlSpec";
    private static final int EXPORT_MAX_LIMIT = 1000;

    private final DataWarehouseClient dataWarehouseClient;
    private final ObjectMapper objectMapper;

    public boolean isSemanticMql(ChartVO chart, Map<String, Object> request) {
        Map<String, Object> cfg = resolveAdvancedConfig(chart, request);
        return MODE_SEMANTIC_MQL.equalsIgnoreCase(String.valueOf(cfg.getOrDefault(KEY_QUERY_MODE, "")))
                && cfg.get(KEY_MQL_SPEC) instanceof Map<?, ?>;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> refreshChartData(ChartVO chart, Map<String, Object> request, Long userId, String operatorName) {
        Map<String, Object> cfg = resolveAdvancedConfig(chart, request);
        Map<String, Object> baseMql = (Map<String, Object>) cfg.get(KEY_MQL_SPEC);
        Map<String, Object> mergedMql = mergeDynamicConditions(baseMql, request);
        if (request != null && Boolean.TRUE.equals(request.get("_exportMode"))) {
            Object rawLimit = mergedMql.get("limit");
            int currLimit = rawLimit instanceof Number n ? n.intValue() : 100;
            mergedMql.put("limit", Math.min(EXPORT_MAX_LIMIT, Math.max(currLimit, EXPORT_MAX_LIMIT)));
        }
        log.info("[BiSemanticRefresh] 执行 SEMANTIC_MQL 免 AI 刷新: chartId={}, userId={}",
                chart != null ? chart.getId() : null, userId);
        return dataWarehouseClient.executeSemanticMql(mergedMql, userId, operatorName);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> drillChartData(ChartVO chart, Map<String, Object> request, Long userId, String operatorName) {
        if (request.containsKey("metricCode") || request.containsKey("drilldownMetricCode")) {
            Map<String, Object> cfg = resolveAdvancedConfig(chart, request);
            Map<String, Object> baseMql = cfg.get(KEY_MQL_SPEC) instanceof Map<?, ?> m
                    ? (Map<String, Object>) m : Collections.emptyMap();
            Map<String, Object> mergedMql = mergeDynamicConditions(baseMql, request);

            Map<String, Object> drillReq = new LinkedHashMap<>();
            Object metricCode = request.getOrDefault("drilldownMetricCode", request.get("metricCode"));
            drillReq.put("metricCode", metricCode);
            if (mergedMql.get("filters") instanceof List<?> f && !f.isEmpty()) {
                drillReq.put("filters", f);
            }
            if (mergedMql.get("timeRange") instanceof Map<?, ?> tr && !tr.isEmpty()) {
                drillReq.put("timeRange", tr);
            }
            if (request.get("pageNum") != null) {
                drillReq.put("pageNum", request.get("pageNum"));
            }
            if (request.get("pageSize") != null) {
                drillReq.put("pageSize", request.get("pageSize"));
            }
            return dataWarehouseClient.executeSemanticDrilldown(drillReq, userId, operatorName);
        }
        return refreshChartData(chart, request, userId, operatorName);
    }

    /**
     * 将语义查询返回的行 Map 列表转换为 {@code ChartController#writeChartExcel} 所需的二维表结构。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> toExportPayload(Map<String, Object> semanticResp) {
        List<Map<String, Object>> fields = (List<Map<String, Object>>) semanticResp.getOrDefault("fields", Collections.emptyList());
        List<Map<String, Object>> rawRows = (List<Map<String, Object>>) semanticResp.getOrDefault("data", Collections.emptyList());

        List<String> colNames = new ArrayList<>();
        if (!fields.isEmpty()) {
            for (Map<String, Object> f : fields) {
                colNames.add(String.valueOf(f.get("name")));
            }
        } else if (!rawRows.isEmpty()) {
            colNames.addAll(rawRows.get(0).keySet());
            fields = colNames.stream()
                    .map(c -> Map.<String, Object>of("name", c, "label", c))
                    .toList();
        }

        List<List<Object>> matrix = new ArrayList<>(rawRows.size());
        for (Map<String, Object> row : rawRows) {
            List<Object> line = new ArrayList<>(colNames.size());
            for (String col : colNames) {
                line.add(row.get(col));
            }
            matrix.add(line);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fields", fields);
        out.put("data", matrix);
        return out;
    }

    @SuppressWarnings("unchecked")
    Map<String, Object> mergeDynamicConditions(Map<String, Object> baseMql, Map<String, Object> request) {
        Map<String, Object> merged = new LinkedHashMap<>(baseMql);

        // 1. 合并看板筛选器（panelFilters 或 filters）
        List<Map<String, Object>> mergedFilters = new ArrayList<>();
        if (baseMql.get("filters") instanceof List<?> existing) {
            for (Object item : existing) {
                if (item instanceof Map<?, ?> m) {
                    mergedFilters.add(new LinkedHashMap<>((Map<String, Object>) m));
                }
            }
        }
        appendDynamicFilters(mergedFilters, request != null ? request.get("panelFilters") : null);
        appendDynamicFilters(mergedFilters, request != null ? request.get("filters") : null);
        if (!mergedFilters.isEmpty()) {
            merged.put("filters", mergedFilters);
        }

        // 2. 合并动态时间范围（覆盖 start / end / granularity / dimCode）
        if (request != null && request.get("timeRange") instanceof Map<?, ?> dynTr) {
            Map<String, Object> targetTr = baseMql.get("timeRange") instanceof Map<?, ?> existingTr
                    ? new LinkedHashMap<>((Map<String, Object>) existingTr)
                    : new LinkedHashMap<>();
            for (String key : List.of("dimCode", "start", "end", "granularity", "relativePreset")) {
                if (dynTr.containsKey(key) && dynTr.get(key) != null) {
                    targetTr.put(key, dynTr.get(key));
                }
            }
            merged.put("timeRange", targetTr);
        }
        return merged;
    }

    @SuppressWarnings("unchecked")
    private static void appendDynamicFilters(List<Map<String, Object>> target, Object rawFilters) {
        if (!(rawFilters instanceof List<?> list)) {
            return;
        }
        for (Object item : list) {
            if (item instanceof Map<?, ?> f) {
                Object dimCode = f.containsKey("dimCode") ? f.get("dimCode") : f.get("fieldName");
                Object op = f.containsKey("op") ? f.get("op") : "EQ";
                Object value = f.get("value");
                if (dimCode != null && value != null) {
                    Map<String, Object> normalized = new LinkedHashMap<>();
                    normalized.put("dimCode", String.valueOf(dimCode));
                    normalized.put("op", String.valueOf(op));
                    normalized.put("value", value);
                    target.add(normalized);
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> resolveAdvancedConfig(ChartVO chart, Map<String, Object> request) {
        // 已保存图表（chartId != null）强制以数据库 chart.advancedConfig 为唯一真源，严禁请求体篡改
        if (chart != null && chart.getId() != null) {
            if (chart.getAdvancedConfig() != null && !chart.getAdvancedConfig().isBlank()) {
                try {
                    return objectMapper.readValue(chart.getAdvancedConfig(), new TypeReference<>() {});
                } catch (Exception ex) {
                    log.debug("[BiSemanticRefresh] 解析 chart.advancedConfig 失败: chartId={}, err={}",
                            chart.getId(), ex.getMessage());
                }
            }
            return Collections.emptyMap();
        }
        if (request != null && request.get("advancedConfig") instanceof Map<?, ?> reqCfg) {
            return (Map<String, Object>) reqCfg;
        }
        if (request != null && MODE_SEMANTIC_MQL.equalsIgnoreCase(String.valueOf(request.getOrDefault(KEY_QUERY_MODE, "")))
                && request.get(KEY_MQL_SPEC) instanceof Map<?, ?>) {
            return request;
        }
        if (chart != null && chart.getAdvancedConfig() != null && !chart.getAdvancedConfig().isBlank()) {
            try {
                return objectMapper.readValue(chart.getAdvancedConfig(), new TypeReference<>() {});
            } catch (Exception ex) {
                log.debug("[BiSemanticRefresh] 解析 chart.advancedConfig 失败: chartId={}, err={}",
                        chart.getId(), ex.getMessage());
            }
        }
        return Collections.emptyMap();
    }
}
