// by [GLM] CHB - Sonar 残项：S3776 明细/API/Doris 轴/条件按块提取，S107 明细查询参数打包 record，S135 循环单 continue 化，S1192 常量复用
// by [GLM] CHB - Sonar S3923：toSqlLiteral 三元两分支同值，直取 asText()
// by [GLM] CHB
package com.aidemo.api.warehouse.service.impl;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.entity.DwDatasource;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.provider.ApiProvider;
import com.aidemo.api.warehouse.provider.BiProvider;
import com.aidemo.api.warehouse.provider.DorisProvider;
import com.aidemo.api.warehouse.provider.FieldInfo;
import com.aidemo.api.warehouse.provider.ProviderFactory;
import com.aidemo.api.warehouse.provider.QueryResult;
import com.aidemo.api.warehouse.service.ChartDataService;
import com.aidemo.api.warehouse.vo.ChartDataRequest;
import com.aidemo.api.warehouse.vo.ChartDataVO;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
@Slf4j
@Service
@RequiredArgsConstructor
public class ChartDataServiceImpl implements ChartDataService {
    private static final String FIELD_ORIGIN_NAME = "originName";
    private static final String FIELD_PARAMS = "params";
    private static final String FIELD_FIELD = "field";
    private static final String SQL_AS_EXPR = ") AS ";
    private static final String SQL_AND = " AND ";
    private static final String SQL_LIMIT = " LIMIT ";
    private static final String SQL_OFFSET = " OFFSET ";
    private static final String SQL_WHERE = " WHERE ";
    private static final String SQL_ORDER_BY = " ORDER BY ";
    private static final String SQL_SELECT_PREFIX = "SELECT ";
    private static final String SQL_COUNT_PREFIX = "COUNT(";
    private static final String TYPE_TABLE_NORMAL = "table-normal";
    private static final String SQL_SELECT_STAR_FROM = "SELECT * FROM (";
    /** S1192：比较运算符 → SQL 片段（执行路径参数绑定用） // by [GLM] CHB */
    private static final Map<String, String> COMPARISON_SQL = Map.of(
            "=", " = ?",
            "!=", " != ?",
            ">", " > ?",
            "<", " < ?",
            ">=", " >= ?",
            "<=", " <= ?");
    // by [GLM] ZR（SQL 参数注入器）
    private final SqlParamInjector sqlParamInjector;
    private final DwDatasetTableMapper tableMapper;
    private final DwDatasourceMapper datasourceMapper;
    private final DwDatasetFieldMapper fieldMapper;
    private final ProviderFactory providerFactory;
    private final ObjectMapper objectMapper;
    private final BiSqlValidator biSqlValidator;
    private final DorisConfig dorisConfig;
    /** Doris 连接参数（从 dorisConfig 提取） */
    private String dorisHost = "doris-fe";
    private int dorisPort = 9030;
    private String dorisUsername = "root";
    private String dorisPassword = "";
    @jakarta.annotation.PostConstruct
    private void initDorisParams() {
        String url = dorisConfig.getJdbcUrl();
        // 从 jdbc:mysql://doris-fe:9030/doris_dw 解析 host 和 port
        if (url != null && url.contains("://")) {
            String hostPort = url.substring(url.indexOf("://") + 3);
            if (hostPort.contains("/")) {
                hostPort = hostPort.substring(0, hostPort.indexOf("/"));
            }
            if (hostPort.contains(":")) {
                dorisHost = hostPort.split(":")[0];
                dorisPort = Integer.parseInt(hostPort.split(":")[1]);
            } else {
                dorisHost = hostPort;
            }
        }
        dorisUsername = dorisConfig.getUsername();
        dorisPassword = dorisConfig.getPassword();
    }
    /**
     * 图表数据查询 — 根据图表配置查询数据（支持 db/sql/api 三种数据集类型）
     *
     * @param request 图表数据请求
     * @return 图表数据结果
     */
    @Override
    public ChartDataVO getChartData(ChartDataRequest request) {
        return getChartData(request, null);
    }
    /** 带用户上下文的图表查询（SQL 参数系统注入需要） // by [GLM] ZR */
    public ChartDataVO getChartData(ChartDataRequest request, Long userId) {
        return getChartData(request, userId, request.getUserContext());
    }
    public ChartDataVO getChartData(ChartDataRequest request, Long userId, com.aidemo.api.warehouse.vo.DatasetUserContext suppliedContext) {
        SqlParamInjector.UserContext effectiveContext = resolveEffectiveContext(suppliedContext, userId);
        log.info("[getChartData] 图表数据查询: tableId={}, chartType={}", request.getTableId(), request.getType());
        // 1. 获取数据集表信息
        DwDatasetTable table = tableMapper.selectById(request.getTableId());
        if (table == null) {
            throw new BusinessException("数据集不存在");
        }
        // 2. 获取数据源信息
        DwDatasource datasource = datasourceMapper.selectById(table.getDatasourceId());
        if (datasource == null) {
            throw new BusinessException("数据源不存在");
        }
        // 3. 根据类型构建并执行查询
        String type = table.getType();
        String info = table.getInfo();
        // 解析字段信息（ // by [GLM] CHB S3776 提取 buildFieldInfos）
        List<DwDatasetField> allFields = fieldMapper.selectByTableId(table.getId());
        List<FieldInfo> fieldInfos = buildFieldInfos(allFields);
        // 计算/引用字段查询别名 c_{id} → 前端请求使用的字段名（计算字段=表达式文本），结果组装时回映射
        Map<String, String> calcAliasToName = buildCalcAliasMap(fieldInfos);
        // Doris 路由：如果数据集已同步到 Doris，优先走 Doris OLAP 引擎（ // by [GLM] CHB S3776 提取 tryDorisRoute）
        QueryResult dorisRouted = tryDorisRoute(table, request, fieldInfos, effectiveContext, calcAliasToName, allFields);
        if (dorisRouted != null) {
            ChartDataVO vo = ChartDataVO.fromQueryResult(dorisRouted);
            log.info("[getChartData] Doris 图表查询完成, tableId={}, 返回行数={}",
                    request.getTableId(), vo.getRows() != null ? vo.getRows().size() : 0);
            return vo;
        }
        QueryResult result;
        switch (type) {
            case "db":
                result = buildAndExecuteDbChartQuery(datasource, info, request, fieldInfos, effectiveContext);
                break;
            case "sql":
                result = buildAndExecuteSqlChartQuery(datasource, info, request, fieldInfos, effectiveContext);
                break;
            case "api":
                result = buildAndExecuteApiChartQuery(datasource, info, request, fieldInfos);
                break;
            default:
                throw new BusinessException("不支持的数据集类型：" + type);
        }
        // by [GLM] ZR（问题49：计算/引用字段查询列 c_{id} 回映射为前端请求的字段名，前端契约零改动）
        remapCalcFieldAliases(result, calcAliasToName);
        applyDisplayLabels(result, request, allFields);
        ChartDataVO vo = ChartDataVO.fromQueryResult(result);
        log.info("[getChartData] 图表查询完成, tableId={}, 返回行数={}", request.getTableId(),
                vo.getRows() != null ? vo.getRows().size() : 0);
        return vo;
    }
    /** 注入上下文：调用方显式携带优先，否则回退按 X-User-Id 解析（ // by [GLM] CHB S3776 提取） */
    private SqlParamInjector.UserContext resolveEffectiveContext(com.aidemo.api.warehouse.vo.DatasetUserContext suppliedContext, Long userId) {
        return suppliedContext == null
                ? sqlParamInjector.loadUser(userId)
                : new SqlParamInjector.UserContext(suppliedContext.getUserId(), suppliedContext.getUsername(), suppliedContext.getRealName(), suppliedContext.getDeptId(), suppliedContext.getDeptIds());
    }
    /** 数据集字段 → Provider 查询字段视图（补 extField/fieldId/expression 扩展元数据） */
    private List<FieldInfo> buildFieldInfos(List<DwDatasetField> allFields) {
        // by [GLM] ZR（问题49：FieldInfo 补数据集扩展字段元数据 extField/fieldId/expression——
        //计算字段(extField=1)的 origin_name 是表达式文本而非物理列，原实现把它当物理列名拼进 SQL 导致图表查询必败）
        List<FieldInfo> fieldInfos = new ArrayList<>(allFields.size());
        for (DwDatasetField f : allFields) {
            FieldInfo fi = new FieldInfo(
                    f.getOriginName() != null && !f.getOriginName().isBlank() ? f.getOriginName() : f.getName(),
                    f.getType(), f.getName(), f.getColumnIndex());
            fi.setExtField(f.getExtField());
            fi.setFieldId(f.getId());
            if (f.getExtField() != null && f.getExtField() == 1) {
                fi.setExpression(f.getOriginName());
            }
            fieldInfos.add(fi);
        }
        return fieldInfos;
    }
    /** Doris 优先路由：已同步数据集走 OLAP 引擎；成功即回映射/回填后返回 VO 结果，失败回退原始数据源（ // by [GLM] CHB S3776 整块提取） */
    private QueryResult tryDorisRoute(DwDatasetTable table, ChartDataRequest request, List<FieldInfo> fieldInfos,
                                      SqlParamInjector.UserContext effectiveContext, Map<String, String> calcAliasToName,
                                      List<DwDatasetField> allFields) {
        if (table.getDorisSync() == null || table.getDorisSync() != 1
                || table.getDorisTable() == null || table.getDorisTable().isEmpty()) {
            return null;
        }
        log.info("[getChartData] 路由到 Doris 引擎, dorisTable={}", table.getDorisTable());
        QueryResult dorisResult = executeDorisChartQuery(table, request, fieldInfos, effectiveContext);
        if (dorisResult == null) {
            log.warn("[getChartData] Doris 查询失败，回退到原始数据源");
            return null;
        }
        // by [GLM] ZR（问题49：计算/引用字段查询列 c_{id} 回映射为前端请求的字段名，前端契约零改动）
        remapCalcFieldAliases(dorisResult, calcAliasToName);
        applyDisplayLabels(dorisResult, request, allFields);
        return dorisResult;
    }
    /**
     * 为查询结果字段回填中文显示名（label）：维度列按 origin_name 匹配数据集字段，
     * 度量列（f{i} 别名）按 yAxis 配置顺序映射回数据集字段。
     * label 仅用于前端展示，数据行仍以原始列名/别名为键。
     */
    private void applyDisplayLabels(QueryResult result, ChartDataRequest request, List<DwDatasetField> allFields) {
        if (result == null || result.getFields() == null || result.getFields().isEmpty()) {
            return;
        }
        Map<String, String> labelByOrigin = buildLabelByOrigin(allFields);
        Map<String, String> labelByAlias = buildLabelByAlias(request, labelByOrigin);
        for (FieldInfo field : result.getFields()) {
            String label = labelByOrigin.getOrDefault(field.getName(), labelByAlias.get(field.getName()));
            if (label != null && !label.isBlank()) {
                field.setComment(label);
            }
        }
    }
    /** S1541 拆分辅助：按 origin_name 收集数据集字段显示名。 // by [GLM] CHB */
    private Map<String, String> buildLabelByOrigin(List<DwDatasetField> allFields) {
        Map<String, String> labelByOrigin = new LinkedHashMap<>();
        for (DwDatasetField f : allFields) {
            if (f.getOriginName() != null && !f.getOriginName().isBlank() && f.getName() != null) {
                labelByOrigin.put(f.getOriginName(), f.getName());
            }
        }
        return labelByOrigin;
    }
    /** S1541 拆分辅助：按 yAxis 配置顺序构建 f{i} 别名 → 显示名映射。 // by [GLM] CHB */
    private Map<String, String> buildLabelByAlias(ChartDataRequest request, Map<String, String> labelByOrigin) {
        Map<String, String> labelByAlias = new LinkedHashMap<>();
        try {
            JSONArray yAxis = JSON.parseArray(toAxisJson(request.getYAxis()));
            for (int i = 0; i < yAxis.size(); i++) {
                JSONObject item = yAxis.getJSONObject(i);
                String origin = getStringValue(item, FIELD_ORIGIN_NAME);
                String label = labelByOrigin.getOrDefault(origin, getStringValueOrDefault(item, "name", origin));
                labelByAlias.put("f" + i, label);
            }
        } catch (Exception e) {
            log.warn("[applyDisplayLabels] 解析 yAxis 配置失败, 忽略度量显示名: {}", e.getMessage());
        }
        return labelByAlias;
    }
    /**
     * 数据库类型图表查询（SELECT * FROM table WHERE ... GROUP BY ... Aggregation(yAxis)）
     */
    private QueryResult buildAndExecuteDbChartQuery(DwDatasource datasource, String info,
                                                     ChartDataRequest request, List<FieldInfo> allFields, SqlParamInjector.UserContext effectiveContext) {
        try {
            JsonNode infoNode = objectMapper.readTree(info);
            String tableName = infoNode.has("table") ? infoNode.get("table").asText() : null;
            if (tableName == null || tableName.isBlank()) {
                throw new BusinessException("数据集信息无效，未指定表名");
            }
            BiProvider provider = providerFactory.getProvider(datasource.getType());
            String config = injectDatasourceId(datasource.getConfiguration(), datasource.getId());
            // 解析 xAxis 和 yAxis 配置
            String xAxisJson = toAxisJson(request.getXAxis());
            String yAxisJson = toAxisJson(request.getYAxis());
            JSONArray xAxis = JSON.parseArray(xAxisJson);
            JSONArray yAxis = JSON.parseArray(yAxisJson);
            // 字段查询和过滤均通过数据集原始字段名匹配，显示名仅作为兼容别名。
            Map<String, FieldInfo> fieldMap = buildFieldMap(allFields);
            // by [GLM] ZR（问题49：字段 ID 索引——计算/引用字段解引用用）
            Map<Long, FieldInfo> byId = indexFieldsById(allFields);
            // 构建聚合函数列表：AVG(SUM(COUNT(...)))（ // by [GLM] CHB S3776 提取 buildAggExprs）
            List<String> aggExprs = buildAggExprs(yAxis, fieldMap, byId);
            // 构建 GROUP BY 字段（xAxis）// by [GLM] CHB S3776 提取 buildDimensionCols
            AxisCols axisCols = buildDimensionCols(xAxis, fieldMap, byId);
            List<String> groupByFields = axisCols.groupByFields();
            List<String> selectAxisCols = axisCols.selectAxisCols();
            // 构建 WHERE 条件（自定义过滤器）
            WhereClause whereClause = buildWhereClause(request.getCustomFilter(), fieldMap, false);
            // 表数据集参数条件注入（飞书 5.3 延伸） // by [GLM] ZR
            JsonNode dbParamsNode = infoNode.has(FIELD_PARAMS) ? infoNode.get(FIELD_PARAMS) : null;
            whereClause = mergeParamConditions(whereClause, dbParamsNode == null ? null : dbParamsNode.toString(),
                    request.getParams(), effectiveContext, fieldMap.keySet(), datasource.getType());
            // 构建 LIMIT（可选 OFFSET 分页：概览组件为避免大响应按页循环拉全量）
            // by [GLM] CHB
            int limit = request.getResultCount() != null ? request.getResultCount() : 1000;
            String limitClause = buildLimitClause(request);
            // by [GLM] ZR（明细表：列字段=投影列清单且不聚合；原逻辑把列字段误作 GROUP BY 去重明细）
            QueryResult detail = queryTableNormalDetail(new DetailQuery(request, xAxis, tableName, fieldMap, byId,
                    whereClause, limitClause, limit, provider, config));
            if (detail != null) {
                return detail;
            }
            // 构建最终 SQL（ // by [GLM] CHB S3776 提取 buildAggregateSql）
            String finalSql = buildAggregateSql(tableName, selectAxisCols, groupByFields, aggExprs,
                    whereClause, request, limitClause);
            log.debug("生成 SQL: {}", truncate(finalSql, 200));
            // SQL 校验 + 执行
            biSqlValidator.validate(finalSql);
            return provider.executeQuery(config, finalSql,
                    whereClause == null ? List.of() : whereClause.args(), limit);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("图表查询失败", e);
            throw new BusinessException("图表查询失败：" + e.getMessage());
        }
    }
    /** 维度列构建结果：GROUP BY 列 + SELECT 投影列 */
    private record AxisCols(List<String> groupByFields, List<String> selectAxisCols) {}
    /** 构建聚合表达式列表：yAxis 逐项 AGG(...) AS f{i}；计算/引用字段内联展开 // by [GLM] CHB S3776 整块搬移 */
    private List<String> buildAggExprs(JSONArray yAxis, Map<String, FieldInfo> fieldMap, Map<Long, FieldInfo> byId) {
        List<String> aggExprs = new ArrayList<>();
        for (int i = 0; i < yAxis.size(); i++) {
            JSONObject item = yAxis.getJSONObject(i);
            String fieldOriginName = getStringValue(item, FIELD_ORIGIN_NAME);
            // 前端使用 "agg" 键，兼容 "aggregation"
            String aggregation = getStringValueOrDefault(item, "agg",
                    getStringValueOrDefault(item, "aggregation", "auto"));
            // 历史上 alias 优先取 "alias"/"name"，后统一改为 f{i} 固定别名（ // by [GLM] CHB S1854 去无用赋值）
            String alias = "f" + i;
            FieldInfo fi = fieldMap.get(fieldOriginName);
            if (fi == null) {
                log.warn("字段未找到：{}", fieldOriginName);
                continue;
            }
            // by [GLM] ZR（问题49：度量为计算/引用字段时聚合内层改为内联展开 AGG((表达式))，
            //原实现把表达式文本当物理列名拼 SUM(表达式原文)，含函数/空格/逗号即生成非法或语义错误的 SQL；普通字段不变）
            String sqlFunc = isCalcLikeField(fi)
                    ? mapAggregationToSql(aggregation, "(" + resolveSelectExpr(fi, byId, 0) + ")")
                    : mapAggregationToSql(aggregation, fi.getName());
            String expr = sqlFunc.isEmpty() ? fi.getName() : sqlFunc;
            aggExprs.add(expr + " AS " + alias);
        }
        return aggExprs;
    }
    /** 构建维度列：xAxis 逐项；计算/引用字段 SELECT (表达式) AS `c_{id}`、GROUP BY 引用别名 */
    private AxisCols buildDimensionCols(JSONArray xAxis, Map<String, FieldInfo> fieldMap, Map<Long, FieldInfo> byId) {
        // by [GLM] ZR（问题49：维度为计算/引用字段时 SELECT 输出 (表达式) AS `c_{id}`、
        //GROUP BY 引用别名 c_{id}（MySQL/PG/Doris 均支持按别名分组）；普通字段保持裸列名原行为不变）
        List<String> groupByFields = new ArrayList<>();
        List<String> selectAxisCols = new ArrayList<>();
        for (int i = 0; i < xAxis.size(); i++) {
            JSONObject item = xAxis.getJSONObject(i);
            String fieldOriginName = getStringValue(item, FIELD_ORIGIN_NAME);
            FieldInfo fi = fieldMap.get(fieldOriginName);
            if (fi == null) {
                continue;
            }
            if (isCalcLikeField(fi) && fi.getFieldId() != null) {
                String calcAlias = "`c_" + fi.getFieldId() + "`";
                if (!groupByFields.contains(calcAlias)) {
                    selectAxisCols.add("(" + resolveSelectExpr(fi, byId, 0) + SQL_AS_EXPR + calcAlias);
                    groupByFields.add(calcAlias);
                }
            } else {
                if (!groupByFields.contains(fi.getName())) {
                    selectAxisCols.add(fi.getName());
                    groupByFields.add(fi.getName());
                }
            }
        }
        return new AxisCols(groupByFields, selectAxisCols);
    }
    /** 表数据集参数条件并入 WHERE（空条件原样返回） */
    private WhereClause mergeParamConditions(WhereClause whereClause, String dbParamsJson,
                                             java.util.Map<String, String> runtimeParams,
                                             SqlParamInjector.UserContext effectiveContext,
                                             java.util.Set<String> allowedCols, String datasourceType) {
        String paramConditions = sqlParamInjector.buildDbConditions(
                dbParamsJson, runtimeParams, effectiveContext, allowedCols, "`", datasourceType);
        if (paramConditions == null || paramConditions.isBlank()) {
            return whereClause;
        }
        return whereClause == null || whereClause.isEmpty()
                ? new WhereClause(paramConditions, List.of())
                : new WhereClause(whereClause.sql() + SQL_AND + paramConditions, whereClause.args());
    }
    /** 构建 LIMIT（可选 OFFSET 分页：概览组件为避免大响应按页循环拉全量） */
    private static String buildLimitClause(ChartDataRequest request) {
        int limit = request.getResultCount() != null ? request.getResultCount() : 1000;
        return SQL_LIMIT + limit
                + (request.getOffset() != null && request.getOffset() > 0 ? SQL_OFFSET + request.getOffset() : "");
    }
    /** 明细表查询上下文：投影列 + WHERE + 分页 + Provider 执行参数（S107 参数打包，调用点同步组装） */
    private record DetailQuery(ChartDataRequest request, JSONArray tableCols, String tableName,
                               Map<String, FieldInfo> fieldMap, Map<Long, FieldInfo> byId,
                               WhereClause whereClause, String limitClause, int limit,
                               BiProvider provider, String config) {}
    /** 明细表（table-normal）查询：列字段=投影列清单且不聚合；非明细或无投影列返回 null 走聚合路径（ // by [GLM] CHB S3776/S107 整块搬移+参数打包） */
    private QueryResult queryTableNormalDetail(DetailQuery q) {
        if (!TYPE_TABLE_NORMAL.equals(q.request().getType())) {
            return null;
        }
        List<String> colNames = buildDetailProjectionCols(q.tableCols(), q.fieldMap(), q.byId());
        if (colNames.isEmpty()) {
            return null;
        }
        String detailSql = SQL_SELECT_PREFIX + String.join(", ", colNames) + " FROM `" + q.tableName() + "`";
        if (q.whereClause() != null && !q.whereClause().isEmpty()) {
            detailSql += SQL_WHERE + q.whereClause().sql();
        }
        // by [GLM] CHB（OFFSET 分页必须配确定性排序且从第 1 页起生效，
        // 否则 Doris/并行扫描页间顺序漂移导致跨页重复丢行——offset=0 不排序会让首页与后续页错位）
        if (q.request().getOffset() != null) {
            detailSql += SQL_ORDER_BY + pageOrderOrdinals(colNames.size());
        }
        detailSql += q.limitClause();
        biSqlValidator.validate(detailSql);
        QueryResult detail = q.provider().executeQuery(q.config(), detailSql,
                q.whereClause() == null ? List.of() : q.whereClause().args(), q.limit());
        // by [GLM] CHB - 明细表真实总数：与明细同 WHERE 的 COUNT(*)，翻页请求不重复计数（分页 offset>0 只取行）
        if (q.request().getOffset() == null || q.request().getOffset() == 0) {
            applyRealTotal(q.provider(), q.config(), "`" + q.tableName() + "`", q.whereClause(), detail);
        }
        return detail;
    }
    // by [GLM] ZR（问题49：明细投影列——计算/引用字段按 (表达式) AS `c_{id}` 展开，
    //原实现把表达式整体反引号包裹（`a+b`）生成不存在的物理列导致查询必败；普通字段不变）
    /** 明细/SQL 投影列清单（去重保序）：originName 命中字段白名单，计算/引用字段展开表达式（表格/投影共用） */
    private List<String> buildDetailProjectionCols(JSONArray cols, Map<String, FieldInfo> fieldMap,
                                                   Map<Long, FieldInfo> byId) {
        List<String> colNames = new ArrayList<>();
        for (int i = 0; i < cols.size(); i++) {
            String origin = cols.getJSONObject(i).getString(FIELD_ORIGIN_NAME);
            FieldInfo fi = origin == null ? null : fieldMap.get(origin);
            if (fi == null) {
                continue;
            }
            if (isCalcLikeField(fi) && fi.getFieldId() != null) {
                String calcAlias = "`c_" + fi.getFieldId() + "`";
                if (colNames.stream().noneMatch(c -> c.contains(calcAlias))) {
                    colNames.add("(" + resolveSelectExpr(fi, byId, 0) + SQL_AS_EXPR + calcAlias);
                }
            } else {
                if (colNames.stream().noneMatch(c -> c.contains("`" + fi.getName() + "`"))) {
                    colNames.add("`" + fi.getName() + "`");
                }
            }
        }
        return colNames;
    }
    /** 构建聚合 SQL：维度/度量投影 + WHERE + GROUP BY + OFFSET 确定性排序（ // by [GLM] CHB S3776 整块搬移） */
    private String buildAggregateSql(String tableName, List<String> selectAxisCols, List<String> groupByFields,
                                     List<String> aggExprs, WhereClause whereClause, ChartDataRequest request,
                                     String limitClause) {
        StringBuilder sql = new StringBuilder(SQL_SELECT_PREFIX);
        appendAxisProjection(sql, selectAxisCols, groupByFields, aggExprs);
        appendStarIfEmpty(sql, groupByFields, aggExprs);
        sql.append(" FROM ").append(tableName);
        if (whereClause != null && !whereClause.isEmpty()) {
            sql.append(SQL_WHERE).append(whereClause.sql());
        }
        if (!groupByFields.isEmpty()) {
            sql.append(" GROUP BY ").append(String.join(", ", groupByFields));
        }
        appendOffsetOrdering(sql, request, groupByFields.size() + aggExprs.size(), !groupByFields.isEmpty());
        sql.append(limitClause);
        return sql.toString();
    }
    /** S1541 拆分辅助：SELECT 维度列与聚合表达式投影（原 ZR 问题49 注释语义保留）。 // by [GLM] CHB */
    private static void appendAxisProjection(StringBuilder sql, List<String> selectAxisCols, List<String> groupByFields,
                                             List<String> aggExprs) {
        if (!selectAxisCols.isEmpty()) {
            sql.append(String.join(", ", selectAxisCols));
        } else {
            if (!groupByFields.isEmpty()) {
                sql.append(String.join(", ", groupByFields));
            }
        }
        if (!aggExprs.isEmpty()) {
            if (!groupByFields.isEmpty()) {
                sql.append(", ");
            }
            sql.append(String.join(", ", aggExprs));
        }
    }
    /** S1541 拆分辅助：无维度无聚合时投影 *。 // by [GLM] CHB */
    private static void appendStarIfEmpty(StringBuilder sql, List<String> groupByFields, List<String> aggExprs) {
        if (groupByFields.isEmpty() && aggExprs.isEmpty()) {
            sql.append("*");
        }
    }
    /** S1541 拆分辅助：OFFSET 分页配确定性排序，SELECT * 时按首列兜底。 // by [GLM] CHB */
    private static void appendOffsetOrdering(StringBuilder sql, ChartDataRequest request, int projectionCols,
                                             boolean hasGroupBy) {
        if (request.getOffset() != null && hasGroupBy) {
            sql.append(SQL_ORDER_BY).append(pageOrderOrdinals(projectionCols));
        } else {
            if (request.getOffset() != null) {
                sql.append(" ORDER BY 1");
            }
        }
    }
    // by [GLM] CHB
    /** OFFSET 分页的确定性排序：按投影列序号 ORDER BY 1,2,...,N（全列排序消除并行扫描顺序漂移） */
    private static String pageOrderOrdinals(int colCount) {
        if (colCount <= 0) {
            return "1";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= colCount; i++) {
            if (i > 1) {
                sb.append(", ");
            }
            sb.append(i);
        }
        return sb.toString();
    }
    /**
     * SQL 类型图表查询（直接执行用户自定义 SQL）
     */
    private QueryResult buildAndExecuteSqlChartQuery(DwDatasource datasource, String info,
                                                      ChartDataRequest request, List<FieldInfo> allFields, SqlParamInjector.UserContext effectiveContext) {
        try {
            JsonNode infoNode = objectMapper.readTree(info);
            String customSql = infoNode.has("sql") ? infoNode.get("sql").asText() : null;
            if (customSql == null || customSql.isBlank()) {
                throw new BusinessException("SQL 类型数据集缺少 SQL 定义");
            }
            BiProvider provider = providerFactory.getProvider(datasource.getType());
            String config = injectDatasourceId(datasource.getConfiguration(), datasource.getId());
            // SQL 参数编译为绑定（${name} → ?，飞书 5.4） // by [GLM] ZR
            // by [GLM] CHB 等保：字面量拼接改参数绑定（P0-07）
            JsonNode paramsNode = infoNode.has(FIELD_PARAMS) ? infoNode.get(FIELD_PARAMS) : null;
            SqlParamInjector.InjectedSql injected = sqlParamInjector.inject(customSql,
                    paramsNode == null ? null : paramsNode.toString(),
                    request.getParams(), effectiveContext);
            // 执行 SQL 用 ? 占位；校验 SQL 走同一套外层包装，占位符还原为类型哑值（? 不是合法 SQL）
            ChartSql exec = buildChartSql(injected.sql(), request, allFields, false);
            biSqlValidator.validate(buildChartSql(injected.validationSql(), request, allFields, true).sql());
            String finalSql = exec.sql();
            log.debug("预 processed SQL: {}", truncate(finalSql, 200));
            int limit = request.getResultCount() != null ? request.getResultCount() : 1000;
            // 参数顺序：内层用户 SQL 的 ${} 参数在前，外层 customFilter 的 ? 在后，与 SQL 中占位符顺序一致
            List<Object> execArgs = new ArrayList<>(injected.args());
            execArgs.addAll(exec.args());
            QueryResult result = provider.executeQuery(config, finalSql, execArgs, limit);
            // by [GLM] CHB - SQL 数据集明细表真实总数：customFilter 同口径 COUNT 包装（首页才计数，翻页不重复）
            if (TYPE_TABLE_NORMAL.equals(request.getType()) && (request.getOffset() == null || request.getOffset() == 0)) {
                applyRealTotalSql(provider, config, injected, request, allFields, result);
            }
            return result;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("SQL 图表查询失败", e);
            throw new BusinessException("SQL 图表查询失败：" + e.getMessage());
        }
    }
    /**
     * SQL 图表外层包装：字段插值 + 明细表投影 + 分页（顺序即外层嵌套顺序）
     *
     * <p>执行 SQL 与校验 SQL 走同一套包装：参数以 ? 原位占位，外层只做首尾包裹，args 顺序始终有效。
     */
    // by [GLM] CHB 等保：参数绑定后执行/校验共用同一包装逻辑
    private ChartSql buildChartSql(String coreSql, ChartDataRequest request, List<FieldInfo> allFields,
                                   boolean forValidation) {
        // 【等保2.0 B3-7】customFilter 的值走参数绑定；校验路径必须内联哑值，
        // 否则带 ? 的 SQL 无法通过解析器校验
        String finalSql = coreSql == null ? "" : coreSql.trim().replaceFirst(";\\s*$", "");
        List<Object> args = new ArrayList<>();
        WhereClause filter = buildWhereClause(request.getCustomFilter(), buildFieldMap(allFields), forValidation);
        if (filter != null && !filter.isEmpty()) {
            finalSql = SQL_SELECT_STAR_FROM + finalSql + ") AS _chart_source WHERE " + filter.sql();
            args.addAll(filter.args());
        }
        // by [GLM] ZR（明细表列字段生效：SQL 类型包外层 SELECT 投影，列名以数据集字段白名单校验防注入）
        // by [GLM] ZR 投影仅限明细表 table-normal：折线/柱状等聚合图 x_axis 只是分组维度，
        // 无差别投影会把用户 SQL 返回的 y 轴度量列整个切掉（折线图 5「数据查询后图表不显示」回归根因），聚合型图表须放行全部列
        String xAxisJsonForProjection = toAxisJson(request.getXAxis());
        JSONArray projectionCols = JSON.parseArray(xAxisJsonForProjection);
        int projectionColCount = 0;
        boolean detailTable = TYPE_TABLE_NORMAL.equalsIgnoreCase(request.getType());
        if (detailTable && !projectionCols.isEmpty()) {
            ProjectionApplied proj = applyDetailProjection(finalSql, projectionCols, allFields);
            if (proj != null) {
                finalSql = proj.sql();
                projectionColCount = proj.columnCount();
            }
        }
        int limit = request.getResultCount() != null ? request.getResultCount() : 1000;
        // by [GLM] CHB（SQL 类型分页：OFFSET+确定性排序必须落最外层且从第 1 页起生效；
        // 无投影外层时再包一层 SELECT，避免用户 SQL 自带 LIMIT 导致语法冲突）
        finalSql = applyChartPaging(finalSql, request, projectionColCount, limit);
        return new ChartSql(finalSql, args);
    }
    /** 投影结果：包装后 SQL 与投影列数 */
    private record ProjectionApplied(String sql, int columnCount) {}
    /** SQL 类型明细投影：xAxis 列字段白名单包装 SELECT 投影；无有效投影列返回 null（ // by [GLM] CHB S3776 整块搬移） */
    private ProjectionApplied applyDetailProjection(String finalSql, JSONArray projectionCols, List<FieldInfo> allFields) {
        Map<String, FieldInfo> projFieldMap = buildFieldMap(allFields);
        // by [GLM] ZR（问题49：字段 ID 索引——投影列计算/引用字段解引用用）
        Map<Long, FieldInfo> projById = indexFieldsById(allFields);
        List<String> projCols = buildDetailProjectionCols(projectionCols, projFieldMap, projById);
        if (projCols.isEmpty()) {
            return null;
        }
        return new ProjectionApplied(
                SQL_SELECT_PREFIX + String.join(", ", projCols) + " FROM (" + finalSql + ") AS _chart_projection",
                projCols.size());
    }
    /** SQL 类型分页：OFFSET+确定性排序落最外层；无投影外层时再包一层 SELECT（ // by [GLM] CHB S3776 整块搬移） */
    private String applyChartPaging(String finalSql, ChartDataRequest request, int projectionColCount, int limit) {
        if (request.getOffset() == null) {
            return finalSql;
        }
        boolean hasProjectionWrapper = finalSql.contains(" AS _chart_projection");
        int orderColCount = hasProjectionWrapper ? projectionColCount : 1;
        String wrapped = finalSql;
        if (!hasProjectionWrapper) {
            wrapped = SQL_SELECT_STAR_FROM + wrapped + ") AS _chart_paged";
        }
        return wrapped + SQL_ORDER_BY + pageOrderOrdinals(orderColCount)
                + SQL_LIMIT + limit
                + (request.getOffset() > 0 ? SQL_OFFSET + request.getOffset() : "");
    }
    /** 【等保2.0 B3-7】外层包装结果：SQL 与 customFilter 绑定参数 */
    private record ChartSql(String sql, List<Object> args) {
    }
    // by [GLM] CHB - 表数据集真实总数：COUNT(*) 与明细同 WHERE（含参数条件），失败保留行数口径兜底
    private void applyRealTotal(BiProvider provider, String config, String fromClause, WhereClause whereClause, QueryResult result) {
        try {
            String countSql = "SELECT COUNT(*) AS _total FROM " + fromClause
                    + (whereClause != null && !whereClause.isEmpty() ? SQL_WHERE + whereClause.sql() : "");
            biSqlValidator.validate(countSql);
            applyTotalFromCount(provider.executeQuery(config, countSql,
                    whereClause == null ? List.of() : whereClause.args(), 1), result);
        } catch (Exception e) {
            log.warn("真实总数统计失败，保留行数口径：{}", e.getMessage());
        }
    }
    // by [GLM] CHB - SQL 数据集真实总数：customFilter 同口径 WHERE 包装后 COUNT(*)，校验 SQL 走同一套包装（占位符还原哑值）
    private void applyRealTotalSql(BiProvider provider, String config, SqlParamInjector.InjectedSql injected,
                                   ChartDataRequest request, List<FieldInfo> allFields, QueryResult result) {
        try {
            ChartSql countExec = buildCountSql(injected.sql(), request, allFields, false);
            biSqlValidator.validate(buildCountSql(injected.validationSql(), request, allFields, true).sql());
            List<Object> countArgs = new ArrayList<>(injected.args());
            countArgs.addAll(countExec.args());
            applyTotalFromCount(provider.executeQuery(config, countExec.sql(), countArgs, 1), result);
        } catch (Exception e) {
            log.warn("SQL 数据集真实总数统计失败，保留行数口径：{}", e.getMessage());
        }
    }
    // by [GLM] CHB - COUNT 结果回填（取首行 _total；列名由包装 SQL 固定别名保证）
    private void applyTotalFromCount(QueryResult countRes, QueryResult result) {
        if (countRes != null && countRes.getRows() != null && !countRes.getRows().isEmpty()) {
            Object v = countRes.getRows().get(0).get("_total");
            if (v instanceof Number n) {
                result.setTotal(n.longValue());
            }
        }
    }
    // by [GLM] CHB - 真实总数外层包装：customFilter WHERE 包裹 + COUNT(*)（不投影不分页，口径与明细一致）
    private ChartSql buildCountSql(String coreSql, ChartDataRequest request, List<FieldInfo> allFields,
                                   boolean forValidation) {
        String finalSql = coreSql == null ? "" : coreSql.trim().replaceFirst(";\\s*$", "");
        List<Object> args = new ArrayList<>();
        WhereClause filter = buildWhereClause(request.getCustomFilter(), buildFieldMap(allFields), forValidation);
        if (filter != null && !filter.isEmpty()) {
            finalSql = SQL_SELECT_STAR_FROM + finalSql + ") AS _chart_source WHERE " + filter.sql();
            args.addAll(filter.args());
        }
        return new ChartSql("SELECT COUNT(*) AS _total FROM (" + finalSql + ") AS _count_t", args);
    }
    /**
     * API 类型图表查询（从 API 拉取数据后本地聚合）
     */
    private QueryResult buildAndExecuteApiChartQuery(DwDatasource datasource, String info,
                                                      ChartDataRequest request, List<FieldInfo> allFields) {
        try {
            BiProvider provider = providerFactory.getProvider(datasource.getType());
            if (!(provider instanceof ApiProvider apiProvider)) {
                throw new BusinessException("API Provider 不可用");
            }
            JsonNode infoNode = objectMapper.readTree(info);
            int apiIndex = infoNode.has("apiDefinitionIndex") ? infoNode.get("apiDefinitionIndex").asInt() : 0;
            String config = datasource.getConfiguration();
            // 从 API 拉取原始数据
            String rawData = apiProvider.fetchApiData(config, apiIndex);
            // 解析 JSON 数据为行列表
            JSONArray dataArray = parseApiDataToJsonArray(rawData, objectMapper);
            List<Map<String, Object>> rows = dataArrayToList(dataArray);
            // 本地聚合（xAxis 分组，yAxis 聚合）
            String xAxisJson = toAxisJson(request.getXAxis());
            String yAxisJson = toAxisJson(request.getYAxis());
            JSONArray xAxis = JSON.parseArray(xAxisJson);
            JSONArray yAxis = JSON.parseArray(yAxisJson);
            Map<String, FieldInfo> fieldMap = buildFieldMap(allFields);
            List<FilterCondition> filters = parseFilterConditions(request.getCustomFilter(), fieldMap);
            if (!filters.isEmpty()) {
                rows = rows.stream().filter(row -> matchesFilters(row, filters)).collect(Collectors.toList());
            }
            // 分组聚合
            Map<List<String>, List<Map<String, Object>>> groups = groupApiRows(rows, xAxis);
            // 构建最终结果行
            List<Map<String, Object>> resultRows = buildApiResultRows(groups, xAxis, yAxis);
            // 构建 QueryResult
            QueryResult result = new QueryResult();
            result.setFields(new ArrayList<>(fieldMap.values()));
            result.setRows(resultRows);
            result.setTotal(resultRows.size());
            return result;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("API 图表查询失败", e);
            throw new BusinessException("API 图表查询失败：" + e.getMessage());
        }
    }
    /** API 行按 xAxis 维度分组（保持首次出现顺序） */
    private Map<List<String>, List<Map<String, Object>>> groupApiRows(List<Map<String, Object>> rows,
                                                                            JSONArray xAxis) {
        Map<List<String>, List<Map<String, Object>>> groups = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            List<String> key = new ArrayList<>();
            for (int i = 0; i < xAxis.size(); i++) {
                JSONObject item = xAxis.getJSONObject(i);
                String fieldName = getStringValue(item, FIELD_ORIGIN_NAME);
                Object val = row.get(fieldName);
                key.add(val != null ? val.toString() : "");
            }
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
        }
        return groups;
    }
    /** API 分组结果 → 输出行（维度列 + 度量聚合列） */
    private List<Map<String, Object>> buildApiResultRows(Map<List<String>, List<Map<String, Object>>> groups,
                                                               JSONArray xAxis, JSONArray yAxis) {
        List<Map<String, Object>> resultRows = new ArrayList<>();
        for (Map.Entry<List<String>, List<Map<String, Object>>> entry : groups.entrySet()) {
            Map<String, Object> resultRow = new LinkedHashMap<>();
            // 添加维度字段
            for (int i = 0; i < xAxis.size(); i++) {
                JSONObject item = xAxis.getJSONObject(i);
                resultRow.put(getStringValue(item, FIELD_ORIGIN_NAME), entry.getKey().get(i));
            }
            // 计算度量字段
            for (int i = 0; i < yAxis.size(); i++) {
                JSONObject item = yAxis.getJSONObject(i);
                String fieldName = getStringValue(item, FIELD_ORIGIN_NAME);
                String aggregation = getStringValueOrDefault(item, "aggregation", "auto");
                Object value = calculateAggregation(entry.getValue(), fieldName, aggregation);
                resultRow.put(fieldName, value);
            }
            resultRows.add(resultRow);
        }
        return resultRows;
    }
    /**
     * 解析 API 返回的 JSON 数据为数组
     */
    private JSONArray parseApiDataToJsonArray(String rawData, ObjectMapper mapper) throws Exception {
        JsonNode root = mapper.readTree(rawData);
        // 自动推断数据结构
        if (root.isArray()) {
            return (JSONArray) JSON.toJSON(root);
        } else {
            if (root.isObject()) {
                // 尝试常见的 data 字段路径
                JsonNode dataNode = root.get("data");
                if (dataNode == null) {
                    dataNode = root.get("result");
                }
                if (dataNode == null) {
                    dataNode = root.get("list");
                }
                if (dataNode != null && dataNode.isArray()) {
                    return (JSONArray) JSON.toJSON(dataNode);
                }
                // 单个对象转为数组
                JSONArray arr = new JSONArray();
                arr.add(root);
                return arr;
            }
        }
        throw new BusinessException("无法解析 API 返回的数据结构");
    }
    /**
     * 将 JSONArray 转换为 List<Map<String,Object>>
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> dataArrayToList(JSONArray array) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            JSONObject obj = array.getJSONObject(i);
            Map<String, Object> map = new LinkedHashMap<>();
            for (String key : obj.keySet()) {
                Object value = obj.get(key);
                map.put(key, value);
            }
            result.add(map);
        }
        return result;
    }
    /**
     * 计算聚合值（SUM / AVG / COUNT / MAX / MIN）
     */
    private Object calculateAggregation(List<Map<String, Object>> rows, String fieldName, String aggregation) {
        switch (aggregation.toLowerCase()) {
            case "sum":
                return rows.stream()
                        .map(r -> r.get(fieldName))
                        .filter(Number.class::isInstance)
                        .mapToDouble(v -> ((Number) v).doubleValue())
                        .sum();
            case "avg":
                return rows.stream()
                        .map(r -> r.get(fieldName))
                        .filter(Number.class::isInstance)
                        .mapToDouble(v -> ((Number) v).doubleValue())
                        .average()
                        .orElse(0.0);
            case "count":
                return (long) rows.size();
            case "max":
                return rows.stream()
                        .map(r -> r.get(fieldName))
                        .filter(Number.class::isInstance)
                        .mapToDouble(v -> ((Number) v).doubleValue())
                        .max()
                        .orElse(0.0);
            case "min":
                return rows.stream()
                        .map(r -> r.get(fieldName))
                        .filter(Number.class::isInstance)
                        .mapToDouble(v -> ((Number) v).doubleValue())
                        .min()
                        .orElse(0.0);
            default:
                // auto 策略：默认 COUNT
                return (long) rows.size();
        }
    }
    /**
     * 将聚合类型映射到 SQL 函数
     */
    private String mapAggregationToSql(String aggregation, String fieldName) {
        return switch (aggregation.toLowerCase()) {
            case "sum" -> "SUM(" + fieldName + ")";
            case "avg" -> "AVG(" + fieldName + ")";
            case "count" -> SQL_COUNT_PREFIX + fieldName + ")";
            case "max" -> "MAX(" + fieldName + ")";
            case "min" -> "MIN(" + fieldName + ")";
            case "auto" -> SQL_COUNT_PREFIX + fieldName + ")";
            default -> SQL_COUNT_PREFIX + fieldName + ")";
        };
    }
    /**
     * 字段 map 以原始列名为主键，同时兼容历史配置使用的显示名。
     */
    private Map<String, FieldInfo> buildFieldMap(List<FieldInfo> fields) {
        Map<String, FieldInfo> fieldMap = new LinkedHashMap<>();
        for (FieldInfo field : fields) {
            if (field == null || field.getName() == null || field.getName().isBlank()) {
                continue;
            }
            fieldMap.put(field.getName(), field);
            if (field.getComment() != null && !field.getComment().isBlank()) {
                fieldMap.putIfAbsent(field.getComment(), field);
            }
        }
        return fieldMap;
    }
    /**
     * 统一解析新旧前端过滤格式：originName/operator 与 field/op。
     */
    private List<FilterCondition> parseFilterConditions(String customFilterJson, Map<String, FieldInfo> fieldMap) {
        if (customFilterJson == null || customFilterJson.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(customFilterJson);
            if (!root.isArray()) {
                throw new BusinessException("过滤条件必须是数组");
            }
            List<FilterCondition> filters = new ArrayList<>();
            for (JsonNode item : root) {
                if (item.isObject()) {
                    filters.addAll(parseFilterItem(item, fieldMap));
                }
            }
            return filters;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("解析过滤条件失败: {}", e.getMessage());
            throw new BusinessException("过滤条件格式无效");
        }
    }
    /** 单条过滤条件解析：between 拆两条件、白名单操作符校验（ // by [GLM] CHB S3776/S135 整块提取） */
    private List<FilterCondition> parseFilterItem(JsonNode item, Map<String, FieldInfo> fieldMap) {
        String fieldKey = firstText(item, FIELD_ORIGIN_NAME, FIELD_FIELD, "name");
        JsonNode value = item.get("value");
        // by [GLM] CHB S1067：入参校验拆辅助方法
        if (isInvalidFilterItem(value) || fieldKey == null) {
            return List.of();
        }
        FieldInfo field = fieldMap.get(fieldKey);
        if (field == null) {
            throw new BusinessException("过滤字段未定义于当前数据集：" + fieldKey);
        }
        String operator = firstText(item, "operator", "op");
        if (operator == null || operator.isBlank()) {
            operator = "=";
        }
        operator = operator.toLowerCase();
        if ("between".equals(operator) && value.isArray() && value.size() == 2) {
            return List.of(new FilterCondition(field.getName(), ">=", value.get(0)),
                    new FilterCondition(field.getName(), "<=", value.get(1)));
        }
        if (Set.of("=", "!=", ">", "<", ">=", "<=", "like", "in").contains(operator)) {
            return List.of(new FilterCondition(field.getName(), operator, value));
        }
        throw new BusinessException("不支持的过滤操作符：" + operator);
    }
    /** 过滤项 value 非法判定：null / JSON null / 空白字符串 */
    private static boolean isInvalidFilterItem(JsonNode value) {
        if (value == null || value.isNull()) {
            return true;
        }
        return value.isTextual() && value.asText().isBlank();
    }
    private String firstText(JsonNode item, String... keys) {
        for (String key : keys) {
            JsonNode value = item.get(key);
            if (value != null && !value.isNull() && !value.asText().isBlank()) {
                return value.asText();
            }
        }
        return null;
    }
    /** 【等保2.0 B3-7】WHERE 子句与其绑定参数 */
    private record WhereClause(String sql, List<Object> args) {
        boolean isEmpty() {
            return sql == null || sql.isBlank();
        }
    }
    /**
     * 构建 WHERE 条件。
     * 【等保2.0 B3-7】执行路径用 ? 绑定值，不再依赖字符串转义（转义正确性取决于
     * NO_BACKSLASH_ESCAPES / 字符集，是方言相关的不确定因素）；校验路径（forValidation）
     * 仍内联哑值，因为 SQL 解析器无法处理占位符。
     */
    private WhereClause buildWhereClause(String customFilterJson, Map<String, FieldInfo> fieldMap,
                                        boolean forValidation) {
        List<String> conditions = new ArrayList<>();
        List<Object> args = new ArrayList<>();
        for (FilterCondition filter : parseFilterConditions(customFilterJson, fieldMap)) {
            WhereClause condition = buildCondition(filter.column(), filter.operator(), filter.value(),
                    fieldMap.get(filter.column()), forValidation);
            if (condition != null && !condition.isEmpty()) {
                conditions.add(condition.sql());
                args.addAll(condition.args());
            }
        }
        return conditions.isEmpty() ? null : new WhereClause(String.join(SQL_AND, conditions), args);
    }
    /**
     * 构建单个 WHERE 条件表达式。
     */
    private WhereClause buildCondition(String column, String operator, JsonNode value,
                                       FieldInfo field, boolean forValidation) {
        if ("in".equalsIgnoreCase(operator)) {
            return buildInCondition(column, value, field, forValidation);
        }
        if (value == null || value.isContainerNode()) {
            return null;
        }
        String strVal = value.asText();
        if (forValidation) {
            // 校验路径（ // by [GLM] CHB S3776 提取 buildValidationCondition）
            return buildValidationCondition(column, operator, toSqlLiteral(value), escapeValue(strVal));
        }
        Object bound = bindValue(value, field);
        String op = operator.toLowerCase();
        if (COMPARISON_SQL.containsKey(op)) {
            return new WhereClause(column + COMPARISON_SQL.get(op), List.of(bound));
        }
        if ("like".equals(op)) {
            return new WhereClause(column + " LIKE ?", List.of("%" + strVal + "%"));
        }
        return null;
    }
    /** IN 条件：校验路径内联哑值 / 执行路径参数绑定（ // by [GLM] CHB S3776 整块搬移） */
    private WhereClause buildInCondition(String column, JsonNode value, FieldInfo field, boolean forValidation) {
        if (value == null || !value.isArray() || value.isEmpty()) {
            return null;
        }
        List<String> marks = new ArrayList<>();
        List<Object> args = new ArrayList<>();
        for (JsonNode item : value) {
            if (item == null || item.isNull()) {
                continue;
            }
            if (forValidation) {
                marks.add(toSqlLiteral(item));
            } else {
                marks.add("?");
                args.add(bindValue(item, field));
            }
        }
        if (marks.isEmpty()) {
            return null;
        }
        return new WhereClause(column + " IN (" + String.join(",", marks) + ")", args);
    }
    /** 校验路径单条件：内联哑值表达式；不支持的运算符返回 null（ // by [GLM] CHB S3776 提取） */
    private static WhereClause buildValidationCondition(String column, String operator, String sqlValue, String escaped) {
        String sql = switch (operator.toLowerCase()) {
            case "=" -> column + " = " + sqlValue;
            case "!=" -> column + " != " + sqlValue;
            case ">" -> column + " > " + sqlValue;
            case "<" -> column + " < " + sqlValue;
            case ">=" -> column + " >= " + sqlValue;
            case "<=" -> column + " <= " + sqlValue;
            case "like" -> column + " LIKE '%" + escaped + "%'";
            default -> null;
        };
        return sql == null ? null : new WhereClause(sql, List.of());
    }
    /** 数值列类型关键字集合（S1067 拆分条件链） */
    private static final String NUMERIC_COLUMN_TYPE_KEYWORDS = "int,decimal,numeric,number,float,double,real,serial";

    /** 判断列类型是否命中数值关键字 */
    private static boolean isNumericLikeType(String type) {
        for (String keyword : NUMERIC_COLUMN_TYPE_KEYWORDS.split(",")) {
            if (type.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 绑定值：数值列且值可解析时按 BigDecimal 绑定，避免 PG 这类强类型库把 varchar 参数
     * 与数值列比较时报 operator does not exist；其余按字符串绑定。
     */
    private Object bindValue(JsonNode value, FieldInfo field) {
        String text = value.asText();
        String type = field == null || field.getType() == null ? "" : field.getType().toLowerCase();
        return isNumericLikeType(type) && isNumeric(text) ? new java.math.BigDecimal(text) : text;
    }
    /** Doris 路径维度/度量列构建结果 */
    private record DorisAxisCols(List<String> selectCols, List<String> groupCols) {}
    /** X 轴维度（DATE_FORMAT 日期格式化 + 计算字段内联）与 Y 轴度量列构建（ // by [GLM] CHB S3776 整块搬移） */
    private DorisAxisCols buildDorisAxisCols(ChartDataRequest request, Map<String, FieldInfo> fieldMap,
                                             Map<Long, FieldInfo> byId) {
        List<String> selectCols = new ArrayList<>();
        List<String> groupCols = new ArrayList<>();
        appendDorisDimensionCols(request, fieldMap, byId, selectCols, groupCols);
        appendDorisAggCols(request, fieldMap, byId, selectCols);
        return new DorisAxisCols(selectCols, groupCols);
    }
    /** X 轴（维度）列构建 */
    private void appendDorisDimensionCols(ChartDataRequest request, Map<String, FieldInfo> fieldMap,
                                          Map<Long, FieldInfo> byId, List<String> selectCols, List<String> groupCols) {
        String xAxisJson = toAxisJson(request.getXAxis());
        JSONArray xAxis = JSON.parseArray(xAxisJson);
        for (int i = 0; i < xAxis.size(); i++) {
            JSONObject axis = xAxis.getJSONObject(i);
            String fieldKey = getStringValueOrDefault(axis, FIELD_ORIGIN_NAME,
                    getStringValueOrDefault(axis, FIELD_FIELD, ""));
            FieldInfo fieldInfo = fieldMap.get(fieldKey);
            String field = fieldInfo == null ? "" : fieldInfo.getName();
            Integer deType = axis.getInteger("deType");
            if (field.isEmpty()) {
                continue;
            }
            // by [GLM] ZR（问题49：维度为计算/引用字段时表达式内联展开 (expr) AS `c_{id}`、
            //GROUP BY 引用别名——原 quoteDorisIdentifier 把整个表达式反引号包裹成非法列名；普通字段路径不变）
            if (isCalcLikeField(fieldInfo) && fieldInfo.getFieldId() != null) {
                appendCalcDimensionCol(fieldInfo, deType, byId, selectCols, groupCols);
            } else {
                appendPlainDimensionCol(field, deType, selectCols, groupCols);
            }
        }
    }
    /** 计算字段维度列：表达式内联展开 (expr) AS `c_{id}` // by [GLM] CHB S3776 提取 */
    private void appendCalcDimensionCol(FieldInfo fieldInfo, Integer deType, Map<Long, FieldInfo> byId,
                                        List<String> selectCols, List<String> groupCols) {
        String calcAlias = "`c_" + fieldInfo.getFieldId() + "`";
        String resolved = "(" + resolveSelectExpr(fieldInfo, byId, 0) + ")";
        if (deType != null && deType == 1) {
            selectCols.add("DATE_FORMAT(" + resolved + ", '%Y-%m-%d') AS " + calcAlias);
        } else {
            selectCols.add(resolved + " AS " + calcAlias);
        }
        groupCols.add(calcAlias);
    }
    /** 普通字段维度列：日期字段使用 DATE_FORMAT 格式化 */
    private void appendPlainDimensionCol(String field, Integer deType, List<String> selectCols, List<String> groupCols) {
        String quotedField = quoteDorisIdentifier(field);
        // 日期字段使用 DATE_FORMAT 格式化
        if (deType != null && deType == 1) {
            selectCols.add("DATE_FORMAT(" + quotedField + ", '%Y-%m-%d') AS " + quotedField);
        } else {
            selectCols.add(quotedField);
        }
        groupCols.add(quotedField);
    }
    /** Y 轴（度量）列构建 */
    private void appendDorisAggCols(ChartDataRequest request, Map<String, FieldInfo> fieldMap,
                                    Map<Long, FieldInfo> byId, List<String> selectCols) {
        String yAxisJson = toAxisJson(request.getYAxis());
        JSONArray yAxis = JSON.parseArray(yAxisJson);
        for (int i = 0; i < yAxis.size(); i++) {
            JSONObject axis = yAxis.getJSONObject(i);
            String fieldKey = getStringValueOrDefault(axis, FIELD_ORIGIN_NAME,
                    getStringValueOrDefault(axis, FIELD_FIELD, ""));
            FieldInfo fieldInfo = fieldMap.get(fieldKey);
            String field = fieldInfo == null ? "" : fieldInfo.getName();
            String agg = getStringValueOrDefault(axis, "agg", "SUM");
            if (field.isEmpty()) {
                continue;
            }
            // by [GLM] ZR（问题49：度量为计算/引用字段时聚合内层改为内联展开 AGG((表达式))，
            //别名改 agg_c_{id}——原别名把表达式原文（含括号/逗号/空格）拼进 SUM_xxx；普通字段路径不变）
            if (isCalcLikeField(fieldInfo) && fieldInfo.getFieldId() != null) {
                selectCols.add(agg + "(" + resolveSelectExpr(fieldInfo, byId, 0) + SQL_AS_EXPR
                        + quoteDorisIdentifier(agg + "_c_" + fieldInfo.getFieldId()));
            } else {
                String alias = quoteDorisIdentifier(agg + "_" + field);
                selectCols.add(agg + "(" + quoteDorisIdentifier(field) + SQL_AS_EXPR + alias);
            }
        }
    }
    /** 表 info 安全解析；解析失败仅告警（调用方不注入参数条件）——数据范围放大风险留痕（ // by [GLM] CHB S1141 嵌套 try 提取） */
    private JsonNode parseTableInfoSafe(DwDatasetTable table) {
        // 【等保2.0 B3-25】info 解析失败会丢掉参数条件（数据范围可能被放大），不能静默吞掉
        try {
            return table.getInfo() == null ? null : objectMapper.readTree(table.getInfo());
        } catch (Exception e) {
            log.warn("表数据集 info 解析失败，本次查询不注入参数条件: tableId={}, error={}", table.getId(), e.getMessage());
            return null;
        }
    }
    private String toSqlLiteral(JsonNode value) {
        if (value == null || value.isNull()) {
            return "NULL";
        }
        String text = value.asText();
        return isNumeric(text) ? text : "'" + escapeValue(text) + "'";
    }
    private boolean matchesFilters(Map<String, Object> row, List<FilterCondition> filters) {
        for (FilterCondition filter : filters) {
            Object actual = row.get(filter.column());
            if (actual == null || !matchesFilter(actual, filter.operator(), filter.value())) {
                return false;
            }
        }
        return true;
    }
    private boolean matchesFilter(Object actual, String operator, JsonNode expected) {
        if ("in".equals(operator)) {
            if (expected == null || !expected.isArray()) {
                return false;
            }
            return matchesInFilter(actual, expected);
        }
        String actualText = String.valueOf(actual);
        String expectedText = expected == null ? "" : expected.asText();
        if ("like".equals(operator)) {
            return actualText.toLowerCase().contains(expectedText.toLowerCase());
        }
        int comparison = compareFilterValues(actual, expected);
        return switch (operator) {
            case "=" -> comparison == 0;
            case "!=" -> comparison != 0;
            case ">" -> comparison > 0;
            case "<" -> comparison < 0;
            case ">=" -> comparison >= 0;
            case "<=" -> comparison <= 0;
            default -> false;
        };
    }
    /** S121 拆分辅助：in 条件逐项匹配。 // by [GLM] CHB */
    private boolean matchesInFilter(Object actual, JsonNode expected) {
        for (JsonNode item : expected) {
            if (compareFilterValues(actual, item) == 0) {
                return true;
            }
        }
        return false;
    }
    private int compareFilterValues(Object actual, JsonNode expected) {
        String actualText = String.valueOf(actual);
        String expectedText = expected == null ? "" : expected.asText();
        if (isNumeric(actualText) && isNumeric(expectedText)) {
            return new java.math.BigDecimal(actualText).compareTo(new java.math.BigDecimal(expectedText));
        }
        return actualText.compareTo(expectedText);
    }
    /**
     * 判断字符串是否为数字。
     */
    private boolean isNumeric(String str) {
        if (str == null || str.isBlank()) {
            return false;
        }
        try {
            new java.math.BigDecimal(str);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
    /**
     * 转义 SQL 特殊字符
     */
    private String escapeValue(String str) {
        if (str == null) {
            return "";
        }
        return str.replace("\\", "\\\\")
                  .replace("'", "''")
                  .replace("\"", "\\\"");
    }
    /**
     * 截断 SQL 用于日志
     */
    private String truncate(String sql, int maxLen) {
        return sql.length() > maxLen ? sql.substring(0, maxLen) + "..." : sql;
    }
    /**
     * 将 xAxis/yAxis 的 Object 值转为 JSON 字符串（兼容 String 和 Array 两种输入）
     */
    private String toAxisJson(Object axis) {
        if (axis == null) {
            return "[]";
        }
        if (axis instanceof String s) {
            return s.isBlank() ? "[]" : s;
        }
        // List / Array 等直接序列化为 JSON
        try {
            return objectMapper.writeValueAsString(axis);
        } catch (Exception e) {
            log.warn("axis 序列化失败: {}", e.getMessage());
            return "[]";
        }
    }
    /**
     * Fastjson2 辅助方法：获取 String 值（支持 default）
     */
    private String getStringValueOrDefault(JSONObject obj, String key, String defaultValue) {
        if (obj == null || !obj.containsKey(key)) {
            return defaultValue;
        }
        String val = obj.getString(key);
        return val != null ? val : defaultValue;
    }
    /**
     * Fastjson2 辅助方法：获取 String 值
     */
    private String getStringValue(JSONObject obj, String key) {
        if (obj == null || !obj.containsKey(key)) {
            return null;
        }
        return obj.getString(key);
    }
    private String quoteDorisIdentifier(String identifier) {
        return "`" + identifier.replace("`", "``") + "`";
    }
    // by [GLM] ZR（问题49：计算/引用字段支撑方法集——表达式内联展开 + 别名回映射）
    /** 是否数据集计算字段(extField=1)或引用/复制字段(extField=2)；null 视为物理列 */
    private static boolean isCalcLikeField(FieldInfo fi) {
        return fi != null && fi.getExtField() != null && fi.getExtField() != 0;
    }
    /** 按数据集字段 ID 建索引（引用字段解引用用） */
    private static Map<Long, FieldInfo> indexFieldsById(List<FieldInfo> fields) {
        Map<Long, FieldInfo> byId = new LinkedHashMap<>();
        for (FieldInfo fi : fields) {
            if (fi != null && fi.getFieldId() != null) {
                byId.putIfAbsent(fi.getFieldId(), fi);
            }
        }
        return byId;
    }
    /** 计算/引用字段查询别名 c_{id} → 前端请求时使用的字段名（计算字段=表达式文本）映射 */
    private static Map<String, String> buildCalcAliasMap(List<FieldInfo> fields) {
        Map<String, String> map = new LinkedHashMap<>();
        for (FieldInfo fi : fields) {
            if (isCalcLikeField(fi) && fi.getFieldId() != null && fi.getName() != null) {
                map.putIfAbsent("c_" + fi.getFieldId(), fi.getName());
            }
        }
        return map;
    }
    /**
     * 字段解析为可查询表达式（仿 DatasetServiceImpl.resolveFieldExpression）：
     * ext=0 反引号包裹的物理列名 / ext=1 表达式文本 / ext=2 递归解引用到源字段（深度上限 3 防循环引用）。
     * 计算字段表达式经 BiSqlValidator.validateCalcExpression AST 白名单校验后才可落库，
     * 此处只做结构展开，不再重复校验。
     */
    private String resolveSelectExpr(FieldInfo fi, Map<Long, FieldInfo> byId, int depth) {
        if (depth > 3) {
            throw new BusinessException("字段引用嵌套过深（>3 层）");
        }
        Integer ext = fi.getExtField();
        if (ext != null && ext == 2) {
            // 引用字段解引用（ // by [GLM] CHB S3776 提取 resolveRefSource）
            FieldInfo source = resolveRefSource(fi, byId);
            return resolveSelectExpr(source, byId, depth + 1);
        }
        if (ext != null && ext == 1) {
            return fi.getExpression() != null && !fi.getExpression().isBlank()
                    ? fi.getExpression() : fi.getName();
        }
        return "`" + fi.getName() + "`";
    }
    /** 引用字段（extField=2）解引用到源字段：格式/存在性/循环引用校验（ // by [GLM] CHB S3776 整块提取） */
    private FieldInfo resolveRefSource(FieldInfo fi, Map<Long, FieldInfo> byId) {
        String ref = fi.getName();
        String display = fi.getComment() != null && !fi.getComment().isBlank() ? fi.getComment() : ref;
        if (ref == null || !ref.startsWith("[") || !ref.endsWith("]")) {
            throw new BusinessException("引用字段「" + display + "」的引用格式无效");
        }
        long sourceId;
        try {
            sourceId = Long.parseLong(ref.substring(1, ref.length() - 1));
        } catch (NumberFormatException e) {
            throw new BusinessException("引用字段「" + display + "」的引用格式无效");
        }
        FieldInfo source = byId.get(sourceId);
        if (source == null) {
            throw new BusinessException("引用字段「" + display + "」的源字段不存在（可能已被删除）");
        }
        if (fi.getFieldId() != null && fi.getFieldId().equals(source.getFieldId())) {
            throw new BusinessException("引用字段「" + display + "」存在循环引用");
        }
        return source;
    }
    /**
     * 把查询结果中计算/引用字段列（别名 c_{id}）的键映射回前端请求时使用的字段名：
     * fields 列表与 rows 行键同步改名（LinkedHashMap 重建保持列序），前端契约零改动。
     * 数据集无计算/引用字段或结果不含别名列时零开销直通。
     */
    private void remapCalcFieldAliases(QueryResult result, Map<String, String> aliasToName) {
        if (result == null || aliasToName.isEmpty()) {
            return;
        }
        if (result.getFields() != null) {
            for (FieldInfo fi : result.getFields()) {
                if (fi.getName() != null && aliasToName.containsKey(fi.getName())) {
                    fi.setName(aliasToName.get(fi.getName()));
                }
            }
        }
        List<Map<String, Object>> rows = result.getRows();
        if (rows == null || rows.isEmpty()) {
            return;
        }
        if (needsAliasRemap(rows, aliasToName)) {
            result.setRows(remapRowKeys(rows, aliasToName));
        }
    }
    /** 行内是否含 c_{id} 别名键（ // by [GLM] CHB S3776 提取） */
    private static boolean needsAliasRemap(List<Map<String, Object>> rows, Map<String, String> aliasToName) {
        for (Map<String, Object> row : rows) {
            for (String alias : aliasToName.keySet()) {
                if (row.containsKey(alias)) {
                    return true;
                }
            }
        }
        return false;
    }
    /** 行键别名 → 原字段名重建（LinkedHashMap 保持列序） */
    private static List<Map<String, Object>> remapRowKeys(List<Map<String, Object>> rows, Map<String, String> aliasToName) {
        List<Map<String, Object>> remapped = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            Map<String, Object> newRow = new LinkedHashMap<>(row.size());
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                newRow.put(aliasToName.getOrDefault(entry.getKey(), entry.getKey()), entry.getValue());
            }
            remapped.add(newRow);
        }
        return remapped;
    }
    private record FilterCondition(String column, String operator, JsonNode value) { }
    /**
     * 向数据源配置 JSON 注入 datasourceId，供 Provider 侧复用连接池。
     * 原配置无该键时 Provider 每次查询都 DriverManager 新建连接（含 DNS 解析/握手），
     * docker DNS 偶发抖动会放大为 10~30s 级查询尖刺。
     */
    private String injectDatasourceId(String configuration, Long datasourceId) {
        if (configuration == null || configuration.isBlank() || datasourceId == null) {
            return configuration;
        }
        try {
            com.fasterxml.jackson.databind.node.ObjectNode node =
                    (com.fasterxml.jackson.databind.node.ObjectNode) objectMapper.readTree(configuration);
            return node.put("datasourceId", datasourceId).toString();
        } catch (Exception e) {
            log.warn("注入 datasourceId 失败，沿用原配置: {}", e.getMessage());
            return configuration;
        }
    }
    /** Doris OLAP 引擎查询：构建聚合 SQL 并通过 DorisProvider 执行（ // by [GLM] CHB S8491 悬空 Javadoc 归位） */
    private QueryResult executeDorisChartQuery(DwDatasetTable table, ChartDataRequest request,
                                                List<FieldInfo> allFields, SqlParamInjector.UserContext effectiveContext) {
        try {
            String dorisConfigJson = buildDorisProviderConfig(table);
            DorisChartSql prepared = buildDorisChartSql(table, request, allFields, effectiveContext);
            BiProvider dorisProvider = providerFactory.getProvider("doris");
            return dorisProvider.executeQuery(dorisConfigJson, prepared.sql(),
                    prepared.whereClause() == null ? List.of() : prepared.whereClause().args(), prepared.limit());
        } catch (Exception e) {
            // Doris 路由失败（表不存在/连接失败等）统一回退原始数据源，不直抛；
            // DorisProvider 会把 SQL 错误包成 BusinessException，不能只兜 Exception
            // by [GLM] ZR
            log.warn("[DorisChartQuery] Doris 查询失败，回退原始数据源: {}", e.getMessage());
            return null;  // 返回 null 触发回退逻辑
        }
    }

    /** Doris 图表 SQL 组装结果：外层 SQL + 绑定参数 + LIMIT（ // by [GLM] CHB S1541 参数打包） */
    private record DorisChartSql(String sql, WhereClause whereClause, int limit) {}

    /**
     * 构建 DorisProvider 连接配置 JSON（ // by [GLM] CHB S1541 整块搬移）：
     * 注入 datasourceId 复用连接池，避免每次查询新建连接；文案与字段顺序与原实现一致。
     */
    private String buildDorisProviderConfig(DwDatasetTable table) {
        return "{\"host\":\"" + dorisHost + "\",\"port\":" + dorisPort
                + ",\"username\":\"" + dorisUsername + "\",\"password\":\"" + dorisPassword + "\",\"database\":\"" + dorisConfig.getDatabase()
                + "\",\"datasourceId\":" + table.getDatasourceId() + "}";
    }

    /**
     * 构建 Doris 图表查询 SQL（ // by [GLM] CHB S1541 整块搬移）：
     * 投影/GROUP BY/WHERE（含参数条件注入）/OFFSET 确定性排序/LIMIT，行为与原内联块一致。
     */
    private DorisChartSql buildDorisChartSql(DwDatasetTable table, ChartDataRequest request,
                                             List<FieldInfo> allFields, SqlParamInjector.UserContext effectiveContext) {
        String dorisTable = table.getDorisTable();
        Map<String, FieldInfo> fieldMap = buildFieldMap(allFields);
        // by [GLM] ZR（问题49：字段 ID 索引——Doris 路径计算/引用字段解引用用）
        Map<Long, FieldInfo> byId = indexFieldsById(allFields);
        // X/Y 轴列构建（ // by [GLM] CHB S3776 提取 buildDorisAxisCols）
        DorisAxisCols axisCols = buildDorisAxisCols(request, fieldMap, byId);
        List<String> selectCols = axisCols.selectCols();
        List<String> groupCols = axisCols.groupCols();
        if (selectCols.isEmpty()) {
            selectCols.add("*");
        }
        StringBuilder sql = new StringBuilder(SQL_SELECT_PREFIX);
        sql.append(String.join(", ", selectCols));
        sql.append(" FROM `" + dorisConfig.getDatabase() + "`.`" + dorisTable + "`");
        WhereClause whereClause = buildWhereClause(request.getCustomFilter(), fieldMap, false);
        // 表数据集参数条件注入（飞书 5.3 延伸） // by [GLM] ZR（ // by [GLM] CHB S3776/S1141 提取 parseTableInfoSafe）
        JsonNode infoNode = parseTableInfoSafe(table);
        whereClause = mergeParamConditions(whereClause,
                infoNode == null || !infoNode.has(FIELD_PARAMS) ? null : infoNode.get(FIELD_PARAMS).toString(),
                request.getParams(), effectiveContext, fieldMap.keySet(), "doris");
        if (whereClause != null && !whereClause.isEmpty()) {
            sql.append(SQL_WHERE).append(whereClause.sql());
        }
        // GROUP BY
        if (!groupCols.isEmpty()) {
            sql.append(" GROUP BY ").append(String.join(", ", groupCols));
        }
        // ORDER BY（可选）
        // by [GLM] CHB（OFFSET 分页改用全投影列排序且从第 1 页起生效：
        // 原单列排序/Doris 并行扫描在翻页间顺序漂移，会跨页重复丢行）
        if (request.getOffset() != null) {
            sql.append(SQL_ORDER_BY).append(pageOrderOrdinals(Math.max(1, selectCols.size())));
        } else {
            if (!groupCols.isEmpty()) {
                sql.append(SQL_ORDER_BY).append(groupCols.get(0));
            }
        }
        int limit = (request.getResultCount() != null && request.getResultCount() > 0)
                ? request.getResultCount() : 1000;
        // by [GLM] CHB（支持 LIMIT n OFFSET m 分页）
        sql.append(SQL_LIMIT).append(limit);
        if (request.getOffset() != null && request.getOffset() > 0) {
            sql.append(SQL_OFFSET).append(request.getOffset());
        }
        log.info("[DorisChartQuery] SQL: {}", sql);
        return new DorisChartSql(sql.toString(), whereClause, limit);
    }
}
