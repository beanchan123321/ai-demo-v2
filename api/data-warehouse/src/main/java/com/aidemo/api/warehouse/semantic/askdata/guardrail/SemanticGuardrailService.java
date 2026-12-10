package com.aidemo.api.warehouse.semantic.askdata.guardrail;

import com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient;
import com.aidemo.api.warehouse.semantic.compiler.MqlQuery;
import com.aidemo.api.warehouse.semantic.compiler.MqlValidator;
import com.aidemo.api.warehouse.semantic.compiler.SemanticQueryCompiler;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.api.warehouse.vo.QueryResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 语义层执行护栏与 Doris 只读执行封装：
 * 1. 加载 {@link SqlParamInjector.UserContext}；
 * 2. 通过 {@link BiSqlValidator} 二次校验 SQL（含物理表 AST 白名单）；
 * 3. 通过 {@link DorisReadOnlyJdbcClient} 参数化执行并透传 {@code traceId} 取消能力。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SemanticGuardrailService {

    private final BiSqlValidator biSqlValidator;
    private final SqlParamInjector sqlParamInjector;

    @Autowired(required = false)
    private DorisReadOnlyJdbcClient dorisReadOnlyJdbcClient;

    public SqlParamInjector.UserContext loadUserContext(Long userId) {
        if (userId == null || userId <= 0) {
            return null;
        }
        return sqlParamInjector.loadUser(userId);
    }

    public List<Map<String, Object>> executeParameterized(
            String sql,
            List<Object> params,
            String validationSql,
            String traceId) {
        return executeParameterized(sql, params, validationSql, null, traceId);
    }

    public List<Map<String, Object>> executeParameterized(
            String sql,
            List<Object> params,
            String validationSql,
            Set<String> allowedPhysicalTables,
            String traceId) {
        String targetSql = validationSql != null ? validationSql : sql;
        if (allowedPhysicalTables != null && !allowedPhysicalTables.isEmpty()) {
            biSqlValidator.validateWithAllowedTables(targetSql, allowedPhysicalTables);
        } else {
            biSqlValidator.validate(targetSql);
        }
        if (dorisReadOnlyJdbcClient == null) {
            throw new IllegalStateException("DorisReadOnlyJdbcClient 未初始化");
        }
        JdbcTemplate jdbc = dorisReadOnlyJdbcClient.getJdbcTemplate();
        DorisReadOnlyJdbcClient.setTraceId(traceId);
        try {
            Object[] args = params != null ? params.toArray() : new Object[0];
            return jdbc.queryForList(sql, args);
        } finally {
            DorisReadOnlyJdbcClient.clearTraceId();
        }
    }

    public List<QueryResponse.FieldMeta> extractFieldMeta(List<Map<String, Object>> rows) {
        return extractFieldMeta(rows, null);
    }

    public List<QueryResponse.FieldMeta> extractFieldMeta(
            List<Map<String, Object>> rows,
            MqlValidator.ValidatedMqlContext ctx) {
        if (ctx != null) {
            Map<String, QueryResponse.FieldMeta> metaMap = new LinkedHashMap<>();
            if (ctx.mql().getDimensions() != null) {
                for (MqlQuery.DimensionRef d : ctx.mql().getDimensions()) {
                    if (d == null || d.getCode() == null) {
                        continue;
                    }
                    String code = d.getCode().trim();
                    SemDimension dim = ctx.resolvedDimensionsByCode().get(code);
                    String dt = (dim != null && dim.getDataType() != null) ? dim.getDataType().toUpperCase(Locale.ROOT) : "STRING";
                    String label = (dim != null && dim.getName() != null) ? dim.getName() : code;
                    metaMap.put(code, new QueryResponse.FieldMeta(code, dt, label));
                }
            }
            String compareType = (ctx.mql().getCompare() != null && ctx.mql().getCompare().getType() != null
                    && !"NONE".equalsIgnoreCase(ctx.mql().getCompare().getType().trim()))
                    ? ctx.mql().getCompare().getType().trim().toLowerCase(Locale.ROOT) : null;
            String calcMode = (ctx.mql().getCompare() != null && ctx.mql().getCompare().getCalcMode() != null)
                    ? ctx.mql().getCompare().getCalcMode().trim().toUpperCase(Locale.ROOT) : "RATE";
            for (SemMetric m : ctx.requestedMetrics()) {
                String code = m.getCode();
                String label = m.getName() != null ? m.getName() : code;
                metaMap.put(code, new QueryResponse.FieldMeta(code, "NUMBER", label));
                if (compareType != null) {
                    metaMap.put(code + "_prev", new QueryResponse.FieldMeta(code + "_prev", "NUMBER", label + "(上期)"));
                    String suffix = "DIFF".equals(calcMode) ? "_diff" : "_rate";
                    String colName = code + "_" + compareType + suffix;
                    metaMap.put(colName, new QueryResponse.FieldMeta(colName, "NUMBER", label + ("DIFF".equals(calcMode) ? "(差值)" : "(变化率)")));
                }
            }
            if (!metaMap.isEmpty()) {
                return new ArrayList<>(metaMap.values());
            }
        }
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<QueryResponse.FieldMeta> meta = new ArrayList<>();
        for (Map.Entry<String, Object> entry : rows.get(0).entrySet()) {
            String type = entry.getValue() instanceof Number ? "NUMBER" : "STRING";
            meta.add(new QueryResponse.FieldMeta(entry.getKey(), type, entry.getKey()));
        }
        return meta;
    }

    public List<Map<String, Object>> executeCompiled(
            SemanticQueryCompiler.CompiledSqlResult compiled,
            String traceId) {
        return executeParameterized(
                compiled.sql(), compiled.params(), compiled.validationSql(),
                compiled.allowedPhysicalTables(), traceId);
    }
}
