//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776/S135：阈值评估拆分单条件私有方法（语义不变）
package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.dto.MetricData;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 阈值评估服务
 * <p>根据预设的阈值条件判断指标是否触发告警</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ThresholdEvaluatorService {

    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    /**
     * 评估指标是否触发告警（逐条件评估，任一命中即触发）
     *
     * @return AlertStatus: NORMAL (未触发), TRIGGERED (已触发), ERROR (评估失败)
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    public String evaluate(String metricFieldsJson, List<MetricData> metrics) {
        return evaluateDetail(metricFieldsJson, metrics).getStatus();
    }

    /**
     * 评估并返回命中条件的详情（用于告警通知内容与事件记录）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776/S135：单条件评估提取为 evaluateCondition（逐条件顺序与命中即返回语义不变）
    public EvalResult evaluateDetail(String metricFieldsJson, List<MetricData> metrics) {
        log.debug("[evaluateDetail] 开始评估指标，条件数={}, 指标数={}",
                metricFieldsJson == null ? 0 : metricFieldsJson.length(), metrics == null ? 0 : metrics.size());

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

    /** 单条件评估：命中返回 TRIGGERED 结果；指标缺失 / 值不可转数字 / 未达阈值返回 null 继续下一条 */
    private EvalResult evaluateCondition(JsonNode condition, List<MetricData> metrics) {
        String field = condition.has("field") ? condition.get("field").asText() : "*";
        String operator = condition.has("operator") ? condition.get("operator").asText() : ">";
        double threshold = condition.has("threshold") ? condition.get("threshold").asDouble() : 0;
        String metricName = condition.has("metricName") ? condition.get("metricName").asText() : field;

        MetricData metric = findMetric(metrics, field);
        if (metric == null || metric.getValue() == null) {
            return null;
        }

        Double actualValue = toDouble(metric.getValue());
        if (actualValue == null) {
            log.warn("[evaluateDetail] 无法将值转换为数字：{}", metric.getValue());
            return null;
        }

        if (applyCondition(operator, actualValue, threshold)) {
            log.info("[evaluateDetail] 告警已触发 - 指标：{} {} {}, 当前值：{}",
                    field, operator, threshold, actualValue);
            return new EvalResult("TRIGGERED", String.valueOf(metric.getValue()),
                    String.valueOf(threshold), metricName, field, operator);
        }
        return null;
    }

    /**
     * 按字段名匹配采集到的指标（count(*) 大小写不敏感）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private MetricData findMetric(List<MetricData> metrics, String field) {
        if (metrics == null || metrics.isEmpty()) {
            return null;
        }
        for (MetricData metric : metrics) {
            if (metric.getField() != null && metric.getField().equals(field)) {
                return metric;
            }
        }
        // 兜底：count(*) 类字段大小写差异
        for (MetricData metric : metrics) {
            if (metric.getField() != null && metric.getField().equalsIgnoreCase(field)) {
                return metric;
            }
        }
        return null;
    }

    /**
     * 数值转换，失败返回 null
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private Double toDouble(Object value) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        if (value instanceof String) {
            try {
                return Double.parseDouble((String) value);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    /**
     * 应用条件判断逻辑
     */
    private boolean applyCondition(String operator, double actualValue, double threshold) {
        switch (operator.trim().toUpperCase()) {
            case ">":
                return actualValue > threshold;
            case "<":
                return actualValue < threshold;
            case ">=":
                return actualValue >= threshold;
            case "<=":
                return actualValue <= threshold;
            case "=":
            case "==":
            case "EQUAL":
                return Math.abs(actualValue - threshold) < 0.001;
            case "!=": //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（前端已提供 != 运算符，补齐后端识别）
            case "NEQ":
            case "NOT_EQUAL":
                return Math.abs(actualValue - threshold) >= 0.001;
            case "NOT_IN":
            case "OUT_OF_RANGE":
                return actualValue < threshold || actualValue > threshold * 2;
            default:
                log.warn("[applyCondition] 未知操作符：{}", operator);
                return false;
        }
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

        public EvalResult(String status, String triggerValue, String expectedValue, String metricName, String metricField, String operator) {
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
