package com.aidemo.api.warehouse.semantic.askdata.drilldown;

import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.semantic.askdata.guardrail.SemanticGuardrailService;
import com.aidemo.api.warehouse.semantic.compiler.MqlQuery;
import com.aidemo.api.warehouse.semantic.compiler.MqlValidationException;
import com.aidemo.api.warehouse.semantic.compiler.MqlValidator;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemDimensionMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemMetricMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemModelMapper;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticApprovalStatus;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.api.warehouse.vo.QueryResponse;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 语义 → Dataset 明细下钻引擎：
 * 根据 {@code metricCode} 反查底层 {@code sem_model.dataset_id} 与物理表，
 * 合并模型固定过滤 + 指标固化过滤 + 维度筛选 + RLS 行级权限，返回分页明细。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SemanticDrilldownService {

    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 200;
    private static final int MAX_OFFSET = 10_000;
    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[a-zA-Z_]\\w{0,127}$");
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final SemMetricMapper metricMapper;
    private final SemModelMapper modelMapper;
    private final SemDimensionMapper dimensionMapper;
    private final DwDatasetTableMapper datasetTableMapper;
    private final DatasetService datasetService;
    private final SemanticGuardrailService guardrailService;
    private final ObjectMapper objectMapper;

    @Data
    public static class DrilldownRequest {
        private String metricCode;
        private List<MqlQuery.FilterItem> filters;
        private MqlQuery.TimeRange timeRange;
        private Integer pageNum = 1;
        private Integer pageSize = DEFAULT_PAGE_SIZE;
        private Long userId;
        private String traceId;
    }

    public QueryResponse drilldown(DrilldownRequest req) {
        if (req == null || req.getMetricCode() == null || req.getMetricCode().isBlank()) {
            throw new BusinessException(400, "metricCode 不能为空");
        }
        SemMetric metric = metricMapper.selectByCode(req.getMetricCode().trim());
        if (metric == null) {
            throw new BusinessException(404, "指标不存在: " + req.getMetricCode());
        }
        if (!SemanticApprovalStatus.PUBLISHED.equalsIgnoreCase(metric.getApprovalStatus())) {
            throw new BusinessException(400, "指标 [" + metric.getCode() + "] 未发布，禁止下钻");
        }
        if (metric.getModelId() == null) {
            throw new BusinessException(400, "跨模型复合指标 [" + metric.getCode() + "] 下钻时请指定底层子指标编码");
        }
        SemModel model = modelMapper.selectById(metric.getModelId());
        if (model == null) {
            throw new BusinessException(404, "指标所属语义模型不存在: " + metric.getModelId());
        }
        if (!SemanticApprovalStatus.PUBLISHED.equalsIgnoreCase(model.getApprovalStatus())) {
            throw new BusinessException(400, "指标所属语义模型 [" + model.getCode() + "] 未发布，禁止下钻");
        }

        DwDatasetTable dataset = datasetTableMapper.selectById(model.getDatasetId());
        if (dataset == null) {
            throw new BusinessException(404, "底层数据集不存在: " + model.getDatasetId());
        }
        String table = resolvePhysicalTable(dataset);

        List<SemDimension> dims = dimensionMapper.selectList(model.getId(), null, "ACTIVE");
        Map<String, SemDimension> dimByCode = new LinkedHashMap<>();
        if (dims != null) {
            for (SemDimension d : dims) {
                dimByCode.put(d.getCode(), d);
            }
        }

        List<String> selectCols = resolveSelectColumns(metric, model.getDatasetId());
        List<String> whereClauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        // 1. 模型级固定过滤 + 指标固化过滤
        if (model.getDefaultFilterSql() != null && !model.getDefaultFilterSql().isBlank()) {
            whereClauses.add("(" + model.getDefaultFilterSql().trim() + ")");
        }
        if (metric.getFilterExpr() != null && !metric.getFilterExpr().isBlank()) {
            whereClauses.add("(" + metric.getFilterExpr().trim() + ")");
        }

        // 2. RLS 权限下推
        SqlParamInjector.UserContext userCtx = guardrailService.loadUserContext(req.getUserId());
        appendRls(dims, userCtx, whereClauses, params);

        // 3. 时间范围与下钻维度过滤
        SemDimension timeDim = null;
        if (req.getTimeRange() != null && req.getTimeRange().getDimCode() != null) {
            timeDim = dimByCode.get(req.getTimeRange().getDimCode().trim());
            if (timeDim != null) {
                String col = quoteExpr(timeDim.getExpr());
                if (req.getTimeRange().getStart() != null && !req.getTimeRange().getStart().isBlank()) {
                    whereClauses.add(col + " >= ?");
                    params.add(req.getTimeRange().getStart().trim());
                }
                if (req.getTimeRange().getEnd() != null && !req.getTimeRange().getEnd().isBlank()) {
                    String rawEnd = req.getTimeRange().getEnd().trim();
                    boolean isDatetimeCol = timeDim.getDataType() != null
                            && ("DATETIME".equalsIgnoreCase(timeDim.getDataType().trim())
                            || "TIMESTAMP".equalsIgnoreCase(timeDim.getDataType().trim()));
                    if (isDatetimeCol && rawEnd.length() <= 10) {
                        whereClauses.add(col + " < ?");
                        params.add(LocalDate.parse(rawEnd).plusDays(1).atStartOfDay().format(DATETIME_FMT));
                    } else {
                        whereClauses.add(col + " <= ?");
                        params.add(rawEnd);
                    }
                }
            }
        }
        if (req.getFilters() != null) {
            for (MqlQuery.FilterItem f : req.getFilters()) {
                if (f == null || f.getDimCode() == null) {
                    continue;
                }
                SemDimension dim = dimByCode.get(f.getDimCode().trim());
                if (dim == null) {
                    throw new MqlValidationException("下钻过滤维度不存在: " + f.getDimCode());
                }
                appendDrilldownFilter(dim, f, whereClauses, params);
            }
        }

        int pageNum = req.getPageNum() != null && req.getPageNum() > 0 ? req.getPageNum() : 1;
        int pageSize = req.getPageSize() != null && req.getPageSize() > 0
                ? Math.min(req.getPageSize(), MAX_PAGE_SIZE) : DEFAULT_PAGE_SIZE;
        long offsetLong = (long) (pageNum - 1) * pageSize;
        if (offsetLong > MAX_OFFSET) {
            throw new BusinessException(400, "下钻分页偏移量超过上限 " + MAX_OFFSET + "，请缩小筛选范围");
        }
        int offset = (int) offsetLong;

        StringBuilder sql = new StringBuilder("SELECT ");
        sql.append(String.join(", ", selectCols));
        sql.append(" FROM ").append(quoteTable(table));
        if (!whereClauses.isEmpty()) {
            sql.append(" WHERE ").append(String.join(" AND ", whereClauses));
        }
        List<String> orderCols = resolveDefaultOrderColumns(timeDim, dims, model.getDatasetId());
        if (!orderCols.isEmpty()) {
            sql.append(" ORDER BY ").append(String.join(", ", orderCols));
        }
        sql.append(" LIMIT ").append(pageSize + 1).append(" OFFSET ").append(offset);

        String validationSql = buildValidationSql(sql.toString(), params);
        List<Map<String, Object>> rawRows = guardrailService.executeParameterized(
                sql.toString(), params, validationSql, Set.of(table), req.getTraceId());
        boolean hasMore = rawRows != null && rawRows.size() > pageSize;
        List<Map<String, Object>> rows = hasMore ? new ArrayList<>(rawRows.subList(0, pageSize)) : rawRows;

        QueryResponse resp = new QueryResponse();
        resp.setData(rows);
        resp.setFields(guardrailService.extractFieldMeta(rows));
        resp.setHasMore(hasMore);
        resp.setSql(sql.toString());
        resp.setQuerySource("DATASET");
        log.info("[SemanticDrilldown] 下钻完成: metric={}, datasetId={}, rows={}, hasMore={}",
                metric.getCode(), model.getDatasetId(), rows != null ? rows.size() : 0, hasMore);
        return resp;
    }

    private List<String> resolveSelectColumns(SemMetric metric, Long datasetId) {
        List<String> cols = parseStringArray(metric.getDrilldownColumnsJson());
        if (cols.isEmpty()) {
            List<DatasetFieldVO> fields = datasetService.getFields(datasetId);
            if (fields != null) {
                cols = fields.stream()
                        .map(DatasetFieldVO::getOriginName)
                        .filter(c -> c != null && SAFE_IDENTIFIER.matcher(c).matches())
                        .limit(20)
                        .toList();
            }
        }
        if (cols.isEmpty()) {
            return List.of("*");
        }
        List<String> quoted = new ArrayList<>();
        for (String c : cols) {
            if (SAFE_IDENTIFIER.matcher(c.trim()).matches()) {
                quoted.add("`" + c.trim() + "`");
            }
        }
        return quoted.isEmpty() ? List.of("*") : quoted;
    }

    private void appendRls(
            List<SemDimension> dims,
            SqlParamInjector.UserContext userCtx,
            List<String> whereClauses,
            List<Object> params) {
        if (dims == null) {
            return;
        }
        for (SemDimension dim : dims) {
            if (dim.getRlsPolicyKey() == null || dim.getRlsPolicyKey().isBlank()) {
                continue;
            }
            if (userCtx == null) {
                throw new BusinessException(403, "缺少行级数据权限上下文，拒绝查询");
            }
            String policy = dim.getRlsPolicyKey().trim().toUpperCase(Locale.ROOT);
            String col = quoteExpr(dim.getExpr());
            switch (policy) {
                case "CURRENT_USER_ID" -> {
                    if (userCtx.userId() == null) {
                        throw new BusinessException(403, "缺少行级数据权限上下文，拒绝查询");
                    }
                    whereClauses.add(col + " = ?");
                    params.add(userCtx.userId());
                }
                case "CURRENT_USER_DEPT" -> {
                    if (userCtx.deptId() == null) {
                        throw new BusinessException(403, "缺少行级数据权限上下文，拒绝查询");
                    }
                    whereClauses.add(col + " = ?");
                    params.add(userCtx.deptId());
                }
                case "CURRENT_DEPT_AND_CHILDREN" -> {
                    if (userCtx.deptIds() != null && !userCtx.deptIds().isEmpty()) {
                        String ph = String.join(", ", userCtx.deptIds().stream().map(x -> "?").toList());
                        whereClauses.add(col + " IN (" + ph + ")");
                        params.addAll(userCtx.deptIds());
                    } else if (userCtx.deptId() != null) {
                        whereClauses.add(col + " = ?");
                        params.add(userCtx.deptId());
                    } else {
                        throw new BusinessException(403, "缺少行级数据权限上下文，拒绝查询");
                    }
                }
                default -> throw new BusinessException(403, "未知行级权限策略 [" + policy + "]，拒绝查询");
            }
        }
    }

    private void appendDrilldownFilter(
            SemDimension dim,
            MqlQuery.FilterItem f,
            List<String> whereClauses,
            List<Object> params) {
        String col = quoteExpr(dim.getExpr());
        String op = f.getOp() == null ? "EQ" : f.getOp().trim().toUpperCase(Locale.ROOT);
        switch (op) {
            case "EQ" -> {
                whereClauses.add(col + " = ?");
                params.add(convertTypedValue(dim, f.getValue()));
            }
            case "NEQ" -> {
                whereClauses.add(col + " != ?");
                params.add(convertTypedValue(dim, f.getValue()));
            }
            case "GT" -> {
                whereClauses.add(col + " > ?");
                params.add(convertTypedValue(dim, f.getValue()));
            }
            case "GTE" -> {
                whereClauses.add(col + " >= ?");
                params.add(convertTypedValue(dim, f.getValue()));
            }
            case "LT" -> {
                whereClauses.add(col + " < ?");
                params.add(convertTypedValue(dim, f.getValue()));
            }
            case "LTE" -> {
                whereClauses.add(col + " <= ?");
                params.add(convertTypedValue(dim, f.getValue()));
            }
            case "LIKE" -> {
                whereClauses.add(col + " LIKE ?");
                params.add(String.valueOf(f.getValue()));
            }
            case "IN", "NOT_IN" -> {
                if (!(f.getValue() instanceof Collection<?> colVals) || colVals.isEmpty()) {
                    throw new MqlValidationException("IN/NOT_IN 过滤值必须为非空数组: " + f.getDimCode());
                }
                String ph = String.join(", ", colVals.stream().map(v -> "?").toList());
                whereClauses.add(col + ("IN".equals(op) ? " IN (" : " NOT IN (") + ph + ")");
                for (Object v : colVals) {
                    params.add(convertTypedValue(dim, v));
                }
            }
            case "BETWEEN" -> {
                if (!(f.getValue() instanceof List<?> pair) || pair.size() != 2) {
                    throw new MqlValidationException("BETWEEN 过滤值必须为长度为 2 的数组: " + f.getDimCode());
                }
                whereClauses.add(col + " BETWEEN ? AND ?");
                params.add(convertTypedValue(dim, pair.get(0)));
                params.add(convertTypedValue(dim, pair.get(1)));
            }
            default -> throw new MqlValidationException("下钻不支持过滤符: " + op);
        }
    }

    private List<String> resolveDefaultOrderColumns(
            SemDimension timeDim,
            List<SemDimension> dims,
            Long datasetId) {
        List<String> orders = new ArrayList<>();
        String timeExpr = timeDim != null ? quoteExpr(timeDim.getExpr()) : null;
        if (timeExpr == null && dims != null) {
            for (SemDimension d : dims) {
                if ("TIME".equalsIgnoreCase(d.getDimType())) {
                    timeExpr = quoteExpr(d.getExpr());
                    break;
                }
            }
        }
        if (timeExpr != null) {
            orders.add(timeExpr + " DESC");
        }
        List<DatasetFieldVO> fields = datasetService.getFields(datasetId);
        if (fields != null) {
            for (DatasetFieldVO f : fields) {
                if (Integer.valueOf(1).equals(f.getIsPrimary())
                        && f.getOriginName() != null
                        && SAFE_IDENTIFIER.matcher(f.getOriginName().trim()).matches()) {
                    String pk = "`" + f.getOriginName().trim() + "`";
                    if (!pk.equals(timeExpr)) {
                        orders.add(pk + " DESC");
                    }
                    break;
                }
            }
        }
        return orders;
    }

    private static Object convertTypedValue(SemDimension dim, Object val) {
        if (val == null) {
            throw new MqlValidationException("过滤条件值不能为空: " + dim.getCode());
        }
        String dt = dim.getDataType() == null ? "STRING" : dim.getDataType().trim().toUpperCase(Locale.ROOT);
        if ("INT".equals(dt) || "BIGINT".equals(dt)) {
            if (val instanceof Number n) {
                return n.longValue();
            }
            try {
                return Long.parseLong(String.valueOf(val).trim());
            } catch (NumberFormatException ex) {
                throw new MqlValidationException("维度 [" + dim.getCode() + "] 需要数值类型过滤值");
            }
        }
        return String.valueOf(val);
    }

    private static String quoteExpr(String expr) {
        String trimmed = expr.trim();
        if (SAFE_IDENTIFIER.matcher(trimmed).matches()) {
            return "`" + trimmed + "`";
        }
        return trimmed;
    }

    private String resolvePhysicalTable(DwDatasetTable dataset) {
        if (dataset.getDorisTable() != null && !dataset.getDorisTable().isBlank()) {
            return dataset.getDorisTable().trim();
        }
        if (dataset.getInfo() != null) {
            try {
                JsonNode info = objectMapper.readTree(dataset.getInfo());
                if (info.hasNonNull("table")) {
                    return info.get("table").asText().trim();
                }
            } catch (Exception ignored) {
                // fallback
            }
        }
        throw new BusinessException(400, "数据集未配置物理表名: " + dataset.getId());
    }

    private List<String> parseStringArray(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static String quoteTable(String table) {
        if (table.contains(".")) {
            String[] parts = table.split("\\.");
            return "`" + parts[0] + "`.`" + parts[1] + "`";
        }
        return "`" + table + "`";
    }

    private static String buildValidationSql(String sql, List<Object> params) {
        StringBuilder sb = new StringBuilder();
        int idx = 0;
        boolean inQuote = false;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (c == '\'' && (i == 0 || sql.charAt(i - 1) != '\\')) {
                if (inQuote && i + 1 < sql.length() && sql.charAt(i + 1) == '\'') {
                    sb.append("''");
                    i++;
                    continue;
                }
                inQuote = !inQuote;
                sb.append(c);
                continue;
            }
            if (!inQuote && c == '?' && idx < params.size()) {
                Object p = params.get(idx++);
                if (p instanceof Number) {
                    sb.append(p);
                } else {
                    sb.append('\'').append(String.valueOf(p).replace("'", "''")).append('\'');
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
