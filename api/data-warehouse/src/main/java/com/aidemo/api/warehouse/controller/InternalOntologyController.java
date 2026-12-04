package com.aidemo.api.warehouse.controller;

import com.aidemo.api.warehouse.entity.DwDatasetDigest;
import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.entity.DwDatasetRecommend;
import com.aidemo.api.warehouse.service.AiDataQueryService;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.vo.AggregateSpec;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.api.warehouse.vo.FilterSpec;
import com.aidemo.api.warehouse.vo.GroupBySpec;
import com.aidemo.api.warehouse.vo.OrderBySpec;
import com.aidemo.api.warehouse.vo.QueryRequest;
import com.aidemo.api.warehouse.vo.QueryResponse;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Ontology 服务内部薄适配层：复用 DatasetService / DataIntelligenceService / AiDataQueryService。
 */
@Slf4j
@RestController
@RequestMapping("/internal/ontology")
@RequiredArgsConstructor
public class InternalOntologyController {

    private static final String DS_PREFIX = "ds:";
    private static final Pattern SAFE_COLUMN = Pattern.compile("^\\w+$");
    private static final Set<String> ALLOWED_AGG_FUNCTIONS = Set.of("COUNT", "SUM", "AVG", "MIN", "MAX");
    private static final Set<String> ALLOWED_TIME_TRUNCS = Set.of("day", "week", "month", "quarter", "year");

    private final DatasetService datasetService;
    private final DataIntelligenceService dataIntelligenceService;
    private final AiDataQueryService aiDataQueryService;

    /**
     * 解析 ds:&lt;datasetId&gt;，合并字段定义与 AI 扩展元数据返回给 Ontology 漂移检测/反向草稿。
     */
    @PostMapping("/table-columns")
    public Result<List<Map<String, Object>>> tableColumns(@RequestBody Map<String, Object> body) {
        Long datasetId = parseDatasetId(body == null ? null : body.get("datasetOrTable"));
        List<DatasetFieldVO> fields = datasetService.getFields(datasetId);
        if (fields == null || fields.isEmpty()) {
            return Result.success(List.of());
        }
        Map<String, DwDatasetFieldMeta> metaByCol = indexMetasByColumn(dataIntelligenceService.getFieldMetas(datasetId));
        List<Map<String, Object>> columns = new ArrayList<>();
        for (DatasetFieldVO f : fields) {
            Map<String, Object> item = toColumnItem(f, metaByCol);
            if (item != null) {
                columns.add(item);
            }
        }
        return Result.success(columns);
    }

    private static Map<String, DwDatasetFieldMeta> indexMetasByColumn(List<DwDatasetFieldMeta> metas) {
        Map<String, DwDatasetFieldMeta> metaByCol = new LinkedHashMap<>();
        if (metas == null) {
            return metaByCol;
        }
        for (DwDatasetFieldMeta meta : metas) {
            if (meta.getFieldName() != null) {
                metaByCol.put(meta.getFieldName().toLowerCase(Locale.ROOT), meta);
            }
        }
        return metaByCol;
    }

    private static Map<String, Object> toColumnItem(DatasetFieldVO f, Map<String, DwDatasetFieldMeta> metaByCol) {
        String colName = f.getOriginName() != null && !f.getOriginName().isBlank()
                ? f.getOriginName() : f.getName();
        if (colName == null || colName.isBlank()) {
            return null;
        }
        DwDatasetFieldMeta meta = metaByCol.get(colName.toLowerCase(Locale.ROOT));
        boolean isPk = Integer.valueOf(1).equals(f.getIsPrimary());
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("columnName", colName);
        item.put("dataType", f.getType() != null ? f.getType() : "STRING");
        item.put("comment", buildComment(meta, f));
        item.put("nullable", !isPk);
        item.put("primaryKey", isPk);
        if (meta != null) {
            item.put("displayName", meta.getDisplayName());
            item.put("enumValues", meta.getEnumValues());
            item.put("description", meta.getDescription());
            item.put("isSensitive", meta.getIsSensitive());
        }
        return item;
    }

    /**
     * 获取数据集 AI 智能元数据（摘要/推荐过滤/推荐分组维度/推荐指标/字段语义），供 Ontology 语义上下文暴露。
     */
    @PostMapping("/dataset-intelligence")
    public Result<Map<String, Object>> datasetIntelligence(@RequestBody Map<String, Object> body) {
        Long datasetId = parseDatasetId(body == null ? null : body.get("datasetOrTable"));
        DwDatasetDigest digest = dataIntelligenceService.getDigest(datasetId);
        DwDatasetRecommend recommend = dataIntelligenceService.getRecommend(datasetId);
        List<DwDatasetFieldMeta> fieldMetas = dataIntelligenceService.getFieldMetas(datasetId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("datasetId", datasetId);
        out.put("digest", digest);
        out.put("recommend", recommend);
        out.put("fieldMetas", fieldMetas != null ? fieldMetas : List.of());
        return Result.success(out);
    }

    /**
     * 解析 ds:&lt;datasetId&gt;，将 Ontology 结构化查询（含可选分组/聚合/条件过滤）转换为 QueryRequest 并委托 AiDataQueryService 执行。
     */
    @PostMapping("/preview-objects")
    public Result<Map<String, Object>> previewObjects(@RequestBody Map<String, Object> body) {
        if (body == null) {
            throw new BusinessException(400, "请求体不能为空");
        }
        Long datasetId = parseDatasetId(body.get("datasetOrTable"));
        int pageNum = clampInt(body.get("pageNum"), 1, 1, 10000);
        int pageSize = clampInt(body.get("pageSize"), 20, 1, 100);

        QueryRequest queryReq = new QueryRequest();
        queryReq.setDatasetId(datasetId);
        queryReq.setOffset((pageNum - 1) * pageSize);
        queryReq.setLimit(pageSize);

        List<FilterSpec> filters = new ArrayList<>();
        appendMapFilters(filters, body.get("filters"));
        appendFilterSpecs(filters, body.get("filterSpecs"));
        appendKeywordFilter(filters, body.get("displayField"), body.get("keyword"));
        appendRowScopeFilter(filters, body.get("rowScopeFilter"), datasetId);
        if (!filters.isEmpty()) {
            queryReq.setFilters(filters);
        }
        List<GroupBySpec> groups = parseGroups(body.get("groups"));
        if (!groups.isEmpty()) {
            queryReq.setGroups(groups);
        }
        List<AggregateSpec> metrics = parseMetrics(body.get("metrics"));
        if (!metrics.isEmpty()) {
            queryReq.setMetrics(metrics);
        }
        List<OrderBySpec> orders = parseOrders(body.get("orders"));
        if (!orders.isEmpty()) {
            queryReq.setOrders(orders);
        }

        QueryResponse resp = aiDataQueryService.query(queryReq);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("records", resp.getData() != null ? resp.getData() : List.of());
        out.put("total", resp.getTotal() != null ? resp.getTotal() : 0L);
        return Result.success(out);
    }

    static Long parseDatasetId(Object raw) {
        if (raw == null) {
            throw new BusinessException(400, "datasetOrTable 不能为空");
        }
        String text = String.valueOf(raw).trim();
        if (!text.toLowerCase(Locale.ROOT).startsWith(DS_PREFIX)) {
            throw new BusinessException(400, "datasetOrTable 必须使用 ds:<datasetId> 格式: " + text);
        }
        String idPart = text.substring(DS_PREFIX.length()).trim();
        try {
            long id = Long.parseLong(idPart);
            if (id <= 0) {
                throw new BusinessException(400, "非法的数据集 ID: " + idPart);
            }
            return id;
        } catch (NumberFormatException e) {
            throw new BusinessException(400, "非法的数据集 ID: " + idPart);
        }
    }

    private static void appendMapFilters(List<FilterSpec> target, Object rawFilters) {
        if (!(rawFilters instanceof Map<?, ?> map)) {
            return;
        }
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            String field = requireSafeColumn(entry.getKey(), "非法过滤字段名");
            FilterSpec spec = new FilterSpec();
            spec.setField(field);
            spec.setOp("=");
            spec.setValue(entry.getValue());
            target.add(spec);
        }
    }

    private static void appendFilterSpecs(List<FilterSpec> target, Object rawSpecs) {
        if (!(rawSpecs instanceof List<?> list)) {
            return;
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            String field = requireSafeColumn(map.get("field"), "非法过滤字段名");
            String op = map.get("op") == null ? "=" : String.valueOf(map.get("op")).trim().toLowerCase(Locale.ROOT);
            if (!FilterSpec.SUPPORTED_OPS.contains(op)) {
                throw new BusinessException(400, "非法过滤操作符: " + op);
            }
            FilterSpec spec = new FilterSpec();
            spec.setField(field);
            spec.setOp(op);
            spec.setValue(map.get("value"));
            spec.setValue2(map.get("value2"));
            target.add(spec);
        }
    }

    private static List<GroupBySpec> parseGroups(Object rawGroups) {
        if (!(rawGroups instanceof List<?> list) || list.isEmpty()) {
            return List.of();
        }
        List<GroupBySpec> out = new ArrayList<>();
        for (Object item : list) {
            GroupBySpec spec = new GroupBySpec();
            if (item instanceof Map<?, ?> map) {
                spec.setField(requireSafeColumn(map.get("field"), "非法分组字段名"));
                if (map.get("timeTrunc") != null) {
                    String trunc = String.valueOf(map.get("timeTrunc")).trim().toLowerCase(Locale.ROOT);
                    if (!trunc.isEmpty()) {
                        if (!ALLOWED_TIME_TRUNCS.contains(trunc)) {
                            throw new BusinessException(400, "非法时间截断粒度: " + trunc);
                        }
                        spec.setTimeTrunc(trunc);
                    }
                }
            } else if (item != null) {
                spec.setField(requireSafeColumn(item, "非法分组字段名"));
            } else {
                continue;
            }
            out.add(spec);
        }
        return out;
    }

    private static List<AggregateSpec> parseMetrics(Object rawMetrics) {
        if (!(rawMetrics instanceof List<?> list) || list.isEmpty()) {
            return List.of();
        }
        List<AggregateSpec> out = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            String fn = map.get("function") == null ? "COUNT"
                    : String.valueOf(map.get("function")).trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_AGG_FUNCTIONS.contains(fn)) {
                throw new BusinessException(400, "非法聚合函数: " + fn);
            }
            AggregateSpec spec = new AggregateSpec();
            spec.setFunction(fn);
            if (map.get("field") != null && !String.valueOf(map.get("field")).trim().isEmpty()) {
                spec.setField(requireSafeColumn(map.get("field"), "非法聚合字段名"));
            }
            if (map.get("alias") != null && !String.valueOf(map.get("alias")).trim().isEmpty()) {
                spec.setAlias(requireSafeColumn(map.get("alias"), "非法聚合别名"));
            }
            out.add(spec);
        }
        return out;
    }

    private static List<OrderBySpec> parseOrders(Object rawOrders) {
        if (!(rawOrders instanceof List<?> list) || list.isEmpty()) {
            return List.of();
        }
        List<OrderBySpec> out = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            OrderBySpec spec = new OrderBySpec();
            spec.setField(requireSafeColumn(map.get("field"), "非法排序字段名"));
            String dir = map.get("direction") == null ? "asc"
                    : String.valueOf(map.get("direction")).trim().toLowerCase(Locale.ROOT);
            spec.setDirection("desc".equals(dir) ? "desc" : "asc");
            out.add(spec);
        }
        return out;
    }

    private static String requireSafeColumn(Object raw, String errorPrefix) {
        if (raw == null) {
            throw new BusinessException(400, errorPrefix + ": null");
        }
        String field = String.valueOf(raw).trim();
        if (!SAFE_COLUMN.matcher(field).matches()) {
            throw new BusinessException(400, errorPrefix + ": " + field);
        }
        return field;
    }

    private static void appendKeywordFilter(List<FilterSpec> target, Object displayFieldObj, Object keywordObj) {
        if (displayFieldObj == null || keywordObj == null) {
            return;
        }
        String field = String.valueOf(displayFieldObj).trim();
        String keyword = String.valueOf(keywordObj).trim();
        if (field.isEmpty() || keyword.isEmpty()) {
            return;
        }
        if (!SAFE_COLUMN.matcher(field).matches()) {
            throw new BusinessException(400, "非法展示字段名: " + field);
        }
        FilterSpec spec = new FilterSpec();
        spec.setField(field);
        spec.setOp("like");
        spec.setValue(keyword);
        target.add(spec);
    }

    private void appendRowScopeFilter(List<FilterSpec> target, Object rawScope, Long datasetId) {
        if (!(rawScope instanceof Map<?, ?> scope)) {
            return;
        }
        Object fieldObj = scope.get("field");
        Object deptIdsObj = scope.get("deptIds");
        if (fieldObj == null || !(deptIdsObj instanceof List<?> deptIds) || deptIds.isEmpty()) {
            return;
        }
        String field = String.valueOf(fieldObj).trim();
        if (!SAFE_COLUMN.matcher(field).matches()) {
            throw new BusinessException(400, "非法行级权限字段名: " + field);
        }
        boolean includeNull = Boolean.TRUE.equals(scope.get("includeNull")) || isNullableGlobalScopeDataset(datasetId);
        FilterSpec spec = new FilterSpec();
        spec.setField(field);
        spec.setOp(includeNull ? "in_or_null" : "in");
        spec.setValue(deptIds);
        target.add(spec);
    }

    private boolean isNullableGlobalScopeDataset(Long datasetId) {
        if (datasetId == null || datasetId <= 0) {
            return false;
        }
        try {
            var ds = datasetService.getById(datasetId);
            if (ds == null) {
                return false;
            }
            String info = ds.getInfo() == null ? "" : ds.getInfo().toLowerCase(Locale.ROOT);
            String name = ds.getName() == null ? "" : ds.getName().toLowerCase(Locale.ROOT);
            return info.contains("role_group") || name.contains("role_group") || name.contains("角色组");
        } catch (Exception ex) {
            log.debug("判定数据集是否允许通用空部门记录失败，按严格隔离处理: datasetId={}, err={}", datasetId, ex.getMessage());
            return false;
        }
    }

    private static int clampInt(Object raw, int defaultVal, int min, int max) {
        if (raw == null) {
            return defaultVal;
        }
        try {
            int val = raw instanceof Number n ? n.intValue() : Integer.parseInt(String.valueOf(raw).trim());
            return Math.min(max, Math.max(min, val));
        } catch (NumberFormatException e) {
            return defaultVal;
        }
    }

    private static String buildComment(DwDatasetFieldMeta meta, DatasetFieldVO field) {
        if (meta == null) {
            return field.getName() != null ? field.getName() : "";
        }
        StringBuilder sb = new StringBuilder();
        if (meta.getDisplayName() != null && !meta.getDisplayName().isBlank()) {
            sb.append(meta.getDisplayName());
        }
        if (meta.getDescription() != null && !meta.getDescription().isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(" - ");
            }
            sb.append(meta.getDescription());
        }
        return sb.toString();
    }
}
