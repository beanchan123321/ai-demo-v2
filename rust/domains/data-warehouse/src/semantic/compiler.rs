//! 语义层确定性 MQL 编译器（支持 ATOMIC/RATIO/DERIVED 复合指标、多模型 JOIN 与 RLS 注入）。

use crate::semantic::models::{MqlQuery, SemDimension, SemMetric, SemModel, SemRelation};
use crate::semantic::{quote_sql_literal, sanitize_ident, SemanticAccessGuard};
use crate::DataWarehouseState;
use axum::http::HeaderMap;
use gateway_kernel::GatewayError;
use serde_json::{json, Value};
use std::collections::HashMap;

// ======================== Deterministic MQL Compiler ========================

pub fn compile_mql_sql(
    mql: &MqlQuery,
    model: &SemModel,
    metric_map: &HashMap<String, SemMetric>,
    dim_map: &HashMap<String, SemDimension>,
    from_expr: &str,
) -> Result<String, GatewayError> {
    compile_mql_sql_with_rls(mql, model, metric_map, dim_map, from_expr, &[])
}

pub fn compile_mql_sql_with_rls(
    mql: &MqlQuery,
    model: &SemModel,
    metric_map: &HashMap<String, SemMetric>,
    dim_map: &HashMap<String, SemDimension>,
    from_expr: &str,
    rls_clauses: &[String],
) -> Result<String, GatewayError> {
    if mql.metrics.is_empty() {
        return Err(GatewayError::BadRequest("MQL 指标列表不能为空".to_string()));
    }
    let mut select_items = Vec::new();
    let mut group_items = Vec::new();

    for dref in &mql.dimensions {
        let dim = dim_map
            .get(&dref.code)
            .ok_or_else(|| GatewayError::BadRequest(format!("未知或已禁用维度: {}", dref.code)))?;
        let alias = sanitize_ident(&dim.code, "维度别名")?;
        select_items.push(format!("{} AS {}", dim.expr.trim(), alias));
        group_items.push(dim.expr.trim().to_string());
    }

    for mref in &mql.metrics {
        let metric = metric_map
            .get(&mref.code)
            .ok_or_else(|| GatewayError::BadRequest(format!("未知或未发布指标: {}", mref.code)))?;
        let alias_raw = mref.alias.as_deref().unwrap_or(&metric.code);
        let alias = sanitize_ident(alias_raw, "指标别名")?;
        let expr = build_metric_agg_expr_resolved(metric, metric_map, 0);
        select_items.push(format!("{} AS {}", expr, alias));
    }

    let mut where_parts = Vec::new();
    if let Some(df) = model.default_filter_sql.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
        where_parts.push(format!("({})", df));
    }
    for rls in rls_clauses {
        if !rls.trim().is_empty() {
            where_parts.push(format!("({})", rls.trim()));
        }
    }
    for f in &mql.filters {
        let dim = dim_map
            .get(&f.dim_code)
            .ok_or_else(|| GatewayError::BadRequest(format!("过滤维度不存在: {}", f.dim_code)))?;
        where_parts.push(build_filter_clause(&dim.expr, &f.op, f.value.as_ref())?);
    }
    if let Some(tr) = &mql.time_range {
        let time_col = tr
            .dim_code
            .as_deref()
            .and_then(|c| dim_map.get(c).map(|d| d.expr.as_str()))
            .or(model.default_time_col.as_deref());
        if let Some(col) = time_col {
            if let Some(start) = tr.start.as_deref().filter(|s| !s.trim().is_empty()) {
                where_parts.push(format!("{} >= {}", col, quote_sql_literal(&json!(start))));
            }
            if let Some(end) = tr.end.as_deref().filter(|s| !s.trim().is_empty()) {
                where_parts.push(format!("{} <= {}", col, quote_sql_literal(&json!(end))));
            }
        }
    }

    let mut sql = format!("SELECT {} FROM {}", select_items.join(", "), from_expr);
    if !where_parts.is_empty() {
        sql.push_str(" WHERE ");
        sql.push_str(&where_parts.join(" AND "));
    }
    if !group_items.is_empty() {
        sql.push_str(" GROUP BY ");
        sql.push_str(&group_items.join(", "));
    }
    if !mql.having.is_empty() {
        let mut hv = Vec::new();
        for h in &mql.having {
            let alias = sanitize_ident(&h.metric_code, "HAVING 指标")?;
            hv.push(build_filter_clause(&alias, &h.op, h.value.as_ref())?);
        }
        sql.push_str(" HAVING ");
        sql.push_str(&hv.join(" AND "));
    }
    if !mql.sort.is_empty() {
        let mut ord = Vec::new();
        for s in &mql.sort {
            let col = sanitize_ident(&s.field, "排序字段")?;
            let dir = if s.direction.as_deref().is_some_and(|d| d.eq_ignore_ascii_case("DESC")) {
                "DESC"
            } else {
                "ASC"
            };
            ord.push(format!("{} {}", col, dir));
        }
        sql.push_str(" ORDER BY ");
        sql.push_str(&ord.join(", "));
    }
    let limit = mql.limit.unwrap_or(100).clamp(1, 5000);
    sql.push_str(&format!(" LIMIT {}", limit));
    Ok(sql)
}

pub(crate) fn resolve_primary_model_id(
    metric: &SemMetric,
    metric_map: &HashMap<String, SemMetric>,
) -> Option<i64> {
    if let Some(mid) = metric.model_id {
        return Some(mid);
    }
    if let Some(arr) = metric.ref_metric_codes_json.as_ref().and_then(Value::as_array) {
        for v in arr {
            if let Some(code) = v.as_str() {
                if let Some(rm) = metric_map.get(code) {
                    if let Some(mid) = rm.model_id {
                        return Some(mid);
                    }
                }
            }
        }
    }
    None
}

pub(crate) fn build_relation_on_clause(
    rel: &SemRelation,
    left_is_model_id: i64,
    base_from: &str,
    target_from: &str,
) -> Option<String> {
    let arr = rel.join_keys_json.as_ref().and_then(Value::as_array)?;
    let mut parts = Vec::new();
    for item in arr {
        let left_col = item
            .get("leftCol")
            .or_else(|| item.get("left"))
            .or_else(|| item.get("sourceCol"))
            .and_then(Value::as_str);
        let right_col = item
            .get("rightCol")
            .or_else(|| item.get("right"))
            .or_else(|| item.get("targetCol"))
            .and_then(Value::as_str);
        if let (Some(l), Some(r)) = (left_col, right_col) {
            if let (Ok(ql), Ok(qr)) = (sanitize_ident(l, "关联左列"), sanitize_ident(r, "关联右列")) {
                if rel.left_model_id == left_is_model_id {
                    parts.push(format!("{}.{} = {}.{}", base_from, ql, target_from, qr));
                } else {
                    parts.push(format!("{}.{} = {}.{}", base_from, qr, target_from, ql));
                }
            }
        }
    }
    if parts.is_empty() {
        None
    } else {
        Some(parts.join(" AND "))
    }
}

/// 递归解析 ATOMIC / RATIO / DERIVED 复合指标表达式（防循环深度上限 4）。
fn build_metric_agg_expr_resolved(
    metric: &SemMetric,
    metric_map: &HashMap<String, SemMetric>,
    depth: u8,
) -> String {
    if depth >= 4 {
        return build_metric_agg_expr(metric);
    }
    let mtype = metric.metric_type.trim().to_ascii_uppercase();
    if mtype == "RATIO" {
        if let Some(arr) = metric.ref_metric_codes_json.as_ref().and_then(Value::as_array) {
            if arr.len() >= 2 {
                if let (Some(num_code), Some(den_code)) = (arr[0].as_str(), arr[1].as_str()) {
                    if let (Some(num_m), Some(den_m)) =
                        (metric_map.get(num_code), metric_map.get(den_code))
                    {
                        let num_sql = build_metric_agg_expr_resolved(num_m, metric_map, depth + 1);
                        let den_sql = build_metric_agg_expr_resolved(den_m, metric_map, depth + 1);
                        let scale = metric.precision_scale.clamp(0, 6);
                        return format!(
                            "ROUND(CAST(({}) AS DOUBLE) / NULLIF(CAST(({}) AS DOUBLE), 0), {})",
                            num_sql, den_sql, scale
                        );
                    }
                }
            }
        }
    } else if mtype == "DERIVED" {
        let mut expr = metric.agg_expr.trim().to_string();
        if let Some(arr) = metric.ref_metric_codes_json.as_ref().and_then(Value::as_array) {
            for v in arr {
                if let Some(code) = v.as_str() {
                    if let Some(ref_m) = metric_map.get(code) {
                        let ref_sql = build_metric_agg_expr_resolved(ref_m, metric_map, depth + 1);
                        expr = expr.replace(&format!("${{{}}}", code), &format!("({})", ref_sql));
                        expr = expr.replace(code, &format!("({})", ref_sql));
                    }
                }
            }
        }
        return expr;
    }
    build_metric_agg_expr(metric)
}

fn build_metric_agg_expr(metric: &SemMetric) -> String {
    let raw_expr = metric.agg_expr.trim();
    let wrapped = match metric.filter_expr.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
        Some(f) => format!("CASE WHEN {} THEN {} END", f, raw_expr),
        None => raw_expr.to_string(),
    };
    match metric.agg_type.as_deref().unwrap_or("CUSTOM").to_uppercase().as_str() {
        "SUM" => format!("SUM({})", wrapped),
        "COUNT" => format!("COUNT({})", wrapped),
        "COUNT_DISTINCT" => format!("COUNT(DISTINCT {})", wrapped),
        "AVG" => format!("AVG({})", wrapped),
        "MAX" => format!("MAX({})", wrapped),
        "MIN" => format!("MIN({})", wrapped),
        _ => raw_expr.to_string(),
    }
}

pub(crate) fn build_filter_clause(col: &str, op: &str, value: Option<&Value>) -> Result<String, GatewayError> {
    let op_u = op.trim().to_uppercase();
    match op_u.as_str() {
        "IS_NULL" | "IS NULL" => Ok(format!("{} IS NULL", col)),
        "IS_NOT_NULL" | "IS NOT NULL" => Ok(format!("{} IS NOT NULL", col)),
        "EQ" | "=" => {
            let v = value.ok_or_else(|| GatewayError::BadRequest("过滤值不能为空".to_string()))?;
            Ok(format!("{} = {}", col, quote_sql_literal(v)))
        }
        "NE" | "!=" | "<>" => {
            let v = value.ok_or_else(|| GatewayError::BadRequest("过滤值不能为空".to_string()))?;
            Ok(format!("{} <> {}", col, quote_sql_literal(v)))
        }
        "GT" | ">" | "GTE" | ">=" | "LT" | "<" | "LTE" | "<=" => {
            let sym = match op_u.as_str() {
                "GT" | ">" => ">",
                "GTE" | ">=" => ">=",
                "LT" | "<" => "<",
                _ => "<=",
            };
            let v = value.ok_or_else(|| GatewayError::BadRequest("过滤值不能为空".to_string()))?;
            Ok(format!("{} {} {}", col, sym, quote_sql_literal(v)))
        }
        "IN" => {
            let arr = value
                .and_then(|v| v.as_array())
                .filter(|a| !a.is_empty())
                .ok_or_else(|| GatewayError::BadRequest("IN 过滤需要非空数组".to_string()))?;
            let list = arr.iter().map(quote_sql_literal).collect::<Vec<_>>().join(", ");
            Ok(format!("{} IN ({})", col, list))
        }
        "LIKE" | "CONTAINS" => {
            let s = value
                .and_then(|v| v.as_str())
                .ok_or_else(|| GatewayError::BadRequest("LIKE 过滤需要字符串".to_string()))?;
            let escaped = gateway_kernel::sql_like_escape(s);
            Ok(format!(
                "{} LIKE {} ESCAPE '\\\\'",
                col,
                quote_sql_literal(&json!(format!("%{}%", escaped)))
            ))
        }
        _ => Err(GatewayError::BadRequest(format!("不支持的过滤操作符: {}", op))),
    }
}

pub fn verify_internal_semantic_headers(
    state: &DataWarehouseState,
    headers: &HeaderMap,
) -> Result<i64, GatewayError> {
    let expected = state.internal_auth.internal_token.trim();
    if !expected.is_empty() {
        let got = headers
            .get("x-internal-token")
            .and_then(|v| v.to_str().ok())
            .map(str::trim)
            .unwrap_or("");
        if !gateway_kernel::constant_time_eq(expected.as_bytes(), got.as_bytes()) {
            return Err(GatewayError::Unauthorized("缺少或无效的内部服务令牌".to_string()));
        }
    }
    SemanticAccessGuard::resolve_user_id(headers)
        .ok_or_else(|| GatewayError::Unauthorized("缺少或无效的内部身份签名".to_string()))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::semantic::*;
    use crate::sql_guard::BiSqlValidator;
    use axum::http::HeaderValue;

    #[test]
    fn approval_state_machine_enforces_valid_transitions() {
        assert_eq!(validate_approval_transition("DRAFT", "PUBLISHED").unwrap(), "PUBLISHED");
        assert_eq!(validate_approval_transition("PUBLISHED", "OFFLINE").unwrap(), "OFFLINE");
        assert!(validate_approval_transition("DRAFT", "OFFLINE").is_err());
        assert!(validate_approval_transition("PUBLISHED", "REJECTED").is_err());
    }

    #[test]
    fn semantic_access_guard_is_fail_closed() {
        let mut h = HeaderMap::new();
        assert!(SemanticAccessGuard::assure_manage_access(&h).is_err());
        h.insert("x-user-id", HeaderValue::from_static("42"));
        // 缺少管理权限或 SUPER_ADMIN 时必须拒绝
        assert!(SemanticAccessGuard::assure_manage_access(&h).is_err());
        h.insert("x-acl-roles", HeaderValue::from_static("warehouse:semantic:manage"));
        assert!(SemanticAccessGuard::assure_manage_access(&h).is_ok());
    }

    #[test]
    fn mql_compiler_produces_valid_readonly_sql() {
        let model = SemModel {
            id: Some(1),
            code: "orders".into(),
            name: "订单模型".into(),
            description: None,
            dataset_id: 10,
            ontology_object_code: None,
            primary_key_col: "id".into(),
            default_time_col: Some("created_at".into()),
            default_filter_sql: Some("is_test = 0".into()),
            approval_status: "PUBLISHED".into(),
            version: 1,
            approved_by: None,
            approved_at: None,
            create_by: None,
            update_by: None,
            create_time: None,
            update_time: None,
        };
        let mut metrics = HashMap::new();
        metrics.insert(
            "gmv".to_string(),
            SemMetric {
                id: Some(100),
                code: "gmv".into(),
                name: "成交额".into(),
                metric_type: "ATOMIC".into(),
                model_id: Some(1),
                agg_type: Some("SUM".into()),
                agg_expr: "amount".into(),
                filter_expr: Some("status = 'PAID'".into()),
                ref_metric_codes_json: None,
                allowed_dim_codes_json: None,
                time_dim_code: None,
                unit: Some("元".into()),
                precision_scale: 2,
                formula_desc: None,
                drilldown_columns_json: None,
                synonyms_json: None,
                approval_status: "PUBLISHED".into(),
                version: 1,
                approved_by: None,
                approved_at: None,
                create_by: None,
                update_by: None,
                create_time: None,
                update_time: None,
            },
        );
        let mut dims = HashMap::new();
        dims.insert(
            "region".to_string(),
            SemDimension {
                id: Some(200),
                model_id: 1,
                code: "region".into(),
                name: "区域".into(),
                dim_type: "CATEGORICAL".into(),
                expr: "region_code".into(),
                data_type: "STRING".into(),
                is_common: 0,
                conformed_key: None,
                ontology_object_code: None,
                dict_mapping_json: None,
                rls_policy_key: None,
                synonyms_json: None,
                description: None,
                status: "ACTIVE".into(),
                create_by: None,
                update_by: None,
                create_time: None,
                update_time: None,
            },
        );
        let mql = MqlQuery {
            version: Some("1.0".into()),
            metrics: vec![MqlMetricRef { code: "gmv".into(), alias: None }],
            dimensions: vec![MqlDimensionRef { code: "region".into() }],
            time_range: Some(MqlTimeRange {
                dim_code: None,
                start: Some("2026-01-01".into()),
                end: Some("2026-12-31".into()),
                granularity: None,
            }),
            filters: vec![MqlFilterItem {
                dim_code: "region".into(),
                op: "EQ".into(),
                value: Some(json!("CN")),
            }],
            having: vec![],
            sort: vec![MqlSortItem { field: "gmv".into(), direction: Some("DESC".into()) }],
            limit: Some(50),
        };
        let sql = compile_mql_sql(&mql, &model, &metrics, &dims, "dw_orders").unwrap();
        assert!(sql.contains("SUM(CASE WHEN status = 'PAID' THEN amount END) AS `gmv`"));
        assert!(sql.contains("GROUP BY region_code"));
        assert!(sql.contains("LIMIT 50"));
        assert!(BiSqlValidator::validate(&sql).is_ok());
    }

    #[test]
    fn compile_mql_supports_ratio_and_rls() {
        let model = SemModel {
            id: Some(1),
            code: "orders".to_string(),
            name: "订单模型".to_string(),
            description: None,
            dataset_id: 10,
            ontology_object_code: None,
            primary_key_col: "id".to_string(),
            default_time_col: Some("created_at".to_string()),
            default_filter_sql: Some("deleted = 0".to_string()),
            approval_status: "PUBLISHED".to_string(),
            version: 1,
            approved_by: None,
            approved_at: None,
            create_by: None,
            update_by: None,
            create_time: None,
            update_time: None,
        };
        let mut metrics = HashMap::new();
        metrics.insert(
            "paid_amt".to_string(),
            SemMetric {
                id: Some(1),
                code: "paid_amt".to_string(),
                name: "支付金额".to_string(),
                metric_type: "ATOMIC".to_string(),
                model_id: Some(1),
                agg_type: Some("SUM".to_string()),
                agg_expr: "amount".to_string(),
                filter_expr: Some("status = 1".to_string()),
                ref_metric_codes_json: None,
                allowed_dim_codes_json: None,
                time_dim_code: None,
                unit: None,
                precision_scale: 2,
                formula_desc: None,
                drilldown_columns_json: None,
                synonyms_json: None,
                approval_status: "PUBLISHED".to_string(),
                version: 1,
                approved_by: None,
                approved_at: None,
                create_by: None,
                update_by: None,
                create_time: None,
                update_time: None,
            },
        );
        metrics.insert(
            "total_amt".to_string(),
            SemMetric {
                id: Some(2),
                code: "total_amt".to_string(),
                name: "总金额".to_string(),
                metric_type: "ATOMIC".to_string(),
                model_id: Some(1),
                agg_type: Some("SUM".to_string()),
                agg_expr: "amount".to_string(),
                filter_expr: None,
                ref_metric_codes_json: None,
                allowed_dim_codes_json: None,
                time_dim_code: None,
                unit: None,
                precision_scale: 2,
                formula_desc: None,
                drilldown_columns_json: None,
                synonyms_json: None,
                approval_status: "PUBLISHED".to_string(),
                version: 1,
                approved_by: None,
                approved_at: None,
                create_by: None,
                update_by: None,
                create_time: None,
                update_time: None,
            },
        );
        metrics.insert(
            "pay_rate".to_string(),
            SemMetric {
                id: Some(3),
                code: "pay_rate".to_string(),
                name: "支付率".to_string(),
                metric_type: "RATIO".to_string(),
                model_id: Some(1),
                agg_type: None,
                agg_expr: String::new(),
                filter_expr: None,
                ref_metric_codes_json: Some(json!(["paid_amt", "total_amt"])),
                allowed_dim_codes_json: None,
                time_dim_code: None,
                unit: Some("%".to_string()),
                precision_scale: 4,
                formula_desc: None,
                drilldown_columns_json: None,
                synonyms_json: None,
                approval_status: "PUBLISHED".to_string(),
                version: 1,
                approved_by: None,
                approved_at: None,
                create_by: None,
                update_by: None,
                create_time: None,
                update_time: None,
            },
        );
        let mql: MqlQuery = serde_json::from_value(json!({
            "metrics": [{ "code": "pay_rate" }],
            "dimensions": [],
            "filters": []
        })).unwrap();
        let sql = compile_mql_sql_with_rls(
            &mql,
            &model,
            &metrics,
            &HashMap::new(),
            "`t_orders`",
            &["dept_id IN (10, 20)".to_string()],
        )
        .expect("compile ratio + rls");
        assert!(sql.contains("NULLIF("));
        assert!(sql.contains("dept_id IN (10, 20)"));
    }
}
