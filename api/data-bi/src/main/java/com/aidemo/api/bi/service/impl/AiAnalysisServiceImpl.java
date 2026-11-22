//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776/S1192：三个分析方法拆分特征检测/统计/异常收集，字面量常量化（兜底推荐复用 TYPE_TABLE_NORMAL）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：新增 assureDatasetAccessible——AI 分析端点的数据集
// 归属守卫（operator 401 / 引用看板集合单条查询 / 任一看板可读放行，否则 403），全路径只读
package com.aidemo.api.bi.service.impl;

import com.aidemo.api.bi.client.DataWarehouseClient;
import com.aidemo.api.bi.mapper.BiChartViewMapper;
import com.aidemo.api.bi.service.AiAnalysisService;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class AiAnalysisServiceImpl implements AiAnalysisService {

    private final DataWarehouseClient dataWarehouseClient;
    //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH：数据集归属守卫依赖（反查引用看板 + 草稿读私有口径）
    private final BiChartViewMapper chartViewMapper;
    private final PanelService panelService;

    /**
     * 数据集可读性守卫（recommendChartType/generateInsights/detectAnomalies 三端点共用前置校验，
     * 不参与 @Cacheable 结果缓存，按调用者逐请求判定）。
     * //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH（最小安全实现）
     */
    @Override
    public void assureDatasetAccessible(Long datasetId, String operatorName) {
        if (operatorName == null || operatorName.isBlank()) {
            throw new BusinessException(401, "未登录或缺少用户身份");
        }
        List<Long> panelIds = chartViewMapper.selectPanelIdsByDatasetId(datasetId);
        if (panelIds == null || panelIds.isEmpty()) {
            log.warn("【数据安全】AI 分析数据集归属拦截: operator={}, datasetId={}, 无任何看板图表引用", operatorName, datasetId);
            throw new BusinessException(403, "数据集不存在或无权访问");
        }
        // 任一引用看板可读即放行（assureDraftReadAccess：published 公开读、草稿仅创建者）；
        // 看板引用数通常为个位数，逐条短路判定，不做 N+1 以外的额外查询
        for (Long panelId : panelIds) {
            try {
                panelService.assureDraftReadAccess(panelId, operatorName);
                return;
            } catch (BusinessException ignored) {
                // 该看板不可读，继续判定下一个引用看板
            }
        }
        log.warn("【数据安全】AI 分析数据集归属拦截: operator={}, datasetId={}, 引用看板数={} 全部不可读",
                operatorName, datasetId, panelIds.size());
        throw new BusinessException(403, "数据集不存在或无权访问");
    }

    /**
     * 根据数据集字段特征推荐图表类型。
     * 基于维度/度量数量、是否有时间维度等条件生成推荐列表并按分数排序。
     */
    @Override
    @Cacheable(cacheNames = "ai-analysis", key = "'chart-recommend:' + #datasetId")
    @SuppressWarnings("unchecked")
    public Map<String, Object> recommendChartType(Long datasetId) {
        log.info("[recommendChartType] 开始图表类型推荐, datasetId={}", datasetId);
        Map<String, Object> fieldsData = dataWarehouseClient.getDatasetFields(datasetId);
        List<Map<String, Object>> fields = (List<Map<String, Object>>) fieldsData.getOrDefault(KEY_FIELDS, Collections.emptyList());

        //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776：特征检测与规则集提取为私有方法（规则顺序/分值不变）
        FieldFeatures features = detectFieldFeatures(fields);
        List<Map<String, Object>> recommendations = new ArrayList<>();
        collectTrendRecommendations(recommendations, features);
        collectDistributionRecommendations(recommendations, features);

        // 兜底推荐
        if (recommendations.isEmpty()) {
            recommendations.add(buildRecommendation(TYPE_TABLE_NORMAL, "默认推荐表格展示数据", 60));
        }

        // 按分数降序排序
        recommendations.sort((a, b) -> Integer.compare((Integer) b.get(KEY_SCORE), (Integer) a.get(KEY_SCORE)));

        Map<String, Object> result = new HashMap<>();
        result.put("recommendations", recommendations);
        log.info("[recommendChartType] 图表类型推荐完成, datasetId={}, 推荐数={}", datasetId, recommendations.size());
        return result;
    }

    /**
     * 根据数据集样本数据生成数据洞察报告。
     * 包含数值字段统计信息（min/max/avg）和数据质量建议。
     */
    @Override
    @Cacheable(cacheNames = "ai-analysis", key = "'data-insights:' + #datasetId")
    @SuppressWarnings("unchecked")
    public Map<String, Object> generateInsights(Long datasetId) {
        log.info("[generateInsights] 开始生成数据洞察, datasetId={}", datasetId);
        // 获取样本数据
        Map<String, Object> queryRequest = new HashMap<>();
        queryRequest.put(KEY_DATASET_ID, datasetId);
        queryRequest.put("limit", 1000);

        Map<String, Object> chartData = dataWarehouseClient.getChartData(queryRequest);
        List<Map<String, Object>> fields = (List<Map<String, Object>>) chartData.getOrDefault(KEY_FIELDS, Collections.emptyList());
        List<List<Object>> data = (List<List<Object>>) chartData.getOrDefault("data", Collections.emptyList());

        int rowCount = data.size();
        int fieldCount = fields.size();

        //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776：数值字段统计提取为 collectFieldStatistics（统计/建议语义不变）
        List<Map<String, Object>> statistics = new ArrayList<>();
        List<String> suggestions = new ArrayList<>();
        collectFieldStatistics(fields, data, rowCount, statistics, suggestions);

        if (suggestions.isEmpty()) {
            suggestions.add("数据质量良好，可直接用于可视化展示");
        }
        if (rowCount > 100) {
            suggestions.add("数据量较大，建议添加筛选条件或使用聚合视图");
        }

        String summary = String.format("数据集包含 %d 行、%d 个字段，共识别 %d 个数值字段", rowCount, fieldCount, statistics.size());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("summary", summary);
        result.put("statistics", statistics);
        result.put("suggestions", suggestions);
        log.info("[generateInsights] 数据洞察生成完成, datasetId={}, 行数={}, 字段数={}", datasetId, rowCount, fieldCount);
        return result;
    }

    /**
     * 检测指定数值字段的异常值（基于 Z-score，偏离超过 2 个标准差视为异常）。
     */
    @Override
    @Cacheable(cacheNames = "ai-analysis", key = "'anomaly-detect:' + #datasetId + ':' + #fieldName")
    @SuppressWarnings("unchecked")
    public Map<String, Object> detectAnomalies(Long datasetId, String fieldName) {
        log.info("[detectAnomalies] 开始异常检测, datasetId={}, fieldName={}", datasetId, fieldName);
        if (fieldName == null || fieldName.isBlank()) {
            throw new BusinessException("字段名不能为空");
        }

        // 获取字段数据
        Map<String, Object> fieldsData = dataWarehouseClient.getDatasetFields(datasetId);
        List<Map<String, Object>> fields = (List<Map<String, Object>>) fieldsData.getOrDefault(KEY_FIELDS, Collections.emptyList());

        int targetIndex = findFieldIndex(fields, fieldName);
        if (targetIndex == -1) {
            throw new BusinessException("未找到字段: " + fieldName);
        }

        // 查询数据
        Map<String, Object> queryRequest = new HashMap<>();
        queryRequest.put(KEY_DATASET_ID, datasetId);
        queryRequest.put("limit", 10000);
        Map<String, Object> chartData = dataWarehouseClient.getChartData(queryRequest);
        List<List<Object>> data = (List<List<Object>>) chartData.getOrDefault("data", Collections.emptyList());

        // 提取数值
        List<Double> values = extractNumericColumn(data, targetIndex);

        if (values.isEmpty()) {
            throw new BusinessException("字段[" + fieldName + "]无有效数值数据");
        }

        // 计算均值和标准差
        double mean = values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double variance = values.stream().mapToDouble(v -> Math.pow(v - mean, 2)).average().orElse(0);
        double stdDev = Math.sqrt(variance);

        //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776：异常点收集提取为 collectAnomalies（Z-score 口径不变）
        List<Map<String, Object>> anomalies = new ArrayList<>();
        collectAnomalies(data, targetIndex, mean, stdDev, anomalies);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("anomalies", anomalies);
        result.put("mean", Math.round(mean * 100.0) / 100.0);
        result.put("stdDev", Math.round(stdDev * 100.0) / 100.0);
        log.info("[detectAnomalies] 异常检测完成, datasetId={}, fieldName={}, 异常点数={}", datasetId, fieldName, anomalies.size());
        return result;
    }

    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S1192：重复字面量提取常量
    private static final String KEY_FIELDS = "fields";
    private static final String KEY_SCORE = "score";
    private static final String KEY_DATASET_ID = "datasetId";
    private static final String KEY_ORIGIN_NAME = "originName";
    private static final String TYPE_DIMENSION = "dimension";
    private static final String TYPE_MEASURE = "measure";
    private static final String TYPE_TABLE_NORMAL = "table-normal";

    /** 字段特征快照（维度/度量/时间/地理） //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 配套 */
    private record FieldFeatures(long dimensionCount, long measureCount, boolean hasTimeDimension, boolean hasGeoDimension) {}

    /**
     * 检测字段特征：维度/度量计数、时间维度、地理维度（name 含 city/province/country/region/area/location）。
     */
    private FieldFeatures detectFieldFeatures(List<Map<String, Object>> fields) {
        long dimensionCount = fields.stream()
                .filter(f -> "d".equals(f.get("type")) || TYPE_DIMENSION.equals(f.get("type")))
                .count();
        long measureCount = fields.stream()
                .filter(f -> "q".equals(f.get("type")) || TYPE_MEASURE.equals(f.get("type")))
                .count();
        boolean hasTimeDimension = fields.stream()
                .anyMatch(f -> "time".equals(f.get("type")) || "date".equals(f.get("type"))
                        || "datetime".equals(f.get("type")) || "timestamp".equals(f.get("type")));
        boolean hasGeoDimension = fields.stream()
                .anyMatch(f -> {
                    String name = String.valueOf(f.getOrDefault("name", f.getOrDefault(KEY_ORIGIN_NAME, ""))).toLowerCase();
                    return name.contains("city") || name.contains("province") || name.contains("country")
                            || name.contains("region") || name.contains("area") || name.contains("location");
                });
        return new FieldFeatures(dimensionCount, measureCount, hasTimeDimension, hasGeoDimension);
    }

    /** 规则1-4：趋势类（时间/地理/柱状/表格） //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取 */
    private void collectTrendRecommendations(List<Map<String, Object>> recommendations, FieldFeatures f) {
        // 规则1：时间维度 → 趋势图
        if (f.hasTimeDimension()) {
            int score = 95;
            if (f.measureCount() >= 2) score = 92;  // 多度量时略降优先级
            recommendations.add(buildRecommendation("line", "包含时间维度，适合展示趋势变化", score));
            recommendations.add(buildRecommendation("area", "包含时间维度，面积图可展示趋势与累积", score - 10));
        }

        // 规则2：地理维度 → 地图
        if (f.hasGeoDimension()) {
            recommendations.add(buildRecommendation("map", "包含地理维度，地图适合展示区域分布", 93));
        }

        // 规则3：维度<=5 且度量>=1 → 柱状图/条形图
        if (f.dimensionCount() <= 5 && f.measureCount() >= 1) {
            int score = f.dimensionCount() <= 2 ? 90 : 85;
            recommendations.add(buildRecommendation("bar", "维度数较少（" + f.dimensionCount() + "个），适合柱状图对比", score));
            if (f.dimensionCount() <= 3) {
                recommendations.add(buildRecommendation("bar-horizontal", "维度少，水平条形图适合长标签展示", score - 5));
            }
        }

        // 规则4：维度>5 → 表格
        if (f.dimensionCount() > 5) {
            recommendations.add(buildRecommendation(TYPE_TABLE_NORMAL, "维度数较多（" + f.dimensionCount() + "个），表格更适合展示多维数据", 88));
        }
    }

    /** 规则5-8：对比类（雷达/双轴/饼图/散点） //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取 */
    private void collectDistributionRecommendations(List<Map<String, Object>> recommendations, FieldFeatures f) {
        // 规则5：度量>=2 → 雷达图/双轴图
        if (f.measureCount() >= 2) {
            recommendations.add(buildRecommendation("radar", "包含多个度量（" + f.measureCount() + "个），雷达图适合多维对比", 80));
            if (f.hasTimeDimension()) {
                recommendations.add(buildRecommendation("dual-axis", "时间+多度量，双轴图可同时展示趋势与量级", 88));
            }
        }

        // 规则6：单维度+单度量 → 饼图/环形图
        if (f.dimensionCount() == 1 && f.measureCount() == 1) {
            recommendations.add(buildRecommendation("pie", "单维度单度量，饼图适合展示占比分布", 85));
            recommendations.add(buildRecommendation("donut", "环形图，更现代的占比展示", 82));
        }

        // 规则7：无度量 → 纯数据表格
        if (f.measureCount() == 0 && f.dimensionCount() > 0) {
            recommendations.add(buildRecommendation(TYPE_TABLE_NORMAL, "无度量字段，表格展示原始数据", 75));
        }

        // 规则8：高基数维度 → 散点图
        if (f.dimensionCount() >= 2 && f.measureCount() >= 1) {
            recommendations.add(buildRecommendation("scatter", "多维+度量，散点图适合发现相关性", 70));
        }
    }

    /**
     * 逐数值字段统计 min/max/avg 并生成质量建议。
     * //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776：自 generateInsights 提取，语义不变。
     */
    private void collectFieldStatistics(List<Map<String, Object>> fields, List<List<Object>> data,
                                        int rowCount, List<Map<String, Object>> statistics,
                                        List<String> suggestions) {
        for (int i = 0; i < fields.size(); i++) {
            Map<String, Object> field = fields.get(i);
            String fieldType = String.valueOf(field.getOrDefault("type", ""));

            // 数值字段计算 min/max/avg
            if ("q".equals(fieldType) || TYPE_MEASURE.equals(fieldType)) {
                String fieldName = String.valueOf(field.getOrDefault("name", field.getOrDefault(KEY_ORIGIN_NAME, "field_" + i)));
                List<Double> values = extractNumericColumn(data, i);

                if (!values.isEmpty()) {
                    double min = values.stream().mapToDouble(Double::doubleValue).min().orElse(0);
                    double max = values.stream().mapToDouble(Double::doubleValue).max().orElse(0);
                    double avg = values.stream().mapToDouble(Double::doubleValue).average().orElse(0);

                    Map<String, Object> stat = new LinkedHashMap<>();
                    stat.put("field", fieldName);
                    stat.put("min", min);
                    stat.put("max", max);
                    stat.put("avg", Math.round(avg * 100.0) / 100.0);
                    stat.put("count", values.size());
                    statistics.add(stat);

                    // 基于统计生成建议
                    if (max - min > avg * 10) {
                        suggestions.add("字段[" + fieldName + "]数据波动较大，建议使用对数坐标轴或分段展示");
                    }
                    if (values.size() < rowCount * 0.5) {
                        suggestions.add("字段[" + fieldName + "]存在较多空值，建议关注数据完整性");
                    }
                }
            }
        }
    }

    /**
     * 提取指定列的非空数值（非数值单元格跳过）。
     * //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776：generateInsights/detectAnomalies 共用提取。
     */
    private List<Double> extractNumericColumn(List<List<Object>> data, int columnIndex) {
        List<Double> values = new ArrayList<>();
        for (List<Object> row : data) {
            if (columnIndex < row.size() && row.get(columnIndex) != null) {
                try {
                    values.add(((Number) row.get(columnIndex)).doubleValue());
                } catch (Exception ignored) {
                    // 非数值跳过
                }
            }
        }
        return values;
    }

    /** 按 name/originName 查找字段下标（未命中返回 -1） //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776 提取 */
    private int findFieldIndex(List<Map<String, Object>> fields, String fieldName) {
        for (int i = 0; i < fields.size(); i++) {
            Map<String, Object> field = fields.get(i);
            String name = String.valueOf(field.getOrDefault("name", field.getOrDefault(KEY_ORIGIN_NAME, "")));
            if (fieldName.equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 找出异常值（偏离超过2个标准差）。
     * //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776：自 detectAnomalies 提取，语义不变。
     */
    private void collectAnomalies(List<List<Object>> data, int targetIndex,
                                  double mean, double stdDev, List<Map<String, Object>> anomalies) {
        for (int i = 0; i < data.size(); i++) {
            List<Object> row = data.get(i);
            if (targetIndex < row.size() && row.get(targetIndex) != null) {
                try {
                    double val = ((Number) row.get(targetIndex)).doubleValue();
                    double zScore = stdDev == 0 ? 0 : (val - mean) / stdDev;
                    if (Math.abs(zScore) > 2) {
                        Map<String, Object> anomaly = new LinkedHashMap<>();
                        anomaly.put("index", i);
                        anomaly.put("value", val);
                        anomaly.put("zScore", Math.round(zScore * 100.0) / 100.0);
                        anomalies.add(anomaly);
                    }
                } catch (Exception ignored) {
                    // 非数值跳过
                }
            }
        }
    }

    private Map<String, Object> buildRecommendation(String type, String reason, int score) {
        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("type", type);
        rec.put("reason", reason);
        rec.put(KEY_SCORE, score);
        return rec;
    }
}
