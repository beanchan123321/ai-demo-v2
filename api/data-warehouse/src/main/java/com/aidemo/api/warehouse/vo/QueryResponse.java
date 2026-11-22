package com.aidemo.api.warehouse.vo;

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
}
