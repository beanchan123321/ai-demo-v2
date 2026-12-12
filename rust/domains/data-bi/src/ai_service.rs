//! AI 智能分析服务：图表类型推荐、数据洞察统计、Z-score 异常检测与数据集归属守卫。

use crate::config::DataBiState;
use crate::dw_client;
use crate::panel_service;
use gateway_kernel::GatewayError;
use serde_json::{json, Map, Value};
use tracing::warn;

const TIME_FIELD_TYPES: [&str; 4] = ["time", "date", "datetime", "timestamp"];
const GEO_KEYWORDS: [&str; 6] = ["city", "province", "country", "region", "area", "location"];

/// 数据集可读性守卫：按 `bi_chart_view` 反查引用看板，任一看板通过 `assure_draft_read_access` 即放行
pub async fn assure_dataset_accessible(
    state: &DataBiState,
    dataset_id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    let _ = panel_service::require_operator_name(operator_name)?;
    let panel_ids: Vec<i64> =
        sqlx::query_scalar("SELECT DISTINCT panel_id FROM bi_chart_view WHERE table_id = ?")
            .bind(dataset_id)
            .fetch_all(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("query dataset panels failed: {}", e)))?;
    if panel_ids.is_empty() {
        warn!(operator = ?operator_name, dataset_id, "【数据安全】AI 分析数据集无任何看板引用");
        return Err(GatewayError::Forbidden("数据集不存在或无权访问".to_string()));
    }
    for pid in &panel_ids {
        if panel_service::assure_draft_read_access(state, *pid, operator_name)
            .await
            .is_ok()
        {
            return Ok(());
        }
    }
    warn!(
        operator = ?operator_name,
        dataset_id,
        count = panel_ids.len(),
        "【数据安全】AI 分析数据集引用看板全部不可读"
    );
    Err(GatewayError::Forbidden("数据集不存在或无权访问".to_string()))
}

fn extract_fields(val: &Value) -> Vec<Value> {
    match val {
        Value::Object(m) => {
            if let Some(arr) = m.get("fields").and_then(|v| v.as_array()) {
                return arr.clone();
            }
            if let Some(cols) = m.get("columns").and_then(|v| v.as_array()) {
                return cols
                    .iter()
                    .filter_map(|c| c.as_str())
                    .map(|name| json!({ "name": name, "originName": name }))
                    .collect();
            }
            Vec::new()
        }
        Value::Array(arr) => arr.clone(),
        _ => Vec::new(),
    }
}

fn field_group_or_type(field: &Value) -> &str {
    field
        .get("groupType")
        .or_else(|| field.get("type"))
        .and_then(|v| v.as_str())
        .unwrap_or("")
}

fn cell_to_f64(cell: &Value) -> Option<f64> {
    cell.as_f64()
        .or_else(|| cell.as_str().and_then(|s| s.trim().parse::<f64>().ok()))
}

fn extract_cell<'a>(row: &'a Value, col_idx: usize, field_names: &[&str]) -> Option<&'a Value> {
    match row {
        Value::Array(arr) => arr.get(col_idx),
        Value::Object(map) => {
            for &name in field_names {
                if !name.is_empty() {
                    if let Some(v) = map.get(name) {
                        return Some(v);
                    }
                }
            }
            None
        }
        _ => None,
    }
}

fn round2(v: f64) -> f64 {
    (v * 100.0).round() / 100.0
}

fn extract_numeric_column(data: &[Value], col_idx: usize, field_names: &[&str]) -> Vec<f64> {
    let mut out = Vec::new();
    for row in data {
        if let Some(cell) = extract_cell(row, col_idx, field_names) {
            if let Some(n) = cell_to_f64(cell) {
                out.push(n);
            }
        }
    }
    out
}

/// 纯函数图表推荐规则引擎（8 条规则 + 兜底表格，按分数降序排序）
pub fn recommend_from_fields(fields: &[Value]) -> Value {
    let dim_cnt = fields
        .iter()
        .filter(|f| matches!(field_group_or_type(f), "d" | "dimension"))
        .count();
    let measure_cnt = fields
        .iter()
        .filter(|f| matches!(field_group_or_type(f), "q" | "measure"))
        .count();
    let has_time = fields.iter().any(|f| {
        f.get("type")
            .and_then(|v| v.as_str())
            .is_some_and(|t| TIME_FIELD_TYPES.contains(&t))
    });
    let has_geo = fields.iter().any(|f| {
        let name = f
            .get("name")
            .or_else(|| f.get("originName"))
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .to_ascii_lowercase();
        GEO_KEYWORDS.iter().any(|kw| name.contains(kw))
    });

    let mut recs: Vec<(i32, Value)> = Vec::new();
    let mut push = |ty: &str, reason: String, score: i32| {
        recs.push((score, json!({ "type": ty, "reason": reason, "score": score })));
    };

    if has_time {
        let score = if measure_cnt >= 2 { 92 } else { 95 };
        push("line", "包含时间维度，适合展示趋势变化".to_string(), score);
        push(
            "area",
            "包含时间维度，面积图可展示趋势与累积".to_string(),
            score - 10,
        );
    }
    if has_geo {
        push("map", "包含地理维度，地图适合展示区域分布".to_string(), 93);
    }
    if dim_cnt <= 5 && measure_cnt >= 1 {
        let score = if dim_cnt <= 2 { 90 } else { 85 };
        push(
            "bar",
            format!("维度数较少（{}个），适合柱状图对比", dim_cnt),
            score,
        );
        if dim_cnt <= 3 {
            push(
                "bar-horizontal",
                "维度少，水平条形图适合长标签展示".to_string(),
                score - 5,
            );
        }
    }
    if dim_cnt > 5 {
        push(
            "table-normal",
            format!("维度数较多（{}个），表格更适合展示多维数据", dim_cnt),
            88,
        );
    }
    if measure_cnt >= 2 {
        push(
            "radar",
            format!("包含多个度量（{}个），雷达图适合多维对比", measure_cnt),
            80,
        );
        if has_time {
            push(
                "dual-axis",
                "时间+多度量，双轴图可同时展示趋势与量级".to_string(),
                88,
            );
        }
    }
    if dim_cnt == 1 && measure_cnt == 1 {
        push("pie", "单维度单度量，饼图适合展示占比分布".to_string(), 85);
        push("donut", "环形图，更现代的占比展示".to_string(), 82);
    }
    if measure_cnt == 0 && dim_cnt > 0 {
        push("table-normal", "无度量字段，表格展示原始数据".to_string(), 75);
    }
    if dim_cnt >= 2 && measure_cnt >= 1 {
        push("scatter", "多维+度量，散点图适合发现相关性".to_string(), 70);
    }
    drop(push);
    if recs.is_empty() {
        recs.push((
            60,
            json!({ "type": "table-normal", "reason": "默认推荐表格展示数据", "score": 60 }),
        ));
    }
    recs.sort_by_key(|a| std::cmp::Reverse(a.0));
    let list: Vec<Value> = recs.into_iter().map(|(_, v)| v).collect();
    json!({ "recommendations": list })
}

pub async fn recommend_chart_type(
    state: &DataBiState,
    dataset_id: i64,
    operator_name: Option<&str>,
) -> Result<Value, GatewayError> {
    let key = format!("chart-recommend:{}", dataset_id);
    if let Some(cached) = state.ai_cache.get(&key).await {
        return Ok(cached);
    }
    let fields_data = dw_client::get_dataset_fields(state, dataset_id, None, operator_name).await?;
    let fields = extract_fields(&fields_data);
    let result = recommend_from_fields(&fields);
    state.ai_cache.insert(key, result.clone()).await;
    Ok(result)
}

pub async fn generate_insights(
    state: &DataBiState,
    dataset_id: i64,
    operator_name: Option<&str>,
) -> Result<Value, GatewayError> {
    let key = format!("data-insights:{}", dataset_id);
    if let Some(cached) = state.ai_cache.get(&key).await {
        return Ok(cached);
    }
    let mut query = Map::new();
    query.insert("datasetId".to_string(), json!(dataset_id));
    query.insert("limit".to_string(), json!(1000));
    let chart_data = dw_client::get_chart_data(state, query, None, operator_name).await?;

    let fields = extract_fields(&chart_data);
    let data = chart_data
        .get("data")
        .and_then(|v| v.as_array())
        .cloned()
        .unwrap_or_default();
    let row_count = data.len();
    let field_count = fields.len();

    let mut statistics = Vec::new();
    let mut suggestions = Vec::new();
    for (idx, field) in fields.iter().enumerate() {
        let ftype = field_group_or_type(field);
        if matches!(ftype, "d" | "dimension") {
            continue;
        }
        if !ftype.is_empty() && !matches!(ftype, "q" | "measure") {
            continue;
        }
        let name_opt = field.get("name").and_then(|v| v.as_str());
        let origin_opt = field.get("originName").and_then(|v| v.as_str());
        let fname = name_opt
            .or(origin_opt)
            .map(ToString::to_string)
            .unwrap_or_else(|| format!("field_{}", idx));
        let lookup_names = [fname.as_str(), origin_opt.unwrap_or("")];
        let vals = extract_numeric_column(&data, idx, &lookup_names);
        if vals.is_empty() {
            continue;
        }
        let min = vals.iter().copied().fold(f64::INFINITY, f64::min);
        let max = vals.iter().copied().fold(f64::NEG_INFINITY, f64::max);
        let avg = vals.iter().sum::<f64>() / vals.len() as f64;
        statistics.push(json!({
            "field": fname,
            "min": min,
            "max": max,
            "avg": round2(avg),
            "count": vals.len(),
        }));
        if max - min > avg * 10.0 {
            suggestions.push(format!(
                "字段[{}]数据波动较大，建议使用对数坐标轴或分段展示",
                fname
            ));
        }
        if (vals.len() as f64) < (row_count as f64) * 0.5 {
            suggestions.push(format!("字段[{}]存在较多空值，建议关注数据完整性", fname));
        }
    }

    if suggestions.is_empty() {
        suggestions.push("数据质量良好，可直接用于可视化展示".to_string());
    }
    if row_count > 100 {
        suggestions.push("数据量较大，建议添加筛选条件或使用聚合视图".to_string());
    }
    let summary = format!(
        "数据集包含 {} 行、{} 个字段，共识别 {} 个数值字段",
        row_count,
        field_count,
        statistics.len()
    );
    let result = json!({
        "summary": summary,
        "statistics": statistics,
        "suggestions": suggestions,
    });
    state.ai_cache.insert(key, result.clone()).await;
    Ok(result)
}

pub async fn detect_anomalies(
    state: &DataBiState,
    dataset_id: i64,
    field_name: Option<&str>,
    operator_name: Option<&str>,
) -> Result<Value, GatewayError> {
    let fname = field_name
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::BadRequest("字段名不能为空".to_string()))?;

    let key = format!("anomaly-detect:{}:{}", dataset_id, fname);
    if let Some(cached) = state.ai_cache.get(&key).await {
        return Ok(cached);
    }

    let fields_data = dw_client::get_dataset_fields(state, dataset_id, None, operator_name).await?;
    let fields = extract_fields(&fields_data);
    let target_idx = fields
        .iter()
        .position(|f| {
            let n = f
                .get("name")
                .or_else(|| f.get("originName"))
                .and_then(|v| v.as_str())
                .unwrap_or("");
            n == fname
        })
        .ok_or_else(|| GatewayError::BadRequest(format!("未找到字段: {}", fname)))?;

    let target_field = &fields[target_idx];
    let target_name = target_field.get("name").and_then(|v| v.as_str()).unwrap_or(fname);
    let target_origin = target_field.get("originName").and_then(|v| v.as_str()).unwrap_or("");
    let lookup_names = [fname, target_name, target_origin];

    let mut query = Map::new();
    query.insert("datasetId".to_string(), json!(dataset_id));
    query.insert("limit".to_string(), json!(10000));
    let chart_data = dw_client::get_chart_data(state, query, None, operator_name).await?;
    let data = chart_data
        .get("data")
        .and_then(|v| v.as_array())
        .cloned()
        .unwrap_or_default();

    let values = extract_numeric_column(&data, target_idx, &lookup_names);
    if values.is_empty() {
        return Err(GatewayError::BadRequest(format!(
            "字段[{}]无有效数值数据",
            fname
        )));
    }
    let mean = values.iter().sum::<f64>() / values.len() as f64;
    let variance = values.iter().map(|v| (v - mean).powi(2)).sum::<f64>() / values.len() as f64;
    let std_dev = variance.sqrt();

    let mut anomalies = Vec::new();
    for (row_idx, row) in data.iter().enumerate() {
        if let Some(val) = extract_cell(row, target_idx, &lookup_names).and_then(cell_to_f64) {
            let z = if std_dev.abs() < 1e-9 {
                0.0
            } else {
                (val - mean) / std_dev
            };
            if z.abs() > 2.0 {
                anomalies.push(json!({
                    "index": row_idx,
                    "value": val,
                    "zScore": round2(z),
                }));
            }
        }
    }

    let result = json!({
        "anomalies": anomalies,
        "mean": round2(mean),
        "stdDev": round2(std_dev),
    });
    state.ai_cache.insert(key, result.clone()).await;
    Ok(result)
}
