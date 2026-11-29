//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776/S135：阈值评估拆分单条件私有方法（语义不变）
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar 整改：S1541 applyCondition switch 表达式收敛圈复杂度；S1142 各方法返回数收敛；
// S109 阈值容差常量化；S1774/S1941/S2325/S3047/S1449/S139/S103/S1176 配套整改（行为保持）
package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.dto.MetricData;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * 阈值评估服务
 * <p>根据预设的阈值条件判断指标是否触发告警</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ThresholdEvaluatorService {

    /** 等值比较容差（浮点比较精度，S109 常量化） */
    private static final double EQUAL_EPSILON = 0.001;

    /** OUT_OF_RANGE 越界判定倍数（S109 常量化） */
    private static final double OUT_OF_RANGE_MULTIPLIER = 2.0;

    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    /**
     * 评估指标是否触发告警（逐条件评估，任一命中即触发）
     *
     * @param metricFieldsJson 规则的阈值条件 JSON 数组
     * @param metrics 本次采集到的指标数据
     * @return AlertStatus: NORMAL (未触发), TRIGGERED (已触发), ERROR (评估失败)
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    public String evaluate(String metricFieldsJson, List<MetricData> metrics) {
        return evaluateDetail(metricFieldsJson, metrics).getStatus();
    }

    /**
     * 评估并返回命中条件的详情（用于告警通知内容与事件记录）
     *
     * @param metricFieldsJson 规则的阈值条件 JSON 数组
     * @param metrics 本次采集到的指标数据
     * @return 首个命中条件详情；全部未命中返回 NORMAL；解析/评估异常返回 ERROR
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776/S135：单条件评估提取为 evaluateCondition（逐条件顺序与命中即返回语义不变）
    public EvalResult evaluateDetail(String metricFieldsJson, List<MetricData> metrics) {
        log.debug("[evaluateDetail] 开始评估指标，条件数={}, 指标数={}",
                conditionFieldCount(metricFieldsJson), metricsCount(metrics));

        try {
            JsonNode conditions = objectMapper.readTree(metricFieldsJson);

            for (JsonNode condition : conditions) {
                EvalResult result = evaluateCondition(condition, metrics);
                if (result != null) {
                    return result;
                }
            }

            log.debug("[evaluateDetail] 无告警触发");
            return new EvalResult("NORMAL", "", "", "", "*", ">");

        } catch (Exception e) {
            log.error("[evaluateDetail] 评估失败：{}", e.getMessage(), e);
            return new EvalResult("ERROR", "", "", "", "*", ">");
        }
    }

    /** 条件 JSON 长度（null 按 0 计，仅用于调试日志，S1774 三元拆分） */
    private static int conditionFieldCount(String metricFieldsJson) {
        if (metricFieldsJson == null) {
            return 0;
        }
        return metricFieldsJson.length();
    }

    /** 指标数量（null 按 0 计，仅用于调试日志，S1774 三元拆分） */
    private static int metricsCount(List<MetricData> metrics) {
        if (metrics == null) {
            return 0;
        }
        return metrics.size();
    }

    /** 单条件评估：命中返回 TRIGGERED 结果；指标缺失 / 值不可转数字返回 null 继续下一条（S1142 返回数收敛） */
    private EvalResult evaluateCondition(JsonNode condition, List<MetricData> metrics) {
        String field = textValueOr(condition, "field", "*");
        MetricData metric = findMetric(metrics, field);
        if (metric == null || metric.getValue() == null) {
            return null;
        }
        Double actualValue = toDouble(metric.getValue());
        if (actualValue == null) {
            log.warn("[evaluateDetail] 无法将值转换为数字：{}", metric.getValue());
            return null;
        }
        return evaluateThreshold(condition, field, metric, actualValue);
    }

    /** 阈值判定：命中即返回触发详情（S1941 operator/threshold/metricName 就近声明） */
    private EvalResult evaluateThreshold(JsonNode condition, String field, MetricData metric, double actualValue) {
        String operator = textValueOr(condition, "operator", ">");
        double threshold = 0;
        if (condition.has("threshold")) {
            threshold = condition.get("threshold").asDouble();
        }
        String metricName = textValueOr(condition, "metricName", field);

        if (applyCondition(operator, actualValue, threshold)) {
            log.info("[evaluateDetail] 告警已触发 - 指标：{} {} {}, 当前值：{}",
                    field, operator, threshold, actualValue);
            return new EvalResult("TRIGGERED", String.valueOf(metric.getValue()),
                    String.valueOf(threshold), metricName, field, operator);
        }
        return null;
    }

    /** 条件节点文本取值兜底（S1774 三元拆分） */
    private static String textValueOr(JsonNode condition, String fieldName, String fallback) {
        if (condition.has(fieldName)) {
            return condition.get(fieldName).asText();
        }
        return fallback;
    }

    /**
     * 按字段名匹配采集到的指标（count(*) 大小写不敏感；精确匹配优先，S3047 双循环合并，语义不变）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private static MetricData findMetric(List<MetricData> metrics, String field) {
        if (metrics == null || metrics.isEmpty()) {
            return null;
        }
        MetricData caseInsensitiveMatch = null;
        for (MetricData metric : metrics) {
            if (metric.getField() != null) {
                if (metric.getField().equals(field)) {
                    return metric;
                }
                if (caseInsensitiveMatch == null && metric.getField().equalsIgnoreCase(field)) {
                    caseInsensitiveMatch = metric;
                }
            }
        }
        return caseInsensitiveMatch;
    }

    /**
     * 数值转换，失败返回 null（S1142/S2325：拆 tryParse 后返回数收敛，改 static）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private static Double toDouble(Object value) {
        Double parsed = null;
        if (value instanceof Number number) {
            parsed = number.doubleValue();
        }
        if (parsed == null && value instanceof String text) {
            parsed = tryParseDouble(text);
        }
        return parsed;
    }

    /** 字符串数值解析，格式非法返回 null */
    private static Double tryParseDouble(String text) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 应用条件判断逻辑（S1541：switch 表达式收敛圈复杂度，语义与原 switch fall-through 一致）
     */
    private boolean applyCondition(String operator, double actualValue, double threshold) {
        String op = operator.trim().toUpperCase(Locale.ROOT);
        Boolean result = evaluateKnownOperator(op, actualValue, threshold);
        if (result != null) {
            return result;
        }
        log.warn("[applyCondition] 未知操作符：{}", operator);
        return false;
    }

    /** 已知操作符判定；未知操作符返回 null 交给调用方告警日志（S1142 返回数收敛） */
    private Boolean evaluateKnownOperator(String op, double actualValue, double threshold) {
        return switch (op) {
            case ">", "<", ">=", "<=" -> compareValues(op, actualValue, threshold);
            case "=", "==", "EQUAL" -> Math.abs(actualValue - threshold) < EQUAL_EPSILON;
            case "!=", "NEQ", "NOT_EQUAL" -> Math.abs(actualValue - threshold) >= EQUAL_EPSILON;
            case "NOT_IN", "OUT_OF_RANGE" ->
                    actualValue < threshold || actualValue > threshold * OUT_OF_RANGE_MULTIPLIER;
            default -> null;
        };
    }

    /** 比较类操作符（> < >= <=）判定 */
    private static boolean compareValues(String op, double actualValue, double threshold) {
        return switch (op) {
            case ">" -> actualValue > threshold;
            case "<" -> actualValue < threshold;
            case ">=" -> actualValue >= threshold;
            default -> actualValue <= threshold;
        };
    }

    /**
     * 评估结果 DTO
     */
    public static class EvalResult {
        private final String status;
        private final String triggerValue;
        private final String expectedValue;
        private final String metricName;
        private final String metricField;
        private final String operator;

        /**
         * 构造评估结果
         *
         * @param status 评估状态（NORMAL / TRIGGERED / ERROR）
         * @param triggerValue 触发时的实际指标值
         * @param expectedValue 阈值期望值
         * @param metricName 指标名称
         * @param metricField 指标字段
         * @param operator 命中的比较操作符
         */
        public EvalResult(String status, String triggerValue, String expectedValue,
                          String metricName, String metricField, String operator) {
            this.status = status;
            this.triggerValue = triggerValue;
            this.expectedValue = expectedValue;
            this.metricName = metricName;
            this.metricField = metricField;
            this.operator = operator;
        }

        public String getStatus() { return status; }
        public String getTriggerValue() { return triggerValue; }
        public String getExpectedValue() { return expectedValue; }
        public String getMetricName() { return metricName; }
        public String getMetricField() { return metricField; }
        public String getOperator() { return operator; }
    }
}