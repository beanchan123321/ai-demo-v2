package com.aidemo.api.warehouse.semantic.compiler;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.List;

/**
 * MQL（Metric Query Language）v1.0 协议模型 — 语义层确定性编译输入。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class MqlQuery {

    private String version = "1.0";
    private List<MetricRef> metrics;
    private List<DimensionRef> dimensions;
    private TimeRange timeRange;
    private List<FilterItem> filters;
    private List<HavingItem> having;
    private CompareSpec compare;
    private List<SortItem> sort;
    private Integer limit = 100;
    private Options options;

    @Data
    public static class MetricRef {
        private String code;
        private String alias;
    }

    @Data
    public static class DimensionRef {
        private String code;
    }

    @Data
    public static class TimeRange {
        private String dimCode;
        private String start;
        private String end;
        private String granularity;
        private String relativePreset;
    }

    @Data
    public static class FilterItem {
        private String dimCode;
        private String op;
        private Object value;
    }

    @Data
    public static class HavingItem {
        private String metricCode;
        private String op;
        private Object value;
    }

    @Data
    public static class CompareSpec {
        private String type;
        private String calcMode;
    }

    @Data
    public static class SortItem {
        private String field;
        private String direction;
    }

    @Data
    public static class Options {
        private Boolean includeTotal;
        private Boolean fillEmptyTimeBucket;
    }
}
