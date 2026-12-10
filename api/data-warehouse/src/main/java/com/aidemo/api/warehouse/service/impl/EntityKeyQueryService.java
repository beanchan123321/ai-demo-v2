package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.service.AiDataQueryService;
import com.aidemo.api.warehouse.vo.EntityQueryDtos;
import com.aidemo.api.warehouse.vo.FieldSpec;
import com.aidemo.api.warehouse.vo.FilterSpec;
import com.aidemo.api.warehouse.vo.QueryRequest;
import com.aidemo.api.warehouse.vo.QueryResponse;
import com.aidemo.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 实体主键参数化查询：按 Ontology 解析出的物理主键列，对 Doris 做 {@code WHERE pk IN (?,…)} 查询，
 * 主键超过 {@value #BATCH_SIZE} 自动分批并合并结果。
 *
 * <p>安全：列名/表名只接受白名单（数据集字段集合 + 标识符正则），主键值与行级范围值全部走 `?` 占位符；
 * 数据集未物化到 Doris 时回退到现有 {@link AiDataQueryService}（转义 IN，同 preview-objects 口径）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EntityKeyQueryService {

    /** 单批主键上限（需求固定 500）。 */
    public static final int BATCH_SIZE = 500;
    private static final int DEFAULT_TOP_N = 5;
    private static final int MAX_TOP_N = 50;
    private static final int MAX_COLUMNS = 100;
    private static final int FALLBACK_LIMIT = 1000;
    private static final String DS_PREFIX = "ds:";
    private static final Pattern IDENT = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]{0,127}$");
    private static final Pattern PHYSICAL_TABLE = Pattern.compile("^[A-Za-z_][A-Za-z0-9_$]*(\\.[A-Za-z_][A-Za-z0-9_$]*)?$");

    private final DwDatasetTableMapper tableMapper;
    private final DwDatasetFieldMapper fieldMapper;
    private final DorisReadOnlyJdbcClient dorisClient;
    private final AiDataQueryService aiDataQueryService;

    public EntityQueryDtos.EntityQueryResult query(EntityQueryDtos.EntityQueryReq req) {
        long datasetId = parseDatasetId(req.datasetOrTable());
        DwDatasetTable table = tableMapper.selectById(datasetId);
        if (table == null) {
            throw new BusinessException(404, "数据集不存在: " + datasetId);
        }
        Set<String> columns = allowedColumns(fieldMapper.selectByTableId(datasetId));
        String pk = requireColumn(columns, req.pkField(), "主键列");
        List<String> selectCols = resolveSelectColumns(columns, req.fields(), pk);
        List<String> ids = distinctNonBlank(req.entityIds());
        if (ids.isEmpty()) {
            throw new BusinessException(400, "entityIds 不能为空");
        }
        EntityQueryDtos.RowScope scope = normalizeScope(req.rowScope(), columns);
        int topN = req.topN() == null ? DEFAULT_TOP_N : Math.max(1, Math.min(req.topN(), MAX_TOP_N));

        boolean viaDoris = table.getDorisTable() != null && !table.getDorisTable().isBlank();
        List<Map<String, Object>> rows = new ArrayList<>();
        int batches = 0;
        for (int from = 0; from < ids.size(); from += BATCH_SIZE) {
            List<String> batch = ids.subList(from, Math.min(ids.size(), from + BATCH_SIZE));
            rows.addAll(viaDoris
                    ? queryBatchDoris(table.getDorisTable().trim(), selectCols, pk, batch, scope)
                    : queryBatchFallback(datasetId, selectCols, pk, batch, scope));
            batches++;
        }
        Set<String> matched = new LinkedHashSet<>();
        for (Map<String, Object> row : rows) {
            Object v = valueIgnoreCase(row, pk);
            if (v != null) {
                matched.add(String.valueOf(v));
            }
        }
        List<Map<String, Object>> top = rows.subList(0, Math.min(topN, rows.size()));
        return new EntityQueryDtos.EntityQueryResult(rows, rows.size(), ids.size(), matched.size(),
                Math.max(0, ids.size() - matched.size()), batches, List.copyOf(top), viaDoris,
                java.time.Instant.now().toString());
    }

    private List<Map<String, Object>> queryBatchDoris(String dorisTable, List<String> cols, String pk,
                                                     List<String> batch, EntityQueryDtos.RowScope scope) {
        if (!PHYSICAL_TABLE.matcher(dorisTable).matches()) {
            throw new BusinessException(400, "Doris 物理表名非法: " + dorisTable);
        }
        StringBuilder sql = new StringBuilder("SELECT ");
        for (int i = 0; i < cols.size(); i++) {
            sql.append(i == 0 ? "" : ", ").append(quote(cols.get(i)));
        }
        sql.append(" FROM ").append(dorisTable).append(" WHERE ").append(quote(pk))
                .append(" IN (").append(placeholders(batch.size())).append(')');
        List<Object> args = new ArrayList<>(batch);
        if (scope != null) {
            appendScope(sql, args, scope);
        }
        JdbcTemplate jdbc = dorisClient.getJdbcTemplate();
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    private static void appendScope(StringBuilder sql, List<Object> args, EntityQueryDtos.RowScope scope) {
        String col = quote(scope.field());
        sql.append(" AND (").append(col).append(" IN (").append(placeholders(scope.values().size())).append(')');
        args.addAll(scope.values());
        if (scope.includeNull()) {
            sql.append(" OR ").append(col).append(" IS NULL");
        }
        sql.append(')');
    }

    private List<Map<String, Object>> queryBatchFallback(long datasetId, List<String> cols, String pk,
                                                         List<String> batch, EntityQueryDtos.RowScope scope) {
        QueryRequest qr = new QueryRequest();
        qr.setDatasetId(datasetId);
        List<FieldSpec> fields = new ArrayList<>();
        for (String c : cols) {
            FieldSpec fs = new FieldSpec();
            fs.setName(c);
            fields.add(fs);
        }
        qr.setFields(fields);
        List<FilterSpec> filters = new ArrayList<>();
        FilterSpec in = new FilterSpec();
        in.setField(pk);
        in.setOp("in");
        in.setValue(new ArrayList<Object>(batch));
        filters.add(in);
        if (scope != null) {
            FilterSpec sc = new FilterSpec();
            sc.setField(scope.field());
            sc.setOp(scope.includeNull() ? "in_or_null" : "in");
            sc.setValue(new ArrayList<Object>(scope.values()));
            filters.add(sc);
        }
        qr.setFilters(filters);
        qr.setLimit(FALLBACK_LIMIT);
        QueryResponse resp = aiDataQueryService.query(qr);
        return resp.getData() == null ? List.of() : resp.getData();
    }

    private static Set<String> allowedColumns(List<DwDatasetField> fields) {
        Set<String> out = new LinkedHashSet<>();
        if (fields == null) {
            return out;
        }
        for (DwDatasetField f : fields) {
            String col = f.getOriginName() != null && !f.getOriginName().isBlank() ? f.getOriginName() : f.getName();
            if (col != null && IDENT.matcher(col.trim()).matches()) {
                out.add(col.trim());
            }
        }
        return out;
    }

    private static String requireColumn(Set<String> allowed, String raw, String label) {
        String candidate = raw == null ? "" : raw.trim();
        for (String col : allowed) {
            if (col.equalsIgnoreCase(candidate)) {
                return col;
            }
        }
        throw new BusinessException(400, label + "不在数据集字段范围内: " + candidate);
    }

    private static List<String> resolveSelectColumns(Set<String> allowed, List<String> requested, String pk) {
        Set<String> out = new LinkedHashSet<>();
        out.add(pk);
        if (requested == null || requested.isEmpty()) {
            out.addAll(allowed);
        } else {
            for (String r : requested) {
                out.add(requireColumn(allowed, r, "返回列"));
            }
        }
        if (out.size() > MAX_COLUMNS) {
            throw new BusinessException(400, "返回列数量超过上限 " + MAX_COLUMNS);
        }
        return new ArrayList<>(out);
    }

    private static EntityQueryDtos.RowScope normalizeScope(EntityQueryDtos.RowScope scope, Set<String> allowed) {
        if (scope == null || scope.field() == null || scope.values() == null || scope.values().isEmpty()) {
            return null;
        }
        String col = requireColumn(allowed, scope.field(), "行级范围列");
        return new EntityQueryDtos.RowScope(col, List.copyOf(scope.values()), scope.includeNull());
    }

    private static List<String> distinctNonBlank(List<String> raw) {
        Set<String> out = new LinkedHashSet<>();
        if (raw != null) {
            for (String s : raw) {
                if (s != null && !s.isBlank()) {
                    out.add(s.trim());
                }
            }
        }
        return new ArrayList<>(out);
    }

    private static Object valueIgnoreCase(Map<String, Object> row, String key) {
        if (row.containsKey(key)) {
            return row.get(key);
        }
        for (Map.Entry<String, Object> e : row.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(key)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static String placeholders(int n) {
        return "?,".repeat(n - 1) + "?";
    }

    private static String quote(String ident) {
        return "`" + ident + "`";
    }

    static long parseDatasetId(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (!text.toLowerCase(Locale.ROOT).startsWith(DS_PREFIX)) {
            throw new BusinessException(400, "datasetOrTable 必须使用 ds:<datasetId> 格式: " + text);
        }
        try {
            long id = Long.parseLong(text.substring(DS_PREFIX.length()).trim());
            if (id <= 0) {
                throw new BusinessException(400, "非法的数据集 ID: " + text);
            }
            return id;
        } catch (NumberFormatException ex) {
            throw new BusinessException(400, "非法的数据集 ID: " + text);
        }
    }
}
