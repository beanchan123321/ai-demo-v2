// by [GLM] CHB（P0修安全：filters 级联 @Valid + 上限，使 FilterSpec.op 约束在入口生效，COD-GEN-02）
package com.aidemo.api.warehouse.vo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Size;
import lombok.Data;
/**
 * 统一查询请求 — 一个请求对象覆盖全部数据查询能力
 *
 * <pre>
 * ┌─────────────────────────────────────────────────────────┐
 * │  dataset     数据集标识                                    │
 * │  fields      字段裁剪 (Projection)                        │
 * │  filters     条件过滤 (WHERE)                             │
 * │  groups      分组 (GROUP BY)                              │
 * │  metrics     聚合 (COUNT/SUM/AVG/MIN/MAX)                │
 * │  orders      排序 (ORDER BY)                              │
 * │  cursor      游标分页 (Cursor Streaming)                  │
 * │  offset/limit 偏移分页 / TopN                             │
 * │  sample      抽样 (TABLESAMPLE / ORDER BY RAND)          │
 * │  window      时间窗口 (Time Range + Granularity)         │
 * │  explain     是否返回执行计划                               │
 * │  profile     是否返回列级 Profiling                       │
 * │  summary     是否返回自然语言摘要                           │
 * └─────────────────────────────────────────────────────────┘
 * </pre>
 */
@Data
public class QueryRequest {
    /** 数据集 ID（必填） */
    private Long datasetId;
    /** 字段裁剪 — 只返回指定列 */
    private java.util.List<FieldSpec> fields;
    /** 条件过滤 — WHERE 子句（级联校验 FilterSpec.op 白名单） */
    @Valid
    @Size(max = 20, message = "过滤条件数量不能超过 20")
    private java.util.List<FilterSpec> filters;
    /** 分组 — GROUP BY 子句 */
    private java.util.List<GroupBySpec> groups;
    /** 聚合 — SELECT 中的聚合函数 */
    private java.util.List<AggregateSpec> metrics;
    /** 排序 — ORDER BY 子句 */
    private java.util.List<OrderBySpec> orders;
    /** 游标分页 */
    private CursorSpec cursor;
    /** 偏移量（offset-based 分页） */
    private Integer offset;
    /** 返回行数上限（分页 / TopN） */
    private Integer limit;
    /** 随机抽样 */
    private SampleSpec sample;
    /** 时间窗口 */
    private TimeWindowSpec window;
    /** 是否返回 EXPLAIN 执行计划 */
    private boolean explain;
    /** 是否返回列级 Profiling（distinct/null/min/max/avg） */
    private boolean profile;
    /** 是否返回自然语言摘要 */
    private boolean summary;
    /** 可选：自然语言问句（askdata.semantic.enabled=true 时用于双路语义路由） */
    private String question;
    /** 可选：调用方用户 ID（用于 RLS 行级权限下推） */
    private Long userId;
    /** 可选：链路追踪 ID（用于 Doris 查询取消） */
    private String traceId;
}
