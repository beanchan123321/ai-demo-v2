package com.aidemo.api.warehouse.vo;
import com.aidemo.api.warehouse.semantic.compiler.MqlQuery;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import java.util.List;
import java.util.Map;
/**
 * 统一查询响应 — 覆盖全部查询场景的返回结构。
 *
 * <pre>
 * ┌─────────────────────────────────────────────────────────┐
 * │  data         查询结果行                                  │
 * │  total        满足条件的总行数（分页时返回）                 │
 * │  fields       结果列元数据（列名、类型）                    │
 * │  nextCursor   游标分页：下一页游标值                       │
 * │  hasMore      是否还有更多数据                            │
 * │  explain      EXPLAIN 执行计划文本                        │
 * │  profile      列级 Profiling（distinct/null/min/max/avg）│
 * │  summary      自然语言数据摘要                            │
 * │  sql          实际执行的 SQL（调试用）                     │
 * └─────────────────────────────────────────────────────────┘
 * </pre>
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class QueryResponse {
    /** 查询结果行 */
    private List<Map<String, Object>> data;
    /** 满足条件的总行数（分页时有值） */
    private Long total;
    /** 结果列元数据 */
    private List<FieldMeta> fields;
    /** 游标分页：下一页游标值（null 表示无更多数据） */
    private String nextCursor;
    /** 是否还有更多数据 */
    private Boolean hasMore;
    /** EXPLAIN 执行计划文本 */
    private String explain;
    /** 列级 Profiling */
    private Map<String, ColumnProfile> profile;
    /** 自然语言数据摘要 */
    private String summary;
    /** 实际执行的 SQL（调试用，生产可关闭） */
    private String sql;
    /** 语义层扩展：查询来源（SEMANTIC / DATASET） */
    private String querySource;
    /** 语义层扩展：实际执行的 MQL（DATASET 路径时为 null） */
    private MqlQuery appliedMql;
    /** 语义层扩展：命中的指标口径说明列表 */
    private List<MetricDefinitionMeta> metricDefinitions;
    /** 语义层扩展：明细下钻上下文 */
    private DrilldownContext drilldownContext;
    /** 语义层扩展：关联的 Ontology 对象绑定 */
    private List<OntologyBindingRef> ontologyBindings;
    /** 结果列元数据 */
    @Data
    public static class FieldMeta {
        private String name;
        private String type;
        private String comment;
        public FieldMeta() {}
        public FieldMeta(String name, String type, String comment) {
            this.name = name;
            this.type = type;
            this.comment = comment;
        }
    }
    /** 列级 Profiling 统计 */
    @Data
    public static class ColumnProfile {
        private Long distinctCount;
        private Long nullCount;
        private Object min;
        private Object max;
        private Double avg;
        private Long totalCount;
    }

    @Data
    public static class MetricDefinitionMeta {
        private String code;
        private String name;
        private String formulaDesc;
        private String unit;
        public MetricDefinitionMeta() {}
        public MetricDefinitionMeta(String code, String name, String formulaDesc, String unit) {
            this.code = code;
            this.name = name;
            this.formulaDesc = formulaDesc;
            this.unit = unit;
        }
    }

    @Data
    public static class DrilldownFilter {
        private String field;
        private String dimCode;
        private String op;
        private Object value;
        public DrilldownFilter() {}
        public DrilldownFilter(String field, String op, Object value) {
            this(field, field, op, value);
        }
        public DrilldownFilter(String field, String dimCode, String op, Object value) {
            this.field = field;
            this.dimCode = dimCode;
            this.op = op;
            this.value = value;
        }
    }

    @Data
    public static class DrilldownTimeRange {
        private String field;
        private String dimCode;
        private String start;
        private String end;
        public DrilldownTimeRange() {}
        public DrilldownTimeRange(String field, String start, String end) {
            this(field, field, start, end);
        }
        public DrilldownTimeRange(String field, String dimCode, String start, String end) {
            this.field = field;
            this.dimCode = dimCode;
            this.start = start;
            this.end = end;
        }
    }

    @Data
    public static class DrilldownContext {
        private boolean supported;
        private Long datasetId;
        private String metricCode;
        private List<DrilldownFilter> appliedFilters;
        private DrilldownTimeRange timeRange;
        public DrilldownContext() {}
        public DrilldownContext(boolean supported, Long datasetId, String metricCode,
                                List<DrilldownFilter> appliedFilters, DrilldownTimeRange timeRange) {
            this.supported = supported;
            this.datasetId = datasetId;
            this.metricCode = metricCode;
            this.appliedFilters = appliedFilters;
            this.timeRange = timeRange;
        }
    }

    @Data
    public static class OntologyBindingRef {
        private String dimCode;
        private String ontologyObjectCode;
        public OntologyBindingRef() {}
        public OntologyBindingRef(String dimCode, String ontologyObjectCode) {
            this.dimCode = dimCode;
            this.ontologyObjectCode = ontologyObjectCode;
        }
    }
}
