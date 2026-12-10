package com.aidemo.api.warehouse.semantic.compiler;

import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 确定性 Doris SQL 编译器：
 * 1. 同模型多派生指标编译为条件聚合（CASE WHEN），避免互斥过滤条件冲突；
 * 2. 跨模型 Multi-fact 编译为独立 CTE 预聚合 + 公共维度 COALESCE JOIN，彻底防扇出；
 * 3. RATIO 指标强制包裹 NULLIF(..., 0) 防除零；
 * 4. RLS 行级权限与模型默认过滤条件强制下推至最内层 CTE WHERE；
 * 5. 编译产物经 BiSqlValidator（JSqlParser AST）二次复核。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SemanticQueryCompiler {

    private static final Pattern METRIC_PLACEHOLDER = Pattern.compile("\\$\\{([a-zA-Z_]\\w{0,63})}");
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final BiSqlValidator biSqlValidator;

    public record CompiledSqlResult(
            String sql,
            List<Object> params,
            String validationSql,
            List<String> involvedModelCodes,
            boolean multiFactCte,
            Set<String> allowedPhysicalTables
    ) {
        public CompiledSqlResult(String sql, List<Object> params, String validationSql,
                                 List<String> involvedModelCodes, boolean multiFactCte) {
            this(sql, params, validationSql, involvedModelCodes, multiFactCte, Set.of());
        }
    }

    public CompiledSqlResult compile(MqlValidator.ValidatedMqlContext ctx, SqlParamInjector.UserContext userCtx) {
        List<Object> params = new ArrayList<>();
        String sql;
        boolean multiFact = ctx.multiFactRequired();

        MqlQuery mql = ctx.mql();
        boolean hasCompare = mql.getCompare() != null
                && mql.getCompare().getType() != null
                && !"NONE".equalsIgnoreCase(mql.getCompare().getType().trim())
                && mql.getTimeRange() != null
                && mql.getTimeRange().getStart() != null
                && mql.getTimeRange().getEnd() != null;

        if (multiFact) {
            sql = compileMultiFactCte(ctx, userCtx, params);
        } else if (hasCompare) {
            sql = compileSingleModelWithCompare(ctx, userCtx, params);
        } else {
            sql = compileSingleModel(ctx, userCtx, params, 0);
        }

        String validationSql = buildValidationSql(sql, params);
        Set<String> allowedTables = Set.copyOf(ctx.physicalTablesByModelId().values());
        biSqlValidator.validateWithAllowedTables(validationSql, allowedTables);

        List<String> modelCodes = ctx.modelsById().values().stream().map(SemModel::getCode).toList();
        log.debug("[SemanticCompiler] 编译成功: multiFact={}, models={}, paramCount={}",
                multiFact, modelCodes, params.size());
        return new CompiledSqlResult(sql, params, validationSql, modelCodes, multiFact, allowedTables);
    }

    // -------------------------------------------------------------------------
    // 1. 单模型编译（含多派生指标 CASE WHEN 与 RATIO NULLIF）
    // -------------------------------------------------------------------------

    private String compileSingleModel(
            MqlValidator.ValidatedMqlContext ctx,
            SqlParamInjector.UserContext userCtx,
            List<Object> params,
            int periodShiftSign) {
        SemModel model = ctx.modelsById().values().iterator().next();
        String table = ctx.physicalTablesByModelId().get(model.getId());
        MqlQuery mql = ctx.mql();

        StringBuilder sb = new StringBuilder("SELECT ");
        List<String> selectCols = new ArrayList<>();
        List<String> groupByCols = new ArrayList<>();

        appendDimensionProjections(ctx, model.getId(), selectCols, groupByCols, false, 0, null, null);
        appendMetricProjections(ctx, model.getId(), selectCols);

        sb.append(String.join(", ", selectCols));
        sb.append(" FROM ").append(quoteTable(table));

        List<String> whereClauses = buildInnerWhereClauses(ctx, model, userCtx, params, periodShiftSign);
        if (!whereClauses.isEmpty()) {
            sb.append(" WHERE ").append(String.join(" AND ", whereClauses));
        }
        if (!groupByCols.isEmpty()) {
            sb.append(" GROUP BY ").append(String.join(", ", groupByCols));
        }
        appendHavingAndOrderAndLimit(mql, ctx, sb, params);
        return sb.toString();
    }

    // -------------------------------------------------------------------------
    // 2. 单模型同环比编译（MOM / YOY / WOW）
    // -------------------------------------------------------------------------

    private String compileSingleModelWithCompare(
            MqlValidator.ValidatedMqlContext ctx,
            SqlParamInjector.UserContext userCtx,
            List<Object> params) {
        MqlQuery mql = ctx.mql();
        String compareType = mql.getCompare().getType().trim().toUpperCase(Locale.ROOT);
        String calcMode = mql.getCompare().getCalcMode() != null
                ? mql.getCompare().getCalcMode().trim().toUpperCase(Locale.ROOT) : "RATE";
        Long dayDelta = computeCompareDayDelta(mql, compareType);

        List<Object> currParams = new ArrayList<>();
        String currSql = compileSingleModelBodyWithoutTail(ctx, userCtx, currParams, 0, compareType, dayDelta);
        List<Object> prevParams = new ArrayList<>();
        String prevSql = compileSingleModelBodyWithoutTail(ctx, userCtx, prevParams, -1, compareType, dayDelta);

        params.addAll(currParams);
        params.addAll(prevParams);

        StringBuilder sb = new StringBuilder();
        sb.append("WITH cte_curr AS (").append(currSql).append("), ");
        sb.append("cte_prev AS (").append(prevSql).append(") ");
        sb.append("SELECT ");

        List<String> outCols = new ArrayList<>();
        List<String> joinKeys = new ArrayList<>();
        if (mql.getDimensions() != null) {
            for (MqlQuery.DimensionRef d : mql.getDimensions()) {
                String code = d.getCode().trim();
                outCols.add("COALESCE(cte_curr.`" + code + "`, cte_prev.`" + code + "`) AS `" + code + "`");
                joinKeys.add("cte_curr.`" + code + "` = cte_prev.`" + code + "`");
            }
        }
        for (SemMetric m : ctx.requestedMetrics()) {
            String alias = resolveMetricAlias(mql, m);
            String cCol = "cte_curr.`" + alias + "`";
            String pCol = "cte_prev.`" + alias + "`";
            boolean isRatio = "RATIO".equalsIgnoreCase(m.getMetricType());
            outCols.add(cCol + " AS `" + alias + "`");
            outCols.add(pCol + " AS `" + alias + "_prev`");
            if ("DIFF".equals(calcMode)) {
                String diffExpr = isRatio
                        ? "(" + cCol + " - " + pCol + ")"
                        : "(COALESCE(" + cCol + ", 0) - COALESCE(" + pCol + ", 0))";
                outCols.add(diffExpr + " AS `" + alias + "_" + compareType.toLowerCase(Locale.ROOT) + "_diff`");
            } else {
                String rateExpr = isRatio
                        ? "ROUND((" + cCol + " - " + pCol + ") / NULLIF(" + pCol + ", 0), 4)"
                        : "ROUND((COALESCE(" + cCol + ", 0) - COALESCE(" + pCol + ", 0)) / NULLIF(" + pCol + ", 0), 4)";
                outCols.add(rateExpr + " AS `" + alias + "_" + compareType.toLowerCase(Locale.ROOT) + "_rate`");
            }
        }
        sb.append(String.join(", ", outCols));
        // 使用 FULL OUTER JOIN 保留「上期有值、本期归零(-100%)」的维度行，并通过 COALESCE 对齐维度列
        sb.append(" FROM cte_curr FULL OUTER JOIN cte_prev ON ");
        sb.append(joinKeys.isEmpty() ? "1 = 1" : String.join(" AND ", joinKeys));
        appendOuterHaving(mql, ctx, "cte_curr", sb, params);
        appendOrderAndLimitOnly(mql, ctx, sb);
        return sb.toString();
    }

    private String compileSingleModelBodyWithoutTail(
            MqlValidator.ValidatedMqlContext ctx,
            SqlParamInjector.UserContext userCtx,
            List<Object> params,
            int periodShiftSign,
            String compareType,
            Long dayDelta) {
        SemModel model = ctx.modelsById().values().iterator().next();
        String table = ctx.physicalTablesByModelId().get(model.getId());

        StringBuilder sb = new StringBuilder("SELECT ");
        List<String> selectCols = new ArrayList<>();
        List<String> groupByCols = new ArrayList<>();
        appendDimensionProjections(ctx, model.getId(), selectCols, groupByCols, false, periodShiftSign, compareType, dayDelta);
        appendMetricProjections(ctx, model.getId(), selectCols);
        sb.append(String.join(", ", selectCols));
        sb.append(" FROM ").append(quoteTable(table));

        List<String> whereClauses = buildInnerWhereClauses(ctx, model, userCtx, params, periodShiftSign);
        if (!whereClauses.isEmpty()) {
            sb.append(" WHERE ").append(String.join(" AND ", whereClauses));
        }
        if (!groupByCols.isEmpty()) {
            sb.append(" GROUP BY ").append(String.join(", ", groupByCols));
        }
        return sb.toString();
    }

    // -------------------------------------------------------------------------
    // 3. 跨模型 Multi-fact 防扇出 CTE 编译
    // -------------------------------------------------------------------------

    private String compileMultiFactCte(
            MqlValidator.ValidatedMqlContext ctx,
            SqlParamInjector.UserContext userCtx,
            List<Object> params) {
        MqlQuery mql = ctx.mql();
        List<SemModel> models = new ArrayList<>(ctx.modelsById().values());
        Map<Long, String> cteAliases = new LinkedHashMap<>();
        List<String> cteDefs = new ArrayList<>();

        int idx = 1;
        for (SemModel model : models) {
            String cteAlias = "cte_m" + idx++;
            cteAliases.put(model.getId(), cteAlias);
            String table = ctx.physicalTablesByModelId().get(model.getId());

            List<String> cteSelect = new ArrayList<>();
            List<String> cteGroup = new ArrayList<>();
            appendDimensionProjections(ctx, model.getId(), cteSelect, cteGroup, true, 0, null, null);
            appendModelInnerMetrics(ctx, model.getId(), cteSelect);

            StringBuilder cteSql = new StringBuilder("SELECT ");
            cteSql.append(String.join(", ", cteSelect));
            cteSql.append(" FROM ").append(quoteTable(table));

            List<String> innerWhere = buildInnerWhereClauses(ctx, model, userCtx, params, 0);
            if (!innerWhere.isEmpty()) {
                cteSql.append(" WHERE ").append(String.join(" AND ", innerWhere));
            }
            if (!cteGroup.isEmpty()) {
                cteSql.append(" GROUP BY ").append(String.join(", ", cteGroup));
            }
            cteDefs.add(cteAlias + " AS (" + cteSql + ")");
        }

        StringBuilder sb = new StringBuilder("WITH ");
        sb.append(String.join(", ", cteDefs));
        sb.append(" SELECT ");

        List<String> outerSelect = new ArrayList<>();
        List<String> dimCodes = collectRequestedDimCodes(mql);
        for (String dimCode : dimCodes) {
            List<String> refs = new ArrayList<>();
            for (SemModel model : models) {
                if (findDimensionInModel(ctx, model.getId(), dimCode) != null) {
                    refs.add(cteAliases.get(model.getId()) + ".`" + dimCode + "`");
                }
            }
            if (refs.size() == 1) {
                outerSelect.add(refs.get(0) + " AS `" + dimCode + "`");
            } else if (refs.size() > 1) {
                outerSelect.add("COALESCE(" + String.join(", ", refs) + ") AS `" + dimCode + "`");
            }
        }

        for (SemMetric m : ctx.requestedMetrics()) {
            String alias = resolveMetricAlias(mql, m);
            if ("RATIO".equalsIgnoreCase(m.getMetricType())) {
                String expr = compileCrossModelRatioExpr(m, ctx, cteAliases);
                outerSelect.add(expr + " AS `" + alias + "`");
            } else {
                String cteAlias = cteAliases.get(m.getModelId());
                outerSelect.add("COALESCE(" + cteAlias + ".`" + m.getCode() + "`, 0) AS `" + alias + "`");
            }
        }

        StringBuilder joinedSql = new StringBuilder("SELECT ");
        joinedSql.append(String.join(", ", outerSelect));
        String firstCte = cteAliases.get(models.get(0).getId());
        joinedSql.append(" FROM ").append(firstCte);

        for (int i = 1; i < models.size(); i++) {
            SemModel rightModel = models.get(i);
            String rightCte = cteAliases.get(rightModel.getId());
            List<String> onClauses = new ArrayList<>();
            for (String dimCode : dimCodes) {
                if (findDimensionInModel(ctx, rightModel.getId(), dimCode) == null) {
                    continue;
                }
                List<String> prevRefs = new ArrayList<>();
                for (int j = 0; j < i; j++) {
                    SemModel prevModel = models.get(j);
                    if (findDimensionInModel(ctx, prevModel.getId(), dimCode) != null) {
                        prevRefs.add(cteAliases.get(prevModel.getId()) + ".`" + dimCode + "`");
                    }
                }
                if (prevRefs.size() == 1) {
                    onClauses.add(prevRefs.get(0) + " = " + rightCte + ".`" + dimCode + "`");
                } else if (prevRefs.size() > 1) {
                    onClauses.add("COALESCE(" + String.join(", ", prevRefs) + ") = " + rightCte + ".`" + dimCode + "`");
                }
            }
            joinedSql.append(" FULL OUTER JOIN ").append(rightCte).append(" ON ");
            joinedSql.append(onClauses.isEmpty() ? "1 = 1" : String.join(" AND ", onClauses));
        }

        if (mql.getHaving() != null && !mql.getHaving().isEmpty()) {
            cteDefs.add("cte_joined AS (" + joinedSql + ")");
            sb.setLength(0);
            sb.append("WITH ").append(String.join(", ", cteDefs)).append(" SELECT * FROM cte_joined");
            appendOuterHaving(mql, ctx, "cte_joined", sb, params);
        } else {
            sb.append(joinedSql.substring("SELECT ".length()));
        }

        appendOrderAndLimitOnly(mql, ctx, sb);
        return sb.toString();
    }

    // -------------------------------------------------------------------------
    // Expression & Projection Helpers
    // -------------------------------------------------------------------------

    private void appendDimensionProjections(
            MqlValidator.ValidatedMqlContext ctx,
            Long modelId,
            List<String> selectCols,
            List<String> groupByCols,
            boolean allowSkipMissing,
            int periodShiftSign,
            String compareType,
            Long dayDelta) {
        MqlQuery mql = ctx.mql();
        String timeDimCode = mql.getTimeRange() != null ? mql.getTimeRange().getDimCode() : null;
        String granularity = mql.getTimeRange() != null ? mql.getTimeRange().getGranularity() : null;

        if (mql.getDimensions() == null) {
            return;
        }
        for (MqlQuery.DimensionRef d : mql.getDimensions()) {
            String code = d.getCode().trim();
            SemDimension dim = findDimensionInModel(ctx, modelId, code);
            if (dim == null) {
                if (allowSkipMissing) {
                    continue;
                }
                dim = ctx.resolvedDimensionsByCode().get(code);
            }
            if (dim == null) {
                continue;
            }
            String exprSql = quoteExpr(dim.getExpr());
            boolean isTimeBucket = timeDimCode != null && timeDimCode.equals(code);
            if (isTimeBucket && granularity != null && !granularity.isBlank()) {
                String truncated = "DATE_TRUNC(" + exprSql + ", '" + granularity.trim().toLowerCase(Locale.ROOT) + "')";
                String bucketExpr = applyPrevPeriodBucketShift(truncated, periodShiftSign, compareType, dayDelta);
                selectCols.add(bucketExpr + " AS `" + code + "`");
                groupByCols.add(bucketExpr);
            } else if (isTimeBucket && periodShiftSign != 0) {
                String shifted = applyPrevPeriodBucketShift(exprSql, periodShiftSign, compareType, dayDelta);
                selectCols.add(shifted + " AS `" + code + "`");
                groupByCols.add(shifted);
            } else {
                selectCols.add(exprSql + " AS `" + code + "`");
                groupByCols.add(exprSql);
            }
        }
    }

    private static String applyPrevPeriodBucketShift(
            String baseExpr, int periodShiftSign, String compareType, Long dayDelta) {
        if (periodShiftSign == 0 || compareType == null) {
            return baseExpr;
        }
        if (dayDelta != null && dayDelta > 0) {
            return "DAYS_ADD(" + baseExpr + ", " + dayDelta + ")";
        }
        return switch (compareType.trim().toUpperCase(Locale.ROOT)) {
            case "MOM" -> "MONTHS_ADD(" + baseExpr + ", 1)";
            case "YOY" -> "YEARS_ADD(" + baseExpr + ", 1)";
            case "WOW" -> "DAYS_ADD(" + baseExpr + ", 7)";
            default -> baseExpr;
        };
    }

    private static Long computeCompareDayDelta(MqlQuery mql, String compareType) {
        if (mql.getTimeRange() == null || mql.getTimeRange().getStart() == null) {
            return null;
        }
        String gran = mql.getTimeRange().getGranularity();
        if (gran == null || !"DAY".equalsIgnoreCase(gran.trim())) {
            return null;
        }
        if (!"MOM".equals(compareType) && !"YOY".equals(compareType)) {
            return null;
        }
        String rawStart = mql.getTimeRange().getStart().trim();
        LocalDate currStart = rawStart.length() <= 10
                ? LocalDate.parse(rawStart)
                : LocalDateTime.parse(rawStart, DATETIME_FMT).toLocalDate();
        LocalDate prevStart = "MOM".equals(compareType) ? currStart.minusMonths(1) : currStart.minusYears(1);
        return java.time.temporal.ChronoUnit.DAYS.between(prevStart, currStart);
    }

    private void appendMetricProjections(
            MqlValidator.ValidatedMqlContext ctx,
            Long modelId,
            List<String> selectCols) {
        MqlQuery mql = ctx.mql();
        for (SemMetric m : ctx.requestedMetrics()) {
            String alias = resolveMetricAlias(mql, m);
            String expr = compileMetricAggregateExpr(m, ctx, new LinkedHashSet<>());
            selectCols.add(expr + " AS `" + alias + "`");
        }
    }

    private void appendModelInnerMetrics(
            MqlValidator.ValidatedMqlContext ctx,
            Long modelId,
            List<String> cteSelect) {
        Set<String> emittedCodes = new LinkedHashSet<>();
        for (SemMetric m : ctx.allMetricsByCode().values()) {
            if (modelId.equals(m.getModelId()) && !"RATIO".equalsIgnoreCase(m.getMetricType())
                    && emittedCodes.add(m.getCode())) {
                String expr = compileMetricAggregateExpr(m, ctx, new LinkedHashSet<>());
                cteSelect.add(expr + " AS `" + m.getCode() + "`");
            }
        }
    }

    private String compileMetricAggregateExpr(
            SemMetric m,
            MqlValidator.ValidatedMqlContext ctx,
            Set<String> visiting) {
        if (!visiting.add(m.getCode())) {
            throw new MqlValidationException("指标公式存在循环引用: " + m.getCode());
        }
        try {
            if ("RATIO".equalsIgnoreCase(m.getMetricType())) {
                String formula = m.getAggExpr();
                Matcher matcher = METRIC_PLACEHOLDER.matcher(formula);
                StringBuilder resolved = new StringBuilder();
                while (matcher.find()) {
                    String refCode = matcher.group(1);
                    SemMetric ref = ctx.allMetricsByCode().get(refCode);
                    String replacement = ref != null
                            ? "(" + compileMetricAggregateExpr(ref, ctx, visiting) + ")"
                            : "0";
                    matcher.appendReplacement(resolved, Matcher.quoteReplacement(replacement));
                }
                matcher.appendTail(resolved);
                String safeFormula = wrapDivisionZeroSafe(resolved.toString());
                int scale = m.getPrecisionScale() != null ? m.getPrecisionScale() : 2;
                return "ROUND(" + safeFormula + ", " + scale + ")";
            }

            String aggType = m.getAggType() == null ? "SUM" : m.getAggType().trim().toUpperCase(Locale.ROOT);
            String colExpr = quoteExpr(m.getAggExpr());
            String filter = m.getFilterExpr();
            boolean hasFilter = filter != null && !filter.isBlank();

            return switch (aggType) {
                case "COUNT" -> hasFilter
                        ? "COUNT(CASE WHEN (" + filter.trim() + ") THEN 1 END)"
                        : "COUNT(" + colExpr + ")";
                case "COUNT_DISTINCT" -> hasFilter
                        ? "COUNT(DISTINCT CASE WHEN (" + filter.trim() + ") THEN " + colExpr + " END)"
                        : "COUNT(DISTINCT " + colExpr + ")";
                case "SUM" -> hasFilter
                        ? "SUM(CASE WHEN (" + filter.trim() + ") THEN " + colExpr + " ELSE 0 END)"
                        : "SUM(" + colExpr + ")";
                case "AVG" -> hasFilter
                        ? "AVG(CASE WHEN (" + filter.trim() + ") THEN " + colExpr + " END)"
                        : "AVG(" + colExpr + ")";
                case "MAX" -> hasFilter
                        ? "MAX(CASE WHEN (" + filter.trim() + ") THEN " + colExpr + " END)"
                        : "MAX(" + colExpr + ")";
                case "MIN" -> hasFilter
                        ? "MIN(CASE WHEN (" + filter.trim() + ") THEN " + colExpr + " END)"
                        : "MIN(" + colExpr + ")";
                default -> m.getAggExpr();
            };
        } finally {
            visiting.remove(m.getCode());
        }
    }

    private String compileCrossModelRatioExpr(
            SemMetric m,
            MqlValidator.ValidatedMqlContext ctx,
            Map<Long, String> cteAliases) {
        Matcher matcher = METRIC_PLACEHOLDER.matcher(m.getAggExpr());
        StringBuilder resolved = new StringBuilder();
        while (matcher.find()) {
            String refCode = matcher.group(1);
            SemMetric ref = ctx.allMetricsByCode().get(refCode);
            String replacement = "0";
            if (ref != null && ref.getModelId() != null) {
                String cteAlias = cteAliases.get(ref.getModelId());
                replacement = "COALESCE(" + cteAlias + ".`" + ref.getCode() + "`, 0)";
            }
            matcher.appendReplacement(resolved, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(resolved);
        String safeFormula = wrapDivisionZeroSafe(resolved.toString());
        int scale = m.getPrecisionScale() != null ? m.getPrecisionScale() : 2;
        return "ROUND(" + safeFormula + ", " + scale + ")";
    }

    private static String wrapDivisionZeroSafe(String expr) {
        if (expr == null || !expr.contains("/")) {
            return expr;
        }
        StringBuilder out = new StringBuilder();
        boolean inQuote = false;
        int i = 0;
        while (i < expr.length()) {
            char c = expr.charAt(i);
            if (c == '\'' && (i == 0 || expr.charAt(i - 1) != '\\')) {
                inQuote = !inQuote;
                out.append(c);
                i++;
                continue;
            }
            if (!inQuote && c == '/') {
                out.append('/');
                int j = i + 1;
                while (j < expr.length() && Character.isWhitespace(expr.charAt(j))) {
                    out.append(expr.charAt(j));
                    j++;
                }
                int denomStart = j;
                int denomEnd = scanDenominatorEnd(expr, denomStart);
                if (denomEnd > denomStart) {
                    String denom = expr.substring(denomStart, denomEnd).trim();
                    if (denom.toUpperCase(Locale.ROOT).startsWith("NULLIF(")) {
                        out.append(expr, denomStart, denomEnd);
                    } else {
                        out.append("NULLIF(").append(denom).append(", 0)");
                    }
                    i = denomEnd;
                } else {
                    i = j;
                }
                continue;
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    private static int scanDenominatorEnd(String expr, int start) {
        if (start >= expr.length()) {
            return start;
        }
        int depth = 0;
        boolean inQuote = false;
        int i = start;
        if (expr.charAt(i) == '+' || expr.charAt(i) == '-') {
            i++;
        }
        while (i < expr.length()) {
            char c = expr.charAt(i);
            if (c == '\'' && (i == 0 || expr.charAt(i - 1) != '\\')) {
                inQuote = !inQuote;
                i++;
                continue;
            }
            if (!inQuote) {
                if (c == '(') {
                    depth++;
                } else if (c == ')') {
                    if (depth == 0) {
                        break;
                    }
                    depth--;
                    if (depth == 0 && expr.charAt(start) == '(') {
                        i++;
                        break;
                    }
                } else if (depth == 0 && (c == '+' || c == '-' || c == '*' || c == '/' || c == ',')) {
                    break;
                }
            }
            i++;
        }
        while (i > start && Character.isWhitespace(expr.charAt(i - 1))) {
            i--;
        }
        return i;
    }

    // -------------------------------------------------------------------------
    // Innermost WHERE (Default Filter + RLS Pushdown + TimeRange + Filters)
    // -------------------------------------------------------------------------

    private List<String> buildInnerWhereClauses(
            MqlValidator.ValidatedMqlContext ctx,
            SemModel model,
            SqlParamInjector.UserContext userCtx,
            List<Object> params,
            int periodShiftSign) {
        List<String> clauses = new ArrayList<>();

        if (model.getDefaultFilterSql() != null && !model.getDefaultFilterSql().isBlank()) {
            clauses.add("(" + model.getDefaultFilterSql().trim() + ")");
        }

        // RLS 权限强制下推至最内层 CTE WHERE
        appendRlsClauses(ctx, model.getId(), userCtx, clauses, params);

        MqlQuery mql = ctx.mql();
        if (mql.getTimeRange() != null && mql.getTimeRange().getDimCode() != null) {
            SemDimension timeDim = findDimensionInModel(ctx, model.getId(), mql.getTimeRange().getDimCode().trim());
            if (timeDim != null) {
                String col = quoteExpr(timeDim.getExpr());
                String compareType = mql.getCompare() != null && mql.getCompare().getType() != null
                        ? mql.getCompare().getType().trim().toUpperCase(Locale.ROOT) : "NONE";
                if (mql.getTimeRange().getStart() != null && !mql.getTimeRange().getStart().isBlank()) {
                    clauses.add(col + " >= ?");
                    params.add(shiftDateValue(mql.getTimeRange().getStart().trim(), compareType, periodShiftSign, false));
                }
                if (mql.getTimeRange().getEnd() != null && !mql.getTimeRange().getEnd().isBlank()) {
                    String rawEnd = mql.getTimeRange().getEnd().trim();
                    String shiftedEnd = shiftDateValue(rawEnd, compareType, periodShiftSign, true);
                    boolean isDatetimeCol = timeDim.getDataType() != null
                            && ("DATETIME".equalsIgnoreCase(timeDim.getDataType().trim())
                            || "TIMESTAMP".equalsIgnoreCase(timeDim.getDataType().trim()));
                    if (isDatetimeCol && shiftedEnd.length() <= 10) {
                        clauses.add(col + " < ?");
                        params.add(LocalDate.parse(shiftedEnd).plusDays(1).atStartOfDay().format(DATETIME_FMT));
                    } else {
                        clauses.add(col + " <= ?");
                        params.add(shiftedEnd);
                    }
                }
            }
        }

        if (mql.getFilters() != null) {
            for (MqlQuery.FilterItem f : mql.getFilters()) {
                SemDimension dim = findDimensionInModel(ctx, model.getId(), f.getDimCode().trim());
                if (dim == null && !ctx.multiFactRequired()) {
                    dim = ctx.resolvedDimensionsByCode().get(f.getDimCode().trim());
                }
                if (dim != null) {
                    appendFilterClause(dim, f, clauses, params);
                }
            }
        }
        return clauses;
    }

    private void appendRlsClauses(
            MqlValidator.ValidatedMqlContext ctx,
            Long modelId,
            SqlParamInjector.UserContext userCtx,
            List<String> clauses,
            List<Object> params) {
        for (SemDimension dim : ctx.modelDimensions().getOrDefault(modelId, List.of())) {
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
                    clauses.add(col + " = ?");
                    params.add(userCtx.userId());
                }
                case "CURRENT_USER_DEPT" -> {
                    if (userCtx.deptId() == null) {
                        throw new BusinessException(403, "缺少行级数据权限上下文，拒绝查询");
                    }
                    clauses.add(col + " = ?");
                    params.add(userCtx.deptId());
                }
                case "CURRENT_DEPT_AND_CHILDREN" -> {
                    List<String> deptIds = userCtx.deptIds();
                    if (deptIds != null && !deptIds.isEmpty()) {
                        String placeholders = String.join(", ", deptIds.stream().map(x -> "?").toList());
                        clauses.add(col + " IN (" + placeholders + ")");
                        params.addAll(deptIds);
                    } else if (userCtx.deptId() != null) {
                        clauses.add(col + " = ?");
                        params.add(userCtx.deptId());
                    } else {
                        throw new BusinessException(403, "缺少行级数据权限上下文，拒绝查询");
                    }
                }
                default -> throw new BusinessException(403, "未知行级权限策略 [" + policy + "]，拒绝查询");
            }
        }
    }

    private void appendFilterClause(
            SemDimension dim,
            MqlQuery.FilterItem f,
            List<String> clauses,
            List<Object> params) {
        String col = quoteExpr(dim.getExpr());
        String op = f.getOp().trim().toUpperCase(Locale.ROOT);
        switch (op) {
            case "EQ" -> {
                clauses.add(col + " = ?");
                params.add(convertTypedValue(dim, f.getValue()));
            }
            case "NEQ" -> {
                clauses.add(col + " != ?");
                params.add(convertTypedValue(dim, f.getValue()));
            }
            case "GT" -> {
                clauses.add(col + " > ?");
                params.add(convertTypedValue(dim, f.getValue()));
            }
            case "GTE" -> {
                clauses.add(col + " >= ?");
                params.add(convertTypedValue(dim, f.getValue()));
            }
            case "LT" -> {
                clauses.add(col + " < ?");
                params.add(convertTypedValue(dim, f.getValue()));
            }
            case "LTE" -> {
                clauses.add(col + " <= ?");
                params.add(convertTypedValue(dim, f.getValue()));
            }
            case "LIKE" -> {
                clauses.add(col + " LIKE ?");
                params.add(String.valueOf(f.getValue()));
            }
            case "IN", "NOT_IN" -> {
                Collection<?> colVals = (Collection<?>) f.getValue();
                String placeholders = String.join(", ", colVals.stream().map(v -> "?").toList());
                clauses.add(col + ("IN".equals(op) ? " IN (" : " NOT IN (") + placeholders + ")");
                for (Object v : colVals) {
                    params.add(convertTypedValue(dim, v));
                }
            }
            case "BETWEEN" -> {
                List<?> pair = (List<?>) f.getValue();
                clauses.add(col + " BETWEEN ? AND ?");
                params.add(convertTypedValue(dim, pair.get(0)));
                params.add(convertTypedValue(dim, pair.get(1)));
            }
            default -> throw new MqlValidationException("不支持的操作符: " + op);
        }
    }

    private void appendHavingAndOrderAndLimit(
            MqlQuery mql,
            MqlValidator.ValidatedMqlContext ctx,
            StringBuilder sb,
            List<Object> params) {
        if (mql.getHaving() != null && !mql.getHaving().isEmpty()) {
            List<String> havingClauses = new ArrayList<>();
            for (MqlQuery.HavingItem h : mql.getHaving()) {
                SemMetric m = ctx.allMetricsByCode().get(h.getMetricCode().trim());
                String aggExpr = compileMetricAggregateExpr(m, ctx, new LinkedHashSet<>());
                String sqlOp = switch (h.getOp().trim().toUpperCase(Locale.ROOT)) {
                    case "EQ" -> "=";
                    case "NEQ" -> "!=";
                    case "GT" -> ">";
                    case "GTE" -> ">=";
                    case "LT" -> "<";
                    case "LTE" -> "<=";
                    default -> throw new MqlValidationException("having 不支持操作符: " + h.getOp());
                };
                havingClauses.add(aggExpr + " " + sqlOp + " ?");
                params.add(new BigDecimal(String.valueOf(h.getValue())));
            }
            sb.append(" HAVING ").append(String.join(" AND ", havingClauses));
        }
        appendOrderAndLimitOnly(mql, ctx, sb);
    }

    private static void appendOuterHaving(
            MqlQuery mql,
            MqlValidator.ValidatedMqlContext ctx,
            String tableAlias,
            StringBuilder sb,
            List<Object> params) {
        if (mql.getHaving() == null || mql.getHaving().isEmpty()) {
            return;
        }
        List<String> whereClauses = new ArrayList<>();
        for (MqlQuery.HavingItem h : mql.getHaving()) {
            SemMetric m = ctx.allMetricsByCode().get(h.getMetricCode().trim());
            String alias = resolveMetricAlias(mql, m);
            String sqlOp = switch (h.getOp().trim().toUpperCase(Locale.ROOT)) {
                case "EQ" -> "=";
                case "NEQ" -> "!=";
                case "GT" -> ">";
                case "GTE" -> ">=";
                case "LT" -> "<";
                case "LTE" -> "<=";
                default -> throw new MqlValidationException("having 不支持操作符: " + h.getOp());
            };
            whereClauses.add(tableAlias + ".`" + alias + "` " + sqlOp + " ?");
            params.add(new BigDecimal(String.valueOf(h.getValue())));
        }
        sb.append(" WHERE ").append(String.join(" AND ", whereClauses));
    }

    private static void appendOrderAndLimitOnly(
            MqlQuery mql,
            MqlValidator.ValidatedMqlContext ctx,
            StringBuilder sb) {
        if (mql.getSort() != null && !mql.getSort().isEmpty()) {
            List<String> orders = new ArrayList<>();
            for (MqlQuery.SortItem s : mql.getSort()) {
                String dir = (s.getDirection() != null && "ASC".equalsIgnoreCase(s.getDirection().trim()))
                        ? "ASC" : "DESC";
                orders.add("`" + s.getField().trim() + "` " + dir);
            }
            sb.append(" ORDER BY ").append(String.join(", ", orders));
        } else {
            List<String> defaultOrders = buildDefaultOrders(mql, ctx);
            if (!defaultOrders.isEmpty()) {
                sb.append(" ORDER BY ").append(String.join(", ", defaultOrders));
            }
        }
        int limit = mql.getLimit() != null ? Math.min(mql.getLimit(), MqlValidator.MAX_LIMIT) : MqlValidator.DEFAULT_LIMIT;
        sb.append(" LIMIT ").append(limit);
    }

    private static List<String> buildDefaultOrders(MqlQuery mql, MqlValidator.ValidatedMqlContext ctx) {
        List<String> orders = new ArrayList<>();
        String timeDimCode = mql.getTimeRange() != null && mql.getTimeRange().getDimCode() != null
                ? mql.getTimeRange().getDimCode().trim() : null;
        List<String> groupedDimCodes = collectRequestedDimCodes(mql);
        if (timeDimCode != null && groupedDimCodes.contains(timeDimCode)) {
            orders.add("`" + timeDimCode + "` ASC");
            return orders;
        }
        if (ctx != null && !ctx.requestedMetrics().isEmpty()) {
            String firstMetricAlias = resolveMetricAlias(mql, ctx.requestedMetrics().get(0));
            orders.add("`" + firstMetricAlias + "` DESC");
        }
        for (String dimCode : groupedDimCodes) {
            orders.add("`" + dimCode + "` ASC");
        }
        return orders;
    }

    // -------------------------------------------------------------------------
    // Utilities
    // -------------------------------------------------------------------------

    private SemDimension findDimensionInModel(MqlValidator.ValidatedMqlContext ctx, Long modelId, String dimCode) {
        for (SemDimension d : ctx.modelDimensions().getOrDefault(modelId, List.of())) {
            if (dimCode.equals(d.getCode())) {
                return d;
            }
        }
        // 兼容按 conformed_key 对齐的公共维度
        SemDimension requested = ctx.resolvedDimensionsByCode().get(dimCode);
        if (requested != null && requested.getConformedKey() != null) {
            for (SemDimension d : ctx.modelDimensions().getOrDefault(modelId, List.of())) {
                if (requested.getConformedKey().equals(d.getConformedKey())) {
                    return d;
                }
            }
        }
        return null;
    }

    private static List<String> collectRequestedDimCodes(MqlQuery mql) {
        Set<String> codes = new LinkedHashSet<>();
        if (mql.getDimensions() != null) {
            for (MqlQuery.DimensionRef d : mql.getDimensions()) {
                codes.add(d.getCode().trim());
            }
        }
        return new ArrayList<>(codes);
    }

    private static String resolveMetricAlias(MqlQuery mql, SemMetric m) {
        if (mql.getMetrics() != null) {
            for (MqlQuery.MetricRef ref : mql.getMetrics()) {
                if (m.getCode().equals(ref.getCode()) && ref.getAlias() != null && !ref.getAlias().isBlank()) {
                    // 优先保持编码作为安全列别名，展示名可在字段元数据返回；若需别名且符合标识符规范则使用
                    return m.getCode();
                }
            }
        }
        return m.getCode();
    }

    private static Object convertTypedValue(SemDimension dim, Object val) {
        String dt = dim.getDataType() == null ? "STRING" : dim.getDataType().trim().toUpperCase(Locale.ROOT);
        if ("INT".equals(dt) || "BIGINT".equals(dt)) {
            if (val instanceof Number n) {
                return n.longValue();
            }
            return Long.parseLong(String.valueOf(val).trim());
        }
        return String.valueOf(val);
    }

    private static String shiftDateValue(String raw, String compareType, int shiftSign, boolean isRangeEnd) {
        if (shiftSign == 0) {
            return raw;
        }
        boolean isDateOnly = raw.length() <= 10;
        if (isDateOnly) {
            LocalDate d = LocalDate.parse(raw);
            boolean wasMonthEnd = isRangeEnd && d.equals(d.withDayOfMonth(d.lengthOfMonth()));
            d = switch (compareType) {
                case "MOM" -> d.minusMonths(1);
                case "YOY" -> d.minusYears(1);
                case "WOW" -> d.minusWeeks(1);
                default -> d;
            };
            if (wasMonthEnd && ("MOM".equals(compareType) || "YOY".equals(compareType))) {
                d = d.withDayOfMonth(d.lengthOfMonth());
            }
            return d.toString();
        }
        LocalDateTime dt = LocalDateTime.parse(raw, DATETIME_FMT);
        boolean wasMonthEnd = isRangeEnd && dt.toLocalDate().equals(dt.toLocalDate().withDayOfMonth(dt.toLocalDate().lengthOfMonth()));
        dt = switch (compareType) {
            case "MOM" -> dt.minusMonths(1);
            case "YOY" -> dt.minusYears(1);
            case "WOW" -> dt.minusWeeks(1);
            default -> dt;
        };
        if (wasMonthEnd && ("MOM".equals(compareType) || "YOY".equals(compareType))) {
            dt = dt.withDayOfMonth(dt.toLocalDate().lengthOfMonth());
        }
        return dt.format(DATETIME_FMT);
    }

    private static String quoteTable(String table) {
        if (table.contains(".")) {
            String[] parts = table.split("\\.");
            return "`" + parts[0] + "`.`" + parts[1] + "`";
        }
        return "`" + table + "`";
    }

    private static String quoteExpr(String expr) {
        String trimmed = expr.trim();
        if (trimmed.matches("^[a-zA-Z_]\\w{0,127}$")) {
            return "`" + trimmed + "`";
        }
        return trimmed;
    }

    private static String buildValidationSql(String sql, List<Object> params) {
        StringBuilder sb = new StringBuilder();
        int paramIdx = 0;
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
            if (!inQuote && c == '?' && paramIdx < params.size()) {
                Object p = params.get(paramIdx++);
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
