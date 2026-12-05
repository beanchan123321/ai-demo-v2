package com.aidemo.api.warehouse.controller;

import com.aidemo.api.warehouse.entity.DwDatasetDigest;
import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.entity.DwDatasetRecommend;
import com.aidemo.api.warehouse.enums.SemanticRole;
import com.aidemo.api.warehouse.service.AiDataQueryService;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.service.DatasetGroupService;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.vo.AggregateSpec;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.api.warehouse.vo.DatasetGroupVO;
import com.aidemo.api.warehouse.vo.DatasetTableVO;
import com.aidemo.api.warehouse.vo.FilterSpec;
import com.aidemo.api.warehouse.vo.GroupBySpec;
import com.aidemo.api.warehouse.vo.OrderBySpec;
import com.aidemo.api.warehouse.vo.QueryRequest;
import com.aidemo.api.warehouse.vo.QueryResponse;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
    private static final Pattern PHYSICAL_TABLE = Pattern.compile("^[A-Za-z_][A-Za-z0-9_$.]*$");
    private static final Set<String> ALLOWED_AGG_FUNCTIONS = Set.of("COUNT", "SUM", "AVG", "MIN", "MAX");
    private static final Set<String> ALLOWED_TIME_TRUNCS = Set.of("day", "week", "month", "quarter", "year");
    private static final ObjectMapper JSON = new ObjectMapper();
    /** 字段解释优先级：AI 语义 > 数据集字段名 > 原始物理列名 */
    static final String FIELD_PRIORITY = "AI_DISPLAY_NAME_OR_DESCRIPTION > DATASET_FIELD_NAME > ORIGIN_COLUMN";
    /** 语义角色来源：数据侧声明 */
    static final String ROLE_SOURCE_DECLARED = "DECLARED";
    /** 语义角色来源：按字段类型/分组推断（未声明时的兜底） */
    static final String ROLE_SOURCE_INFERRED = "INFERRED";

    private final DatasetService datasetService;
    private final DatasetGroupService datasetGroupService;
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
        item.put("semanticRole", resolveSemanticRole(colName, f, meta));
        item.put("roleSource", resolveRoleSource(meta));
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
     * 统一数据集认知（Agent / Ontology 共用）：
     * 一次返回「数据集元数据 + 业务摘要 + 推荐维度/过滤/指标 + 物理字段与 AI 字段语义」，
     * 解决此前 dw_dataset_list / _digest / _schema / _recommend / _fields 五次调用口径不一致的问题。
     *
     * <p>入参：{@code datasetId} 或 {@code datasetOrTable=ds:<id>} 精确取单个数据集；
     * 否则按 {@code keyword/pageNum/pageSize} 分页列举当前可见数据集。
     * {@code includeFields=false} 时只返回数据集级卡片（供 Agent 做数据集匹配，避免上下文膨胀）。
     */
    @PostMapping("/dataset-catalog")
    public Result<Map<String, Object>> datasetCatalog(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> req = body == null ? Map.of() : body;
        Long datasetId = optionalDatasetId(req.get("datasetOrTable"), req.get("datasetId"));
        boolean includeFields = !"false".equalsIgnoreCase(String.valueOf(req.getOrDefault("includeFields", "true")));
        int pageNum = clampInt(req.get("pageNum"), 1, 1, 10000);
        int pageSize = clampInt(req.get("pageSize"), 50, 1, 200);
        String keyword = req.get("keyword") == null ? null : String.valueOf(req.get("keyword")).trim();
        if (keyword != null && keyword.isEmpty()) {
            keyword = null;
        }

        Map<Long, String> groupNames = groupNameIndex();
        List<Map<String, Object>> datasets = new ArrayList<>();
        long total;
        if (datasetId != null) {
            DatasetTableVO ds = datasetService.getById(datasetId);
            datasets.add(buildDatasetCard(ds, includeFields, groupNames));
            total = 1L;
        } else {
            PageResult<DatasetTableVO> page = datasetService.page(null, keyword, pageNum, pageSize);
            if (page != null && page.getRecords() != null) {
                for (DatasetTableVO ds : page.getRecords()) {
                    datasets.add(buildDatasetCard(ds, includeFields, groupNames));
                }
            }
            total = page != null && page.getTotal() != null ? page.getTotal() : datasets.size();
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", total);
        out.put("pageNum", pageNum);
        out.put("pageSize", pageSize);
        out.put("includeFields", includeFields);
        out.put("fieldPriority", FIELD_PRIORITY);
        out.put("datasets", datasets);
        return Result.success(out);
    }

    private Map<String, Object> buildDatasetCard(DatasetTableVO ds, boolean includeFields,
                                                 Map<Long, String> groupNames) {
        Long datasetId = ds.getId();
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("datasetId", datasetId == null ? null : String.valueOf(datasetId));
        card.put("name", ds.getName());
        card.put("physicalTable", resolvePhysicalTable(ds));
        card.put("groupId", ds.getGroupId() == null ? null : String.valueOf(ds.getGroupId()));
        card.put("groupName", ds.getGroupId() == null ? null : groupNames.get(ds.getGroupId()));
        card.put("type", ds.getType());
        card.put("dorisSync", ds.getDorisSync());
        if (datasetId == null) {
            return card;
        }
        try {
            DwDatasetDigest digest = dataIntelligenceService.getDigest(datasetId);
            if (digest != null) {
                card.put("summary", digest.getSummary());
                card.put("dataDomain", digest.getDataDomain());
                card.put("timeRange", digest.getTimeRange());
                card.put("updateFrequency", digest.getUpdateFrequency());
                card.put("rowCountEstimate", digest.getRowCountEstimate());
            }
        } catch (Exception ex) {
            log.debug("读取数据集摘要失败，降级为无摘要: datasetId={}, err={}", datasetId, ex.getMessage());
        }
        try {
            DwDatasetRecommend recommend = dataIntelligenceService.getRecommend(datasetId);
            if (recommend != null) {
                card.put("recommendedTimeField", recommend.getRecommendedTimeField());
                card.put("recommendedFilters", parseJsonArray(recommend.getRecommendedFilters()));
                card.put("recommendedDimensions", parseJsonArray(recommend.getRecommendedDimensions()));
                card.put("recommendedMetrics", parseJsonArray(recommend.getRecommendedMetrics()));
            }
        } catch (Exception ex) {
            log.debug("读取数据集推荐失败，降级为无推荐: datasetId={}, err={}", datasetId, ex.getMessage());
        }
        if (includeFields) {
            card.put("fields", buildFieldCards(datasetId));
        }
        return card;
    }

    private List<Map<String, Object>> buildFieldCards(Long datasetId) {
        List<DatasetFieldVO> fields = datasetService.getFields(datasetId);
        if (fields == null || fields.isEmpty()) {
            return List.of();
        }
        Map<String, DwDatasetFieldMeta> metaByCol = indexMetasByColumn(dataIntelligenceService.getFieldMetas(datasetId));
        List<Map<String, Object>> cards = new ArrayList<>();
        for (DatasetFieldVO f : fields) {
            String colName = firstNonBlank(f.getOriginName(), f.getName());
            if (colName == null) {
                continue;
            }
            DwDatasetFieldMeta meta = metaByCol.get(colName.toLowerCase(Locale.ROOT));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", colName);
            // 优先级：AI displayName > 数据集字段名（中文别名）> 原始列名
            item.put("displayName", resolveDisplayName(colName, f, meta));
            item.put("description", meta != null && notBlank(meta.getDescription()) ? meta.getDescription() : "");
            item.put("type", f.getType() != null ? f.getType() : "STRING");
            item.put("semanticType", resolveSemanticType(colName, f, meta));
            item.put("semanticRole", resolveSemanticRole(colName, f, meta));
            item.put("roleSource", resolveRoleSource(meta));
            item.put("primaryKey", Integer.valueOf(1).equals(f.getIsPrimary()));
            if (meta != null) {
                item.put("enumValues", meta.getEnumValues());
                item.put("sensitive", Integer.valueOf(1).equals(meta.getIsSensitive()));
            }
            cards.add(item);
        }
        return cards;
    }

    private static String resolveDisplayName(String colName, DatasetFieldVO field, DwDatasetFieldMeta meta) {
        if (meta != null && notBlank(meta.getDisplayName())) {
            return meta.getDisplayName().trim();
        }
        if (notBlank(field.getName()) && !field.getName().equalsIgnoreCase(colName)) {
            return field.getName().trim();
        }
        return colName;
    }

    /** 时间列命名特征：time/date/timestamp/ts 结尾、_at 结尾，或中文「时间/日期」 */
    private static final java.util.regex.Pattern TIME_COLUMN_NAME = java.util.regex.Pattern.compile(
            "(^|_)(time|date|datetime|timestamp|ts)$|time$|date$|_at$|时间|日期",
            java.util.regex.Pattern.CASE_INSENSITIVE);
    /** 耗时/时长类列虽以 time 结尾，但语义是指标而不是时间轴 */
    private static final java.util.regex.Pattern DURATION_NAME = java.util.regex.Pattern.compile(
            "duration|elapsed|latency|cost|耗时|时长|用时", java.util.regex.Pattern.CASE_INSENSITIVE);
    /** 标识类列（主键/外键）即使被标成量化列，也不能当指标 */
    private static final java.util.regex.Pattern ID_LIKE_COLUMN = java.util.regex.Pattern.compile(
            "(^|_)id$|_id$|^id$", java.util.regex.Pattern.CASE_INSENSITIVE);
    /** 只有数值型物理列才可能是指标；text/varchar 等即使被标成量化列也只能是维度 */
    private static final java.util.regex.Pattern NUMERIC_TYPE = java.util.regex.Pattern.compile(
            "^(?:tinyint|smallint|mediumint|int|integer|bigint|long|short|byte|float|double|real|decimal|numeric|number|money|unsigned.*|signed.*)$",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * 字段语义角色：<b>声明优先，推断兜底</b>。
     *
     * <p>声明值来自 {@code dw_dataset_field_meta.semantic_role}，能表达推断做不到的
     * 人员列 / 路径列 / 模块列；未声明时退回 {@link #resolveSemanticType}，
     * 枚举字段（有 enum_values）优先标为 ENUM。
     */
    static String resolveSemanticRole(String colName, DatasetFieldVO field, DwDatasetFieldMeta meta) {
        SemanticRole declared = SemanticRole.of(meta == null ? null : meta.getSemanticRole());
        if (declared != null) {
            return declared.name();
        }
        if (meta != null && notBlank(meta.getEnumValues())) {
            return SemanticRole.ENUM.name();
        }
        return resolveSemanticType(colName, field, meta);
    }

    /** 语义角色来源：有合法声明为 DECLARED，否则 INFERRED。 */
    static String resolveRoleSource(DwDatasetFieldMeta meta) {
        return SemanticRole.of(meta == null ? null : meta.getSemanticRole()) != null
                ? ROLE_SOURCE_DECLARED : ROLE_SOURCE_INFERRED;
    }

    /**
     * 字段语义类型：TIME / METRIC / DIMENSION。
     *
     * <p>历史实现只看 {@code group_type}（q=量化、d=维度），于是时间列被当成普通维度、
     * {@code user_id} 这类标识列被当成指标，Agent 拿到的「AI 字段语义」与实际语义不符。
     * 这里按「物理类型 → 列名/中文名 → 分组类型」的顺序推断，并显式排除耗时类与标识类误判。
     */
    static String resolveSemanticType(String colName, DatasetFieldVO field, DwDatasetFieldMeta meta) {
        String type = field == null || field.getType() == null ? "" : field.getType().toUpperCase(Locale.ROOT);
        if (type.contains("DATE") || type.contains("TIME")) {
            return "TIME";
        }
        String displayName = meta == null || meta.getDisplayName() == null ? "" : meta.getDisplayName();
        boolean durationLike = DURATION_NAME.matcher(colName == null ? "" : colName).find()
                || DURATION_NAME.matcher(displayName).find();
        if (!durationLike && colName != null && TIME_COLUMN_NAME.matcher(colName).find()) {
            return "TIME";
        }
        if (field == null || !"q".equalsIgnoreCase(field.getGroupType())) {
            return "DIMENSION";
        }
        if (Integer.valueOf(1).equals(field.getIsPrimary())
                || (colName != null && ID_LIKE_COLUMN.matcher(colName).find())) {
            return "DIMENSION";
        }
        String baseType = type.contains("(") ? type.substring(0, type.indexOf('(')).trim() : type;
        if (!NUMERIC_TYPE.matcher(baseType).matches()) {
            return "DIMENSION";
        }
        return "METRIC";
    }

    /**
     * 物理表名：优先 dorisTable；其次 info JSON 的 table/tableName/dorisTable/targetTable；
     * 最后回退到数据集名称括号中的标识符（历史数据集把表名写进名称）。
     */
    static String resolvePhysicalTable(DatasetTableVO ds) {
        if (ds == null) {
            return null;
        }
        if (notBlank(ds.getDorisTable())) {
            return ds.getDorisTable().trim();
        }
        String info = ds.getInfo();
        if (notBlank(info)) {
            try {
                JsonNode node = JSON.readTree(info);
                for (String key : new String[]{"table", "tableName", "dorisTable", "targetTable", "sourceTable"}) {
                    JsonNode value = node.get(key);
                    if (value != null && value.isTextual() && notBlank(value.asText())) {
                        return value.asText().trim();
                    }
                }
            } catch (Exception ex) {
                log.debug("解析数据集 info 失败，改用名称推断物理表: id={}, err={}", ds.getId(), ex.getMessage());
            }
        }
        String name = ds.getName();
        if (notBlank(name)) {
            int left = name.indexOf('（');
            int right = name.indexOf('）', left + 1);
            if (left >= 0 && right > left) {
                String candidate = name.substring(left + 1, right).trim();
                if (PHYSICAL_TABLE.matcher(candidate).matches()) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private Map<Long, String> groupNameIndex() {
        Map<Long, String> index = new LinkedHashMap<>();
        try {
            collectGroupNames(datasetGroupService.tree(), index);
        } catch (Exception ex) {
            log.debug("读取数据集分组名称失败，降级为仅返回 groupId: err={}", ex.getMessage());
        }
        return index;
    }

    private static void collectGroupNames(List<DatasetGroupVO> nodes, Map<Long, String> index) {
        if (nodes == null || nodes.isEmpty()) {
            return;
        }
        for (DatasetGroupVO node : nodes) {
            if (node == null) {
                continue;
            }
            if (node.getId() != null && notBlank(node.getName())) {
                index.put(node.getId(), node.getName());
            }
            collectGroupNames(node.getChildren(), index);
        }
    }

    /** 兼容 datasetOrTable=ds:<id> / datasetId=123 / datasetId="123" 三种入参；缺省返回 null 表示列举模式 */
    static Long optionalDatasetId(Object datasetOrTable, Object datasetId) {
        if (datasetOrTable != null && notBlank(String.valueOf(datasetOrTable))) {
            String text = String.valueOf(datasetOrTable).trim();
            if (text.toLowerCase(Locale.ROOT).startsWith(DS_PREFIX)) {
                return parseDatasetId(text);
            }
        }
        Object raw = datasetOrTable != null && notBlank(String.valueOf(datasetOrTable)) ? datasetOrTable : datasetId;
        if (raw == null || !notBlank(String.valueOf(raw))) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        if (text.toLowerCase(Locale.ROOT).startsWith(DS_PREFIX)) {
            text = text.substring(DS_PREFIX.length()).trim();
        }
        try {
            long id = Long.parseLong(text);
            if (id <= 0) {
                throw new BusinessException(400, "非法的数据集 ID: " + text);
            }
            return id;
        } catch (NumberFormatException e) {
            throw new BusinessException(400, "非法的数据集 ID: " + text);
        }
    }

    private static List<Object> parseJsonArray(String raw) {
        if (!notBlank(raw)) {
            return List.of();
        }
        try {
            JsonNode node = JSON.readTree(raw);
            if (node.isArray()) {
                List<Object> values = new ArrayList<>();
                node.forEach(item -> values.add(item.isTextual() ? item.asText() : item));
                return values;
            }
            if (node.isTextual()) {
                return List.of(node.asText());
            }
        } catch (Exception ignored) {
            // 非 JSON 时按逗号分隔兜底
        }
        List<Object> values = new ArrayList<>();
        for (String part : raw.split("[,，]")) {
            if (notBlank(part)) {
                values.add(part.trim());
            }
        }
        return values;
    }

    private static String firstNonBlank(String first, String second) {
        if (notBlank(first)) {
            return first.trim();
        }
        return notBlank(second) ? second.trim() : null;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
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
