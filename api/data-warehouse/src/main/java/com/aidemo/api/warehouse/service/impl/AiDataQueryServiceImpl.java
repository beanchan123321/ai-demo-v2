// by [GLM] CHB（P0修安全：FilterSpec.op 白名单化堵 SQL 注入拼接点，COD-GEN-02/COD-SQL-01）
// by [GLM] CHB - Sonar 残项：S1068 未用常量改为 quoteCol 复用（同时满足 S6353 列名 \w 简写），S1192 excel 字面量改 TYPE_EXCEL，S1126 时间窗口过滤单 return
package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.entity.DwDatasource;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.provider.ApiProvider;
import com.aidemo.api.warehouse.provider.BiProvider;
import com.aidemo.api.warehouse.provider.FieldInfo;
import com.aidemo.api.warehouse.provider.ProviderFactory;
import com.aidemo.api.warehouse.provider.QueryResult;
import com.aidemo.api.warehouse.service.AiDataQueryService;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.api.warehouse.vo.AggregateSpec;
import com.aidemo.api.warehouse.vo.FieldSpec;
import com.aidemo.api.warehouse.vo.FilterSpec;
import com.aidemo.api.warehouse.vo.GroupBySpec;
import com.aidemo.api.warehouse.vo.OrderBySpec;
import com.aidemo.api.warehouse.vo.QueryRequest;
import com.aidemo.api.warehouse.vo.QueryResponse;
import com.aidemo.api.warehouse.vo.TimeWindowSpec;
import com.aidemo.common.exception.BusinessException;
import com.alibaba.druid.pool.DruidDataSource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.Collections;
import java.util.function.Function;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
/**
 * 统一查询服务实现 — 将 QueryRequest 转换为 SQL / 内存操作。
 *
 * <p>架构:
 * <pre>
 * QueryRequest
 *   ├─ fields   → SELECT
 *   ├─ metrics  → SELECT (aggregate functions)
 *   ├─ filters  → WHERE
 *   ├─ window   → WHERE (time range)
 *   ├─ cursor   → WHERE (cursorField > lastValue)
 *   ├─ groups   → GROUP BY
 *   ├─ orders   → ORDER BY
 *   ├─ offset/limit → LIMIT/OFFSET
 *   ├─ sample   → ORDER BY RAND() LIMIT
 *   ├─ explain  → EXPLAIN prefix
 *   ├─ profile  → per-column stats sub-queries
 *   └─ summary  → natural language from result data
 * </pre>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiDataQueryServiceImpl implements AiDataQueryService {
    /** 数据集类型与 SQL 拼接片段常量（S1192/S6353） */
    private static final String TYPE_EXCEL = "excel";
    private static final String SQL_WHERE = " WHERE ";
    private static final String SQL_ORDER_BY = " ORDER BY ";
    /** 简单列名白名单（字母/下划线开头，字母数字下划线，≤128；S6353 \w 简写） */
    private static final String COLUMN_NAME_REGEX = "^[a-zA-Z_]\\w{0,127}$";
    private static final int MAX_LIMIT = 1000;
    private static final int DEFAULT_LIMIT = 100;
    private final DwDatasetTableMapper tableMapper;
    private final DwDatasourceMapper datasourceMapper;
    private final DwDatasetFieldMapper fieldMapper;
    private final ProviderFactory providerFactory;
    private final BiSqlValidator biSqlValidator;
    private final ObjectMapper objectMapper;
    private final DorisConfig dorisConfig;

    private com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient sharedDorisJdbcClient;
    private com.aidemo.api.warehouse.semantic.askdata.router.SemanticAskDataRouter semanticAskDataRouter;
    private final java.util.concurrent.atomic.AtomicReference<com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient> fallbackDorisJdbcClient =
            new java.util.concurrent.atomic.AtomicReference<>();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSharedDorisJdbcClient(com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient sharedDorisJdbcClient) {
        this.sharedDorisJdbcClient = sharedDorisJdbcClient;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSemanticAskDataRouter(
            com.aidemo.api.warehouse.semantic.askdata.router.SemanticAskDataRouter semanticAskDataRouter) {
        this.semanticAskDataRouter = semanticAskDataRouter;
    }

    private JdbcTemplate getDorisJdbcTemplate() {
        if (sharedDorisJdbcClient != null) {
            return sharedDorisJdbcClient.getJdbcTemplate();
        }
        com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient cached = fallbackDorisJdbcClient.get();
        if (cached == null) {
            com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient created =
                    new com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient(dorisConfig);
            cached = fallbackDorisJdbcClient.compareAndSet(null, created) ? created : fallbackDorisJdbcClient.get();
        }
        return cached.getJdbcTemplate();
    }
    // ═══════════════════════════════════════════════════
    // 统一查询入口
    // ═══════════════════════════════════════════════════
    /**
     * 统一查询入口 — 支持分页/过滤/聚合/分组/排序/抽样/游标/Profiling/自然语言摘要等全部 12 大数据能力。
     *
     * @param req 统一查询请求
     * @return 查询响应（含数据行、总数、字段元数据、SQL、执行计划、摘要等）
     */
    @Override
    public QueryResponse query(QueryRequest req) {
        if (semanticAskDataRouter != null && semanticAskDataRouter.isSemanticEnabled()
                && req.getQuestion() != null && !req.getQuestion().isBlank()) {
            Long authUserId = resolveAuthenticatedUserId();
            if (authUserId == null || authUserId <= 0) {
                throw new BusinessException(401, "未登录或缺少有效用户身份");
            }
            var semanticResp = semanticAskDataRouter.tryRouteSemantic(
                    req.getQuestion(), authUserId, req.getTraceId());
            if (semanticResp.isPresent()) {
                return semanticResp.get();
            }
        }
        if (req.getDatasetId() == null) {
            throw new BusinessException("datasetId 不能为空");
        }
        log.info("[query] 开始执行统一查询, datasetId={}, filters={}, groups={}, metrics={}, limit={}",
                req.getDatasetId(),
                req.getFilters() != null ? req.getFilters().size() : 0,
                req.getGroups() != null ? req.getGroups().size() : 0,
                req.getMetrics() != null ? req.getMetrics().size() : 0,
                req.getLimit());
        var ctx = resolve(req.getDatasetId());
        log.info("[query] 数据集解析完成: name={}, type={}", ctx.table.getName(), ctx.table.getType());
        try {
            String dsType = ctx.table.getType();
            QueryResponse response;
            if (isDbType(dsType)) {
                response = querySqlBased(ctx, req);
            } else if ("sql".equals(dsType)) {
                response = querySqlBased(ctx, req);
            } else if ("api".equals(dsType)) {
                response = queryApiBased(ctx, req);
            } else {
                throw new BusinessException("不支持的数据集类型: " + dsType);
            }
            log.info("[query] 查询完成, datasetId={}, 返回行数={}, total={}",
                    req.getDatasetId(),
                    response.getData() != null ? response.getData().size() : 0,
                    response.getTotal());
            return response;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("[query] 查询失败: datasetId={}", req.getDatasetId(), e);
            throw new BusinessException("数据查询失败: " + e.getMessage());
        }
    }
    // ═══════════════════════════════════════════════════
    // SQL-based 查询 (db / excel / sql 类型)
    // ═══════════════════════════════════════════════════
    private QueryResponse querySqlBased(DatasetCtx ctx, QueryRequest req) throws Exception {
        String tableExpr = resolveTableExpr(ctx);
        // ── 1. Profiling 模式 ──
        if (req.isProfile()) {
            return doProfile(ctx, tableExpr, req);
        }
        // ── 2. 构建主查询 SQL ──
        String mainSql = buildMainSql(tableExpr, req);
        // ── 3. EXPLAIN（// by [GLM] CHB S1541 拆分） ──
        String explainPlan = buildExplainPlan(ctx, req, mainSql);
        // ── 4. COUNT（分页模式时，// by [GLM] CHB S1541 拆分） ──
        Long total = resolveTotalCount(ctx, tableExpr, req);
        // ── 5. 执行主查询 ──
        validate(mainSql);
        int resultLimit = resolveLimit(req);
        QueryResult qr = execute(ctx, mainSql, resultLimit + 1); // +1 for hasMore detection
        // ── 6. 组装 QueryResponse（// by [GLM] CHB S1541 拆分） ──
        return assembleQueryResponse(ctx, req, mainSql, explainPlan, total, qr, resultLimit);
    }

    /** EXPLAIN 计划构建：explain 模式执行 EXPLAIN 并拼接为文本 */
    private String buildExplainPlan(DatasetCtx ctx, QueryRequest req, String mainSql) throws Exception {
        if (!req.isExplain()) {
            return null;
        }
        String explainSql = "EXPLAIN " + mainSql;
        validate(explainSql);
        QueryResult er = execute(ctx, explainSql, 100);
        return er.getRows().stream()
                .map(r -> r.values().stream().map(String::valueOf).collect(Collectors.joining(" | ")))
                .collect(Collectors.joining("\n"));
    }

    /** 非聚合且非游标模式下执行 COUNT，其余返回 null */
    private Long resolveTotalCount(DatasetCtx ctx, String tableExpr, QueryRequest req) {
        boolean hasAgg = req.getMetrics() != null && !req.getMetrics().isEmpty();
        boolean hasGroup = req.getGroups() != null && !req.getGroups().isEmpty();
        if (hasAgg || hasGroup || req.getCursor() != null) {
            return null;
        }
        String countSql = buildCountSql(tableExpr, req);
        return executeCount(ctx, countSql);
    }

    /** 组装 QueryResponse：游标截断、字段元数据与摘要 */
    private QueryResponse assembleQueryResponse(DatasetCtx ctx, QueryRequest req, String mainSql,
                                                String explainPlan, Long total, QueryResult qr, int resultLimit) {
        QueryResponse resp = new QueryResponse();
        // 游标分页 hasMore 判断
        if (req.getCursor() != null && qr.getRows().size() > resultLimit) {
            qr.setRows(qr.getRows().subList(0, resultLimit));
            resp.setHasMore(true);
            Object lastVal = qr.getRows().get(resultLimit - 1).get(cursorField(req));
            resp.setNextCursor(lastVal != null ? lastVal.toString() : null);
        } else {
            resp.setHasMore(false);
        }
        resp.setData(qr.getRows());
        resp.setTotal(total);
        resp.setExplain(explainPlan);
        resp.setSql(mainSql);
        // 字段元数据
        resp.setFields(buildFieldMetas(ctx, req));
        // 自然语言摘要
        if (req.isSummary()) {
            resp.setSummary(generateSummary(ctx, resp, req));
        }
        return resp;
    }
    // ── 构建主查询 SQL ──────────────────────────
    private String buildMainSql(String tableExpr, QueryRequest req) {
        StringBuilder sql = new StringBuilder("SELECT ");
        boolean hasAgg = req.getMetrics() != null && !req.getMetrics().isEmpty();
        boolean hasGroup = req.getGroups() != null && !req.getGroups().isEmpty();
        // SELECT clause
        sql.append(buildSelectClause(req, hasAgg, hasGroup));
        // FROM
        sql.append(" FROM ").append(tableExpr);
        // WHERE
        String where = buildWhereClause(req);
        if (where != null) {
            sql.append(SQL_WHERE).append(where);
        }
        // GROUP BY（ // by [GLM] CHB S3776/S1854 提取 appendGroupBy，删未用 groupCols 局部变量）
        appendGroupBy(sql, req);
        // ORDER BY（ // by [GLM] CHB 抽样与显式排序并存时双 ORDER BY 语法错误：
        // appendPaging 的 sample 分支会追加 " ORDER BY RAND() LIMIT n"，此处若再拼显式/默认排序，
        // 同一语句出现两个 ORDER BY 直接报错；抽样语义以随机序为准，显式排序仅非抽样时生效）
        if (!isSampleQuery(req)) {
            sql.append(buildOrderByClause(req, hasGroup));
        }
        // LIMIT / OFFSET / SAMPLE（ // by [GLM] CHB S3776 提取 appendPaging）
        appendPaging(sql, req);
        return sql.toString();
    }
    /** GROUP BY 子句：时间截断列输出 SELECT 别名一致的表达式 */
    private void appendGroupBy(StringBuilder sql, QueryRequest req) {
        if (req.getGroups() == null || req.getGroups().isEmpty()) {
            return;
        }
        sql.append(" GROUP BY ").append(req.getGroups().stream()
                .map(g -> {
                    if (g.getTimeTrunc() != null && !g.getTimeTrunc().isBlank()) {
                        return timeTruncExpr(quoteCol(g.getField()), g.getTimeTrunc());
                    }
                    return quoteCol(g.getField());
                })
                .collect(Collectors.joining(", ")));
    }
    /** LIMIT / OFFSET / SAMPLE：抽样随机截取，游标模式多取一行用于 hasMore 探测 */
    private void appendPaging(StringBuilder sql, QueryRequest req) {
        if (isSampleQuery(req)) {
            int sampleSize = Math.min(req.getSample().getSize(), MAX_LIMIT);
            sql.append(" ORDER BY RAND() LIMIT ").append(sampleSize);
        } else {
            int limit = resolveLimit(req);
            // 游标模式多取一行
            if (req.getCursor() != null) {
                limit++;
            }
            sql.append(" LIMIT ").append(limit);
            if (req.getOffset() != null && req.getOffset() > 0) {
                sql.append(" OFFSET ").append(req.getOffset());
            }
        }
    }
    // ── SELECT clause ───────────────────────────
    private String buildSelectClause(QueryRequest req, boolean hasAgg, boolean hasGroup) {
        List<String> parts = new ArrayList<>();
        // 分组列（ // by [GLM] CHB S3776 提取 appendGroupParts）
        if (hasGroup && req.getGroups() != null) {
            appendGroupParts(parts, req.getGroups());
        }
        // 聚合列（ // by [GLM] CHB S3776 提取 appendAggParts）
        if (hasAgg) {
            appendAggParts(parts, req.getMetrics());
        }
        // 普通字段（非聚合模式）（ // by [GLM] CHB S3776 提取 appendFieldParts）
        if (!hasAgg && req.getFields() != null && !req.getFields().isEmpty()) {
            appendFieldParts(parts, req.getFields());
        }
        if (parts.isEmpty()) {
            return "*";
        }
        return String.join(", ", parts);
    }
    /** 分组列（时间截断列带 _period 别名） */
    private void appendGroupParts(List<String> parts, List<GroupBySpec> groups) {
        for (GroupBySpec g : groups) {
            if (g.getTimeTrunc() != null && !g.getTimeTrunc().isBlank()) {
                parts.add(timeTruncExpr(quoteCol(g.getField()), g.getTimeTrunc())
                        + " AS " + quoteCol(g.getField() + "_period"));
            } else {
                parts.add(quoteCol(g.getField()));
            }
        }
    }
    /** 聚合列：COUNT/SUM/AVG/MIN/MAX 白名单（ // by [GLM] CHB S3776 整块搬移） */
    private void appendAggParts(List<String> parts, List<AggregateSpec> metrics) {
        for (AggregateSpec m : metrics) {
            String func = m.getFunction().toUpperCase();
            String field = m.getField();
            String alias = aggAlias(m.getAlias(), func, field);
            String expr = switch (func) {
                case "COUNT" -> "COUNT(" + (field != null ? quoteCol(field) : "*") + ")";
                case "COUNT_DISTINCT" -> "COUNT(DISTINCT " + quoteCol(requireField(field, func)) + ")";
                case "COUNT_DISTINCT_DATE" -> "COUNT(DISTINCT DATE(" + quoteCol(requireField(field, func)) + "))";
                case "SUM" -> "SUM(" + quoteCol(requireField(field, func)) + ")";
                case "AVG" -> "AVG(" + quoteCol(requireField(field, func)) + ")";
                case "MIN" -> "MIN(" + quoteCol(requireField(field, func)) + ")";
                case "MAX" -> "MAX(" + quoteCol(requireField(field, func)) + ")";
                default -> throw new BusinessException("不支持的聚合函数: " + func);
            };
            parts.add(expr + " AS " + quoteCol(alias));
        }
    }
    /** 普通字段列（显式别名优先） */
    private void appendFieldParts(List<String> parts, List<FieldSpec> fields) {
        for (FieldSpec f : fields) {
            if (f.getAlias() != null && !f.getAlias().isBlank()) {
                parts.add(quoteCol(f.getName()) + " AS " + quoteCol(f.getAlias()));
            } else {
                parts.add(quoteCol(f.getName()));
            }
        }
    }
    // ── COUNT SQL ──────────────────────────────
    private String buildCountSql(String tableExpr, QueryRequest req) {
        String where = buildWhereClause(req);
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM ").append(tableExpr);
        if (where != null) {
            sql.append(SQL_WHERE).append(where);
        }
        return sql.toString();
    }
    // ── WHERE clause (filters + window + cursor) ──
    private String buildWhereClause(QueryRequest req) {
        List<String> conditions = new ArrayList<>();
        // 普通过滤
        if (req.getFilters() != null) {
            for (FilterSpec f : req.getFilters()) {
                String cond = buildFilterCondition(f);
                if (cond != null) {
                    conditions.add(cond);
                }
            }
        }
        // 时间窗口（ // by [GLM] CHB S3776 提取 appendWindowCondition）
        appendWindowCondition(conditions, req.getWindow());
        // 游标条件（ // by [GLM] CHB S3776 提取 appendCursorCondition）
        appendCursorCondition(conditions, req);
        return conditions.isEmpty() ? null : String.join(" AND ", conditions);
    }
    /** 时间窗口条件：start/end 字符串比较（escape 后内联） */
    private void appendWindowCondition(List<String> conditions, TimeWindowSpec w) {
        if (w == null || w.getField() == null) {
            return;
        }
        String col = quoteCol(w.getField());
        if (w.getStart() != null && !w.getStart().isBlank()) {
            conditions.add(col + " >= '" + escape(w.getStart()) + "'");
        }
        if (w.getEnd() != null && !w.getEnd().isBlank()) {
            conditions.add(col + " <= '" + escape(w.getEnd()) + "'");
        }
    }
    /** 游标条件：游标字段 > after 值 */
    private void appendCursorCondition(List<String> conditions, QueryRequest req) {
        if (req.getCursor() == null || req.getCursor().getAfter() == null) {
            return;
        }
        String cf = cursorField(req);
        conditions.add(quoteCol(cf) + " > '" + escape(req.getCursor().getAfter()) + "'");
    }
    // 包内可见：供同包单测直接验证 op 白名单（原 private）
    String buildFilterCondition(FilterSpec f) {
        if (f.getField() == null || f.getOp() == null) {
            return null;
        }
        String col = quoteCol(f.getField());
        // op 必须命中白名单，禁止进入 default 拼接分支（P0 安全修复：op 此前可携带任意 SQL 片段）
        String op = f.getOp().trim().toLowerCase(Locale.ROOT);
        Object val = f.getValue();
        // by [GLM] CHB S1541：in/between/比较类拆分辅助方法
        return switch (op) {
            case "is null" -> col + " IS NULL";
            case "is not null" -> col + " IS NOT NULL";
            case "in" -> buildInCondition(col, val);
            case "in_or_null" -> buildInOrNullCondition(col, val);
            case "between" -> buildBetweenCondition(col, String.valueOf(val), f);
            case "like" -> col + " LIKE '%" + escape(String.valueOf(val)) + "%'";
            case "=", "!=", "<>", ">", "<", ">=", "<=" -> buildComparisonCondition(col, op, val);
            default -> throw new BusinessException("非法的过滤操作符: " + f.getOp());
        };
    }

    /** IN 条件：值列表转义拼接，非列表返回 null（S1541 拆分辅助）。 */
    private String buildInCondition(String col, Object val) {
        if (!(val instanceof List<?> list)) {
            return null;
        }
        String inVals = list.stream()
                .map(v -> "'" + escape(String.valueOf(v)) + "'")
                .collect(Collectors.joining(", "));
        return col + " IN (" + inVals + ")";
    }

    /** IN 或 NULL 条件：用于允许全局/通用记录（dept_id IS NULL）的行级范围过滤。 */
    private String buildInOrNullCondition(String col, Object val) {
        String inCond = buildInCondition(col, val);
        return inCond == null ? col + " IS NULL" : "(" + inCond + " OR " + col + " IS NULL)";
    }

    /** BETWEEN 条件：两端均非空才生成，否则返回 null（S1541 拆分辅助）。 */
    private String buildBetweenCondition(String col, String v1raw, FilterSpec f) {
        String v1 = "'" + escape(v1raw) + "'";
        if (f.getValue2() == null) {
            return null;
        }
        String v2 = "'" + escape(String.valueOf(f.getValue2())) + "'";
        return col + " BETWEEN " + v1 + " AND " + v2;
    }

    /** 比较/等值条件：数值裸拼，否则引号转义（S1541 拆分辅助）。 */
    private String buildComparisonCondition(String col, String op, Object val) {
        String escapedVal = String.valueOf(val);
        boolean isNum = isNumeric(escapedVal);
        String literal = isNum ? escapedVal : "'" + escape(escapedVal) + "'";
        return col + " " + op + " " + literal;
    }
    // ── ORDER BY clause ────────────────────────
    private String buildOrderByClause(QueryRequest req, boolean hasGroup) {
        if (req.getOrders() != null && !req.getOrders().isEmpty()) {
            String orderParts = req.getOrders().stream()
                    .map(o -> {
                        String dir = "desc".equalsIgnoreCase(o.getDirection()) ? " DESC" : " ASC";
                        return quoteCol(o.getField()) + dir;
                    })
                    .collect(Collectors.joining(", "));
            return SQL_ORDER_BY + orderParts;
        }
        // 游标模式默认按游标字段排序
        if (req.getCursor() != null) {
            String cf = cursorField(req);
            return SQL_ORDER_BY + quoteCol(cf) + " ASC";
        }
        // 分组模式默认按分组字段排序
        if (hasGroup && req.getGroups() != null && !req.getGroups().isEmpty()) {
            GroupBySpec g = req.getGroups().get(0);
            if (g.getTimeTrunc() != null && !g.getTimeTrunc().isBlank()) {
                return SQL_ORDER_BY + timeTruncExpr(quoteCol(g.getField()), g.getTimeTrunc()) + " ASC";
            }
            return SQL_ORDER_BY + quoteCol(g.getField()) + " ASC";
        }
        return "";
    }
    // ═══════════════════════════════════════════════════
    // Profiling 模式
    // ═══════════════════════════════════════════════════
    private QueryResponse doProfile(DatasetCtx ctx, String tableExpr, QueryRequest req) throws Exception {
        List<String> targetFields = resolveProfileFields(ctx, req);
        Map<String, QueryResponse.ColumnProfile> profileMap = new LinkedHashMap<>();
        for (String f : targetFields) {
            // 逐列画像（ // by [GLM] CHB S3776 提取 profileOneColumn）
            profileMap.put(f, profileOneColumn(ctx, tableExpr, req, f));
        }
        QueryResponse resp = new QueryResponse();
        resp.setProfile(profileMap);
        resp.setTotal((long) targetFields.size());
        return resp;
    }
    /** 单列画像：COUNT/DISTINCT/NULL/MIN/MAX（+数值列 AVG）统计（ // by [GLM] CHB S3776 整块搬移） */
    private QueryResponse.ColumnProfile profileOneColumn(DatasetCtx ctx, String tableExpr,
                                                         QueryRequest req, String f) throws Exception {
        String col = quoteCol(f);
        DwDatasetField df = findField(ctx, f);
        StringBuilder sql = new StringBuilder("SELECT ")
                .append("COUNT(*) AS total_rows, ")
                .append("COUNT(DISTINCT ").append(col).append(") AS distinct_count, ")
                .append("SUM(CASE WHEN ").append(col).append(" IS NULL THEN 1 ELSE 0 END) AS null_count, ")
                .append("MIN(").append(col).append(") AS min_val, ")
                .append("MAX(").append(col).append(") AS max_val");
        if (df != null && isNumericType(df.getDeType())) {
            sql.append(", AVG(CAST(").append(col).append(" AS DOUBLE)) AS avg_val");
        }
        sql.append(" FROM ").append(tableExpr);
        String where = buildWhereClause(req);
        if (where != null) {
            sql.append(SQL_WHERE).append(where);
        }
        validate(sql.toString());
        QueryResult r = execute(ctx, sql.toString(), 1);
        QueryResponse.ColumnProfile cp = new QueryResponse.ColumnProfile();
        if (!r.getRows().isEmpty()) {
            Map<String, Object> row = r.getRows().get(0);
            cp.setTotalCount(toLong(row.get("total_rows")));
            cp.setDistinctCount(toLong(row.get("distinct_count")));
            cp.setNullCount(toLong(row.get("null_count")));
            cp.setMin(row.get("min_val"));
            cp.setMax(row.get("max_val"));
            cp.setAvg(row.get("avg_val") instanceof Number n ? n.doubleValue() : null);
        }
        return cp;
    }
    // ═══════════════════════════════════════════════════
    // API-based 查询（内存操作）
    // ═══════════════════════════════════════════════════
    private QueryResponse queryApiBased(DatasetCtx ctx, QueryRequest req) throws Exception {
        List<Map<String, Object>> rows = fetchApiRows(ctx);
        // 过滤 + 时间窗口（ // by [GLM] CHB S3776 提取 applyMemoryFilters）
        rows = applyMemoryFilters(rows, req);
        long total = rows.size();
        // 聚合或列选择（ // by [GLM] CHB S3776 提取 applyMemoryAggregation）
        rows = applyMemoryAggregation(rows, req);
        if (rows != null) {
            total = rows.size();
        }
        // 排序
        if (req.getOrders() != null && !req.getOrders().isEmpty()) {
            sortInMemory(rows, req.getOrders());
        }
        // 抽样 / 分页（ // by [GLM] CHB S3776 提取 applyMemoryPaging）
        rows = applyMemoryPaging(rows, req);
        QueryResponse resp = new QueryResponse();
        resp.setData(rows);
        resp.setTotal(total);
        resp.setHasMore(false);
        resp.setFields(buildFieldMetas(ctx, req));
        if (req.isSummary()) {
            resp.setSummary(generateSummary(ctx, resp, req));
        }
        return resp;
    }
    /** 内存过滤 + 时间窗口（ // by [GLM] CHB S3776 整块搬移） */
    private List<Map<String, Object>> applyMemoryFilters(List<Map<String, Object>> rows, QueryRequest req) {
        List<Map<String, Object>> filtered = rows;
        if (req.getFilters() != null && !req.getFilters().isEmpty()) {
            filtered = filterInMemory(filtered, req.getFilters());
        }
        if (req.getWindow() != null && req.getWindow().getField() != null) {
            filtered = filterTimeInMemory(filtered, req.getWindow());
        }
        return filtered;
    }
    /** 内存聚合或列选择；无聚合时返回 null（调用方保留过滤后行数口径） */
    private List<Map<String, Object>> applyMemoryAggregation(List<Map<String, Object>> rows, QueryRequest req) {
        boolean hasAgg = req.getMetrics() != null && !req.getMetrics().isEmpty();
        boolean hasGroup = req.getGroups() != null && !req.getGroups().isEmpty();
        if (hasAgg || hasGroup) {
            return aggregateInMemory(rows, req);
        }
        // 列选择
        if (req.getFields() != null && !req.getFields().isEmpty()) {
            Set<String> selected = req.getFields().stream()
                    .map(FieldSpec::getName).collect(Collectors.toCollection(LinkedHashSet::new));
            return rows.stream().map(r -> {
                Map<String, Object> m = new LinkedHashMap<>();
                for (String f : selected) {
                    if (r.containsKey(f)) {
                        m.put(f, r.get(f));
                    }
                }
                return m;
            }).collect(Collectors.toList());
        }
        return null;
    }
    /** 内存抽样或分页 */
    private List<Map<String, Object>> applyMemoryPaging(List<Map<String, Object>> rows, QueryRequest req) {
        if (req.getSample() != null && req.getSample().getSize() != null && req.getSample().getSize() > 0) {
            Collections.shuffle(rows);
            return rows.subList(0, Math.min(req.getSample().getSize(), rows.size()));
        }
        // 分页
        int limit = resolveLimit(req);
        int offset = req.getOffset() != null ? req.getOffset() : 0;
        int end = Math.min(offset + limit, rows.size());
        return offset < rows.size() ? new ArrayList<>(rows.subList(offset, end)) : new ArrayList<>();
    }
    // ═══════════════════════════════════════════════════
    // 自然语言摘要生成
    // ═══════════════════════════════════════════════════
    /** 摘要列信息段（ // by [GLM] CHB S3776 整块搬移） */
    private static void appendColumnSummary(StringBuilder sb, QueryResponse resp) {
        if (resp.getData().get(0).isEmpty()) {
            return;
        }
        Set<String> cols = resp.getData().get(0).keySet();
        sb.append("，包含字段: ").append(String.join(", ", cols));
    }
    /** 摘要聚合结果段：聚合模式且结果 ≤20 行时输出前 5 行统计（ // by [GLM] CHB S3776 整块搬移） */
    private void appendAggSummary(StringBuilder sb, QueryResponse resp, QueryRequest req) {
        boolean hasAgg = req.getMetrics() != null && !req.getMetrics().isEmpty();
        if (!hasAgg || resp.getData().size() > 20) {
            return;
        }
        sb.append("。统计结果: ");
        for (int i = 0; i < Math.min(5, resp.getData().size()); i++) {
            Map<String, Object> row = resp.getData().get(i);
            String rowStr = row.entrySet().stream()
                    .map(e -> e.getKey() + "=" + e.getValue())
                    .collect(Collectors.joining(", "));
            if (i > 0) {
                sb.append("; ");
            }
            sb.append(rowStr);
        }
    }
    private String generateSummary(DatasetCtx ctx, QueryResponse resp, QueryRequest req) {
        StringBuilder sb = new StringBuilder();
        sb.append("数据集「").append(ctx.table.getName()).append("」");
        appendSummaryTotalPart(sb, resp);
        appendSummaryDataPart(sb, resp, req);
        sb.append("。");
        return sb.toString();
    }

    /** 摘要总行数段：total 非空时输出「共 N 行数据」（ // by [GLM] CHB S1541 整块搬移） */
    private void appendSummaryTotalPart(StringBuilder sb, QueryResponse resp) {
        if (resp.getTotal() != null) {
            sb.append("共 ").append(resp.getTotal()).append(" 行数据");
        }
    }

    /** 摘要数据段：有数据时输出返回行数+列信息+聚合摘要，无数据时输出无结果（ // by [GLM] CHB S1541 整块搬移） */
    private void appendSummaryDataPart(StringBuilder sb, QueryResponse resp, QueryRequest req) {
        if (resp.getData() != null && !resp.getData().isEmpty()) {
            sb.append("，本次返回 ").append(resp.getData().size()).append(" 行");
            // 列信息（ // by [GLM] CHB S3776 提取 appendColumnSummary）
            appendColumnSummary(sb, resp);
            // 聚合结果摘要（ // by [GLM] CHB S3776 提取 appendAggSummary）
            appendAggSummary(sb, resp, req);
        } else {
            sb.append("，查询无结果");
        }
    }
    // ═══════════════════════════════════════════════════
    // 字段元数据构建
    // ═══════════════════════════════════════════════════
    private List<QueryResponse.FieldMeta> buildFieldMetas(DatasetCtx ctx, QueryRequest req) {
        if (req.getFields() != null && !req.getFields().isEmpty()) {
            return req.getFields().stream().map(f -> {
                DwDatasetField df = findField(ctx, f.getName());
                return new QueryResponse.FieldMeta(
                        f.getAlias() != null ? f.getAlias() : f.getName(),
                        df != null ? df.getType() : "UNKNOWN",
                        df != null ? df.getName() : null
                );
            }).collect(Collectors.toList());
        }
        // 返回全部字段
        return ctx.fields.stream()
                .filter(f -> f.getName() != null && !f.getName().isBlank())
                .map(f -> new QueryResponse.FieldMeta(f.getName(), f.getType(), f.getOriginName()))
                .collect(Collectors.toList());
    }
    // ═══════════════════════════════════════════════════
    // 辅助方法
    // ═══════════════════════════════════════════════════
    record DatasetCtx(DwDatasetTable table, DwDatasource datasource, List<DwDatasetField> fields) {}
    private DatasetCtx resolve(Long datasetId) {
        DwDatasetTable table = tableMapper.selectById(datasetId);
        if (table == null) {
            throw new BusinessException("数据集不存在: " + datasetId);
        }
        DwDatasource ds = null;
        if (table.getDatasourceId() != null) {
            ds = datasourceMapper.selectById(table.getDatasourceId());
            if (ds == null) {
                throw new BusinessException("数据源不存在: " + table.getDatasourceId());
            }
        } else {
            if (!TYPE_EXCEL.equals(table.getType())) {
                throw new BusinessException("数据源不存在: " + table.getDatasourceId());
            }
        }
        // Excel 类型无数据源，datasource 为 null，后续走 Doris 直查
        List<DwDatasetField> fields = fieldMapper.selectByTableId(table.getId());
        return new DatasetCtx(table, ds, fields);
    }
    private boolean isDbType(String type) { return "db".equals(type) || TYPE_EXCEL.equals(type); }
    /** 解析表表达式：db 从 info.table 取，excel 从 dorisTable 取，sql 从 info.sql 取子查询 */
    private String resolveTableExpr(DatasetCtx ctx) throws Exception {
        JsonNode info = objectMapper.readTree(ctx.table.getInfo());
        // by [GLM] CHB S1541：按数据集类型拆分解析
        if ("sql".equals(ctx.table.getType())) {
            return resolveSqlTableExpr(info);
        }
        if (TYPE_EXCEL.equals(ctx.table.getType())) {
            return resolveExcelTableExpr(ctx);
        }
        return resolveDbTableExpr(info);
    }

    /** SQL 类型：取 info.sql 子查询并校验（S1541 拆分辅助）。 */
    private String resolveSqlTableExpr(JsonNode info) {
        String sql = info.has("sql") ? info.get("sql").asText() : null;
        if (sql == null || sql.isBlank()) {
            throw new BusinessException("SQL 类型数据集缺少 SQL 定义");
        }
        biSqlValidator.validate(sql);
        return "(" + sql + ") _t";
    }

    /** Excel 类型：取已关联 Doris 表（S1541 拆分辅助）。 */
    private String resolveExcelTableExpr(DatasetCtx ctx) {
        String dorisTable = ctx.table.getDorisTable();
        if (dorisTable == null || dorisTable.isBlank()) {
            throw new BusinessException("Excel 数据集未关联 Doris 表");
        }
        return dorisTable;
    }

    /** db 类型：取 info.table 物理表名（S1541 拆分辅助）。 */
    private String resolveDbTableExpr(JsonNode info) {
        String t = info.has("table") ? info.get("table").asText() : null;
        if (t == null || t.isBlank()) {
            throw new BusinessException("数据集信息无效");
        }
        return t;
    }
    private int resolveLimit(QueryRequest req) {
        if (req.getLimit() != null && req.getLimit() > 0) {
            return Math.min(req.getLimit(), MAX_LIMIT);
        }
        return DEFAULT_LIMIT;
    }
    private String cursorField(QueryRequest req) {
        if (req.getCursor() != null && req.getCursor().getField() != null) {
            return req.getCursor().getField();
        }
        return "id"; // 默认游标字段
    }
    // ── 时间粒度表达式 ──────────────────────────
    private String timeTruncExpr(String timeField, String granularity) {
        return switch (granularity.toLowerCase(Locale.ROOT)) {
            case "day" -> "DATE(" + timeField + ")";
            case "week" -> "DATE(DATE_SUB(" + timeField + ", INTERVAL WEEKDAY(" + timeField + ") DAY))";
            case "month" -> "DATE_FORMAT(" + timeField + ", '%Y-%m-01')";
            case "quarter" -> "CONCAT(YEAR(" + timeField + "), '-Q', QUARTER(" + timeField + "))";
            case "year" -> "YEAR(" + timeField + ")";
            default -> timeField;
        };
    }
    // ── SQL 校验 & 执行 ────────────────────────
    private void validate(String sql) { biSqlValidator.validate(sql); }
    private long executeCount(DatasetCtx ctx, String countSql) {
        validate(countSql);
        QueryResult r = execute(ctx, countSql, 1);
        if (r.getRows().isEmpty()) {
            return 0;
        }
        Object v = r.getRows().get(0).values().iterator().next();
        return v instanceof Number n ? n.longValue() : 0;
    }
    private QueryResult execute(DatasetCtx ctx, String sql, int limit) {
        // Excel 类型：直接查 Doris
        if (TYPE_EXCEL.equals(ctx.table.getType()) && ctx.datasource == null) { // by [GLM] CHB S1192 字面量改既有常量
            return executeDoris(sql, limit);
        }
        BiProvider provider = providerFactory.getProvider(ctx.datasource.getType());
        return provider.executeQuery(ctx.datasource.getConfiguration(), sql, limit);
    }
    /** 通过 Doris JDBC 执行 SQL 并返回 QueryResult */
    private QueryResult executeDoris(String sql, int limit) {
        JdbcTemplate jdbc = getDorisJdbcTemplate();
        List<Map<String, Object>> rows = jdbc.queryForList(sql);
        if (rows.size() > limit) {
            rows = rows.subList(0, limit);
        }
        List<FieldInfo> fields = new ArrayList<>();
        if (!rows.isEmpty()) {
            for (String col : rows.get(0).keySet()) {
                FieldInfo fi = new FieldInfo();
                fi.setName(col);
                fi.setType("VARCHAR");
                fields.add(fi);
            }
        }
        QueryResult result = new QueryResult();
        result.setFields(fields);
        result.setRows(rows);
        result.setTotal(rows.size());
        return result;
    }
    // ── API 数据 ─────────────────────────────────
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> fetchApiRows(DatasetCtx ctx) throws Exception {
        BiProvider provider = providerFactory.getProvider(ctx.datasource.getType());
        if (!(provider instanceof ApiProvider apiProvider)) {
            throw new BusinessException("API Provider 不可用");
        }
        JsonNode infoNode = objectMapper.readTree(ctx.table.getInfo());
        int apiIndex = infoNode.has("apiDefinitionIndex") ? infoNode.get("apiDefinitionIndex").asInt() : 0;
        String rawData = apiProvider.fetchApiData(ctx.datasource.getConfiguration(), apiIndex);
        JsonNode root = objectMapper.readTree(rawData);
        JsonNode dataNode = root.isArray() ? root : root.get("data");
        if (dataNode == null) {
            dataNode = root.get("result");
        }
        if (dataNode == null) {
            dataNode = root.get("list");
        }
        if (dataNode == null || !dataNode.isArray()) {
            if (root.isObject()) {
                Map<String, Object> single = objectMapper.convertValue(root, Map.class);
                return new ArrayList<>(List.of(single));
            }
            return new ArrayList<>();
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (JsonNode item : dataNode) {
            rows.add(objectMapper.convertValue(item, Map.class));
        }
        return rows;
    }
    // ── 内存操作 ─────────────────────────────────
    private List<Map<String, Object>> filterInMemory(List<Map<String, Object>> rows, List<FilterSpec> filters) {
        return rows.stream().filter(row -> filters.stream().allMatch(f -> matchesMemoryFilter(row, f)))
                .collect(Collectors.toList());
    }
    /** 单行单条件内存过滤匹配（ // by [GLM] CHB S3776/S1126 整块提取为单 return） */
    private boolean matchesMemoryFilter(Map<String, Object> row, FilterSpec f) {
        Object val = row.get(f.getField());
        String sv = val != null ? val.toString() : "";
        String fv = f.getValue() != null ? f.getValue().toString() : "";
        String op = f.getOp().toLowerCase();
        if ("=".equals(op)) {
            return sv.equals(fv);
        }
        if ("!=".equals(op)) {
            return !sv.equals(fv);
        }
        if ("like".equals(op)) {
            return sv.toLowerCase().contains(fv.toLowerCase());
        }
        // by [GLM] CHB S1541：数值比较统一走辅助方法
        return matchesNumericCompare(op, sv, fv);
    }

    /** 数值比较（> < >= <=）：双方均数值时按 double 比较，否则视为不匹配（S1541 拆分辅助）。 */
    private boolean matchesNumericCompare(String op, String sv, String fv) {
        if (!isNumeric(sv) || !isNumeric(fv)) {
            return false;
        }
        double a = Double.parseDouble(sv);
        double b = Double.parseDouble(fv);
        return switch (op) {
            case ">" -> a > b;
            case "<" -> a < b;
            case ">=" -> a >= b;
            case "<=" -> a <= b;
            default -> true;
        };
    }
    private List<Map<String, Object>> filterTimeInMemory(List<Map<String, Object>> rows, TimeWindowSpec w) {
        return rows.stream().filter(row -> {
            Object v = row.get(w.getField());
            if (v == null) {
                return false;
            }
            String sv = v.toString();
            return (w.getStart() == null || sv.compareTo(w.getStart()) >= 0)
                    && (w.getEnd() == null || sv.compareTo(w.getEnd()) <= 0);
        }).collect(Collectors.toList());
    }
    private List<Map<String, Object>> aggregateInMemory(List<Map<String, Object>> rows, QueryRequest req) {
        String groupBy = (req.getGroups() != null && !req.getGroups().isEmpty())
                ? req.getGroups().get(0).getField() : null;
        Map<String, List<Map<String, Object>>> groups;
        if (groupBy != null) {
            groups = rows.stream().collect(Collectors.groupingBy(
                    r -> String.valueOf(r.getOrDefault(groupBy, "")),
                    LinkedHashMap::new, Collectors.toList()));
        } else {
            groups = new LinkedHashMap<>();
            groups.put("_all", rows);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (var entry : groups.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            if (groupBy != null) {
                row.put(groupBy, entry.getKey());
            }
            for (AggregateSpec m : req.getMetrics()) {
                String alias = aggAlias(m.getAlias(), m.getFunction(), m.getField());
                row.put(alias, calcAgg(entry.getValue(), m.getFunction(), m.getField()));
            }
            result.add(row);
        }
        return result;
    }
    private void sortInMemory(List<Map<String, Object>> rows, List<OrderBySpec> orders) {
        rows.sort((a, b) -> compareRows(a, b, orders)); // by [GLM] CHB S3776 比较器提取
    }
    /** 内存排序比较器：逐排序键比较 // by [GLM] CHB S3776 单键比较提取 */
    private int compareRows(Map<String, Object> a, Map<String, Object> b, List<OrderBySpec> orders) {
        for (OrderBySpec o : orders) {
            int cmp = compareByField(a.get(o.getField()), b.get(o.getField()),
                    "desc".equalsIgnoreCase(o.getDirection()));
            if (cmp != 0) {
                return cmp;
            }
        }
        return 0;
    }
    /** 单键比较：null 处理 + 字符串序，desc 反转方向 */
    private int compareByField(Object va, Object vb, boolean desc) {
        if (va == null && vb == null) {
            return 0;
        }
        if (va == null) {
            return desc ? 1 : -1;
        }
        if (vb == null) {
            return desc ? -1 : 1;
        }
        int cmp = va.toString().compareTo(vb.toString());
        return desc ? -cmp : cmp;
    }
    private Object calcAgg(List<Map<String, Object>> rows, String function, String field) {
        return switch (function.toUpperCase()) {
            case "COUNT" -> (long) rows.size();
            case "SUM" -> rows.stream().map(r -> r.get(field)).filter(Number.class::isInstance)
                    .mapToDouble(v -> ((Number) v).doubleValue()).sum();
            case "AVG" -> rows.stream().map(r -> r.get(field)).filter(Number.class::isInstance)
                    .mapToDouble(v -> ((Number) v).doubleValue()).average().orElse(0);
            case "MAX" -> rows.stream().map(r -> r.get(field)).filter(Number.class::isInstance)
                    .mapToDouble(v -> ((Number) v).doubleValue()).max().orElse(0);
            case "MIN" -> rows.stream().map(r -> r.get(field)).filter(Number.class::isInstance)
                    .mapToDouble(v -> ((Number) v).doubleValue()).min().orElse(0);
            default -> 0L;
        };
    }
    // ── Profiling 辅助 ──────────────────────────
    private List<String> resolveProfileFields(DatasetCtx ctx, QueryRequest req) {
        if (req.getFields() != null && !req.getFields().isEmpty()) {
            return req.getFields().stream().map(FieldSpec::getName).collect(Collectors.toList());
        }
        return ctx.fields.stream()
                .map(DwDatasetField::getName)
                .filter(n -> n != null && !n.isBlank())
                .collect(Collectors.toList());
    }
    // ── 列工具 ─────────────────────────────────
    /** 聚合列别名：显式 alias 优先，否则 函数_字段（字段为空用 all）（ // by [GLM] CHB S3358 提取嵌套三元） */
    private static String aggAlias(String explicitAlias, String function, String field) {
        if (explicitAlias != null) {
            return explicitAlias;
        }
        return function.toLowerCase() + "_" + (field != null ? field : "all");
    }
    /** 抽样查询判定：sample.size > 0 即抽样模式（与 appendPaging 分支同口径） */
    private boolean isSampleQuery(QueryRequest req) {
        return req.getSample() != null && req.getSample().getSize() != null && req.getSample().getSize() > 0;
    }
    private String quoteCol(String col) {
        if (col == null || !col.matches(COLUMN_NAME_REGEX)) {
            throw new BusinessException("非法列名: " + col);
        }
        return "`" + col + "`";
    }
    private String requireField(String field, String func) {
        if (field == null || field.isBlank()) {
            throw new BusinessException(func + " 函数必须指定 field");
        }
        return field;
    }
    private String escape(String str) {
        if (str == null) {
            return "";
        }
        return str.replace("\\", "\\\\").replace("'", "''");
    }
    private boolean isNumeric(String str) {
        // 收紧为严格十进制字面量：Double.parseDouble 曾放行 NaN/Infinity/1e5/1d 等非 SQL 数值形态
        if (str == null || str.isBlank()) {
            return false;
        }
        return str.matches("-?\\d+(\\.\\d+)?");
    }
    private boolean isNumericType(Integer deType) {
        return deType != null && (deType == 2 || deType == 3);
    }
    private DwDatasetField findField(DatasetCtx ctx, String name) {
        return ctx.fields.stream().filter(f -> name.equals(f.getName())).findFirst().orElse(null);
    }
    private Long toLong(Object v) {
        if (v instanceof Number n) {
            return n.longValue();
        }
        return 0L;
    }

    private static Long resolveAuthenticatedUserId() {
        var attrs = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        if (attrs instanceof org.springframework.web.context.request.ServletRequestAttributes sra) {
            return com.aidemo.api.warehouse.semantic.metadata.service.SemanticAccessGuard
                    .resolveAuthenticatedUserId(sra.getRequest());
        }
        return null;
    }
}
