//! 大屏模板服务：模板 CRUD、ZIP 打包与防炸弹导入、使用模板新建大屏（含图表重建、数据集探测降级与 ID 重写）。

use crate::config::DataBiState;
use crate::dw_client;
use crate::models::{
    now_cn, parse_json_i64, BiPanelGroup, BiPanelTemplate, BiTemplateUsage, PanelVO,
    TemplateRequest, TemplateUsageVO, TemplateVO,
};
use crate::panel_service;
use admin_infra::next_snowflake_id as next_id;
use gateway_kernel::GatewayError;
use serde_json::{json, Value};
use sqlx::{MySql, QueryBuilder, Row};
use std::collections::{HashMap, HashSet};
use std::io::{Cursor, Read, Write};
use tracing::{info, warn};
use zip::write::SimpleFileOptions;
use zip::{CompressionMethod, ZipArchive, ZipWriter};

const TEMPLATE_JSON_ENTRY: &str = "template.json";
const SUPPORTED_FORMAT_VERSION: i64 = 1;
const MAX_ENTRIES: usize = 64;
const MAX_ENTRY_BYTES: u64 = 10 * 1024 * 1024;
const MAX_TOTAL_BYTES: u64 = 50 * 1024 * 1024;

#[derive(Debug, Clone)]
pub struct TemplatePackage {
    pub name: Option<String>,
    pub panel_style: String,
    pub panel_data: Option<String>,
    pub charts: Option<String>,
    pub snapshot: Option<String>,
}

fn normalize_category(raw: Option<&str>) -> Result<Option<String>, GatewayError> {
    let Some(s) = raw.map(str::trim).filter(|s| !s.is_empty()) else {
        return Ok(None);
    };
    let norm = s.to_ascii_lowercase();
    if matches!(norm.as_str(), "ops" | "overview" | "monitor") {
        Ok(Some(norm))
    } else {
        Err(GatewayError::BadRequest("无效的模板分类".to_string()))
    }
}

fn is_same_identity(owner: Option<&str>, operator_name: Option<&str>) -> bool {
    let (Some(o), Some(p)) = (owner, operator_name) else {
        return false;
    };
    let o = o.trim();
    let p = p.trim();
    !o.is_empty() && !p.is_empty() && o == p
}

fn assure_template_access(
    entity: &BiPanelTemplate,
    operator_name: Option<&str>,
    msg: &str,
) -> Result<(), GatewayError> {
    let owner = entity.create_by.as_deref();
    if owner.is_none_or(|s| s.trim().is_empty())
        || is_same_identity(owner, operator_name)
        || operator_name == Some("admin")
    {
        return Ok(());
    }
    warn!(
        operator = ?operator_name,
        owner = ?owner,
        template_id = entity.id,
        "【等保】模板所有权拦截"
    );
    Err(GatewayError::Forbidden(msg.to_string()))
}

/// 将大屏打包为 `.zip` 模板字节（在 `spawn_blocking` 中执行）
pub async fn write_panel_template_zip(panel: PanelVO) -> Result<Vec<u8>, GatewayError> {
    tokio::task::spawn_blocking(move || -> Result<Vec<u8>, GatewayError> {
        let manifest = json!({
            "formatVersion": SUPPORTED_FORMAT_VERSION,
            "name": panel.name,
            "panelStyle": panel.panel_style,
            "panelData": panel.panel_data,
            "charts": panel.charts,
            "snapshot": panel.snapshot,
            "exportedAt": now_cn().format("%Y-%m-%dT%H:%M:%S").to_string(),
        });
        let payload = serde_json::to_vec(&manifest)
            .map_err(|e| GatewayError::Internal(format!("serialize template manifest failed: {}", e)))?;

        let mut cursor = Cursor::new(Vec::new());
        {
            let mut zip = ZipWriter::new(&mut cursor);
            let opts = SimpleFileOptions::default().compression_method(CompressionMethod::Deflated);
            zip.start_file(TEMPLATE_JSON_ENTRY, opts)
                .map_err(|e| GatewayError::Internal(format!("zip start_file failed: {}", e)))?;
            zip.write_all(&payload)
                .map_err(|e| GatewayError::Internal(format!("zip write failed: {}", e)))?;
            zip.finish()
                .map_err(|e| GatewayError::Internal(format!("zip finish failed: {}", e)))?;
        }
        Ok(cursor.into_inner())
    })
    .await
    .map_err(|e| GatewayError::Internal(format!("zip join failed: {}", e)))?
}

/// 防解压炸弹流式解析模板 ZIP（条目数 <= 64，单条目 <= 10MB，总解压 <= 50MB）
pub fn parse_template_zip_sync(bytes: &[u8]) -> Result<TemplatePackage, GatewayError> {
    let reader = Cursor::new(bytes);
    let mut archive = ZipArchive::new(reader).map_err(|_| {
        GatewayError::BadRequest("模板压缩包读取失败，请确认文件为有效的 zip 格式".to_string())
    })?;

    if archive.len() > MAX_ENTRIES {
        return Err(GatewayError::BadRequest(
            "模板包含条目过多，疑似非法文件，请重新导出后再上传".to_string(),
        ));
    }

    let mut total_uncompressed: u64 = 0;
    let mut manifest_json: Option<String> = None;
    let mut buf = [0u8; 8192];

    for i in 0..archive.len() {
        let mut entry = archive.by_index(i).map_err(|_| {
            GatewayError::BadRequest("模板压缩包读取失败，请确认文件为有效的 zip 格式".to_string())
        })?;
        let is_manifest = entry.name() == TEMPLATE_JSON_ENTRY;
        let mut entry_bytes: Vec<u8> = Vec::new();
        loop {
            let n = entry.read(&mut buf).map_err(|_| {
                GatewayError::BadRequest(
                    "模板压缩包读取失败，请确认文件为有效的 zip 格式".to_string(),
                )
            })?;
            if n == 0 {
                break;
            }
            total_uncompressed += n as u64;
            if total_uncompressed > MAX_TOTAL_BYTES {
                return Err(GatewayError::BadRequest(
                    "模板包解压总量超出限制（超过 50MB），疑似非法文件".to_string(),
                ));
            }
            if is_manifest {
                if (entry_bytes.len() + n) as u64 > MAX_ENTRY_BYTES {
                    return Err(GatewayError::BadRequest(
                        "模板清单文件过大（解压后超过 10MB），疑似非法文件".to_string(),
                    ));
                }
                entry_bytes.extend_from_slice(&buf[..n]);
            }
        }
        if is_manifest {
            manifest_json = Some(String::from_utf8(entry_bytes).map_err(|_| {
                GatewayError::BadRequest("模板清单不是合法的 UTF-8 JSON".to_string())
            })?);
        }
    }

    let json_str = manifest_json
        .filter(|s| !s.trim().is_empty())
        .ok_or_else(|| {
            GatewayError::BadRequest(format!(
                "模板包缺少 {}，请确认上传的是驾驶舱模板导出文件",
                TEMPLATE_JSON_ENTRY
            ))
        })?;

    let root: Value = serde_json::from_str(&json_str)
        .map_err(|_| GatewayError::BadRequest("模板清单不是合法的 JSON".to_string()))?;
    let version = root
        .get("formatVersion")
        .and_then(|v| v.as_i64())
        .unwrap_or(0);
    if version > SUPPORTED_FORMAT_VERSION {
        return Err(GatewayError::BadRequest(format!(
            "模板包版本过高（{}），当前支持到 v{}",
            version, SUPPORTED_FORMAT_VERSION
        )));
    }
    let panel_style = root
        .get("panelStyle")
        .and_then(|v| v.as_str())
        .filter(|s| !s.trim().is_empty())
        .ok_or_else(|| GatewayError::BadRequest("模板清单缺少 panelStyle，无法导入".to_string()))?
        .to_string();
    let panel_data = root
        .get("panelData")
        .and_then(|v| v.as_str())
        .map(ToString::to_string);
    let name = root
        .get("name")
        .and_then(|v| v.as_str())
        .map(ToString::to_string);
    let snapshot = root
        .get("snapshot")
        .and_then(|v| v.as_str())
        .map(ToString::to_string);
    let charts = match root.get("charts") {
        Some(v) if v.is_array() => Some(v.to_string()),
        _ => None,
    };

    Ok(TemplatePackage {
        name,
        panel_style,
        panel_data,
        charts,
        snapshot,
    })
}

pub async fn list(state: &DataBiState) -> Result<Vec<TemplateVO>, GatewayError> {
    let rows: Vec<BiPanelTemplate> = sqlx::query_as(
        "SELECT id, name, template_type, category, panel_style, panel_data, charts, snapshot, \
         create_by, create_time FROM bi_panel_template ORDER BY create_time DESC",
    )
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query templates failed: {}", e)))?;
    Ok(rows.into_iter().map(TemplateVO::from).collect())
}

pub async fn get_by_id(state: &DataBiState, id: i64) -> Result<TemplateVO, GatewayError> {
    let row: BiPanelTemplate = sqlx::query_as(
        "SELECT id, name, template_type, category, panel_style, panel_data, charts, snapshot, \
         create_by, create_time FROM bi_panel_template WHERE id = ?",
    )
    .bind(id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query template failed: {}", e)))?
    .ok_or_else(|| GatewayError::BadRequest("模板不存在".to_string()))?;
    Ok(TemplateVO::from(row))
}

pub async fn save(
    state: &DataBiState,
    req: &TemplateRequest,
    operator_name: Option<&str>,
) -> Result<TemplateVO, GatewayError> {
    if let Some(tid) = req.id {
        let mut entity: BiPanelTemplate = sqlx::query_as(
            "SELECT id, name, template_type, category, panel_style, panel_data, charts, snapshot, \
             create_by, create_time FROM bi_panel_template WHERE id = ?",
        )
        .bind(tid)
        .fetch_optional(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query template failed: {}", e)))?
        .ok_or_else(|| GatewayError::BadRequest("模板不存在".to_string()))?;

        assure_template_access(&entity, operator_name, "仅模板创建者可执行该操作")?;
        if let Some(ref n) = req.name {
            entity.name = n.clone();
        }
        if let Some(ref ps) = req.panel_style {
            entity.panel_style = Some(ps.clone());
        }
        if let Some(ref pd) = req.panel_data {
            entity.panel_data = Some(pd.clone());
        }
        if let Some(ref c) = req.charts {
            entity.charts = Some(c.clone());
        }
        if let Some(ref snap) = req.snapshot {
            entity.snapshot = Some(snap.clone());
        }
        if req.category.is_some() {
            entity.category = normalize_category(req.category.as_deref())?;
        }

        sqlx::query(
            "UPDATE bi_panel_template SET name = ?, category = ?, panel_style = ?, panel_data = ?, \
             charts = ?, snapshot = ? WHERE id = ?",
        )
        .bind(&entity.name)
        .bind(&entity.category)
        .bind(&entity.panel_style)
        .bind(&entity.panel_data)
        .bind(&entity.charts)
        .bind(&entity.snapshot)
        .bind(entity.id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("update template failed: {}", e)))?;
        return Ok(TemplateVO::from(entity));
    }

    let name = req
        .name
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::BadRequest("模板名称不能为空".to_string()))?
        .to_string();
    let operator = panel_service::require_operator_name(operator_name)?.to_string();
    let category = normalize_category(req.category.as_deref())?;
    let template_type = req
        .template_type
        .clone()
        .unwrap_or_else(|| "self".to_string());

    let (panel_style, panel_data, charts) = if let Some(src_pid) = req.source_panel_id {
        panel_service::assure_write_access(state, src_pid, Some(&operator)).await?;
        let src: BiPanelGroup = sqlx::query_as(
            "SELECT id, name, pid, level, node_type, panel_style, panel_data, snapshot, status, \
             publish_scope, is_home, is_default, create_by, create_time, update_by, update_time, deleted \
             FROM bi_panel_group WHERE id = ? AND deleted = 0",
        )
        .bind(src_pid)
        .fetch_optional(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query source panel failed: {}", e)))?
        .ok_or_else(|| GatewayError::BadRequest("源驾驶舱不存在".to_string()))?;
        let src_charts = panel_service::select_charts_by_panel_id(state, src_pid).await?;
        let charts_json = serde_json::to_string(&src_charts)
            .map_err(|_| GatewayError::Internal("模板图表数据处理失败，请稍后重试".to_string()))?;
        (src.panel_style, src.panel_data, Some(charts_json))
    } else {
        (
            req.panel_style.clone(),
            req.panel_data.clone(),
            req.charts.clone(),
        )
    };

    let id = next_id();
    sqlx::query(
        "INSERT INTO bi_panel_template \
         (id, name, template_type, category, panel_style, panel_data, charts, snapshot, create_by, create_time) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW())",
    )
    .bind(id)
    .bind(&name)
    .bind(&template_type)
    .bind(&category)
    .bind(&panel_style)
    .bind(&panel_data)
    .bind(&charts)
    .bind(&req.snapshot)
    .bind(&operator)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("insert template failed: {}", e)))?;

    Ok(TemplateVO {
        id,
        name,
        template_type: Some(template_type),
        category,
        panel_style,
        panel_data,
        charts,
        snapshot: req.snapshot.clone(),
        create_by: Some(operator),
        create_time: Some(now_cn()),
    })
}

pub async fn import_from_zip(
    state: &DataBiState,
    file_bytes: Vec<u8>,
    original_filename: Option<String>,
    create_by: Option<&str>,
    category: Option<&str>,
) -> Result<TemplateVO, GatewayError> {
    if file_bytes.is_empty() {
        return Err(GatewayError::BadRequest(
            "请选择要导入的模板压缩包".to_string(),
        ));
    }
    let norm_cat = normalize_category(category)?;
    let pkg = tokio::task::spawn_blocking(move || parse_template_zip_sync(&file_bytes))
        .await
        .map_err(|e| GatewayError::Internal(format!("zip parse join failed: {}", e)))??;

    let fallback_name = original_filename.map(|f| {
        if f.to_ascii_lowercase().ends_with(".zip") && f.len() > 4 {
            f[..f.len() - 4].to_string()
        } else {
            f
        }
    });
    let name = pkg
        .name
        .filter(|s| !s.trim().is_empty())
        .or(fallback_name)
        .filter(|s| !s.trim().is_empty())
        .ok_or_else(|| GatewayError::BadRequest("模板名称为空，无法导入".to_string()))?;

    let id = next_id();
    let cb = create_by.map(ToString::to_string);
    sqlx::query(
        "INSERT INTO bi_panel_template \
         (id, name, template_type, category, panel_style, panel_data, charts, snapshot, create_by, create_time) \
         VALUES (?, ?, 'self', ?, ?, ?, ?, ?, ?, NOW())",
    )
    .bind(id)
    .bind(&name)
    .bind(&norm_cat)
    .bind(&pkg.panel_style)
    .bind(&pkg.panel_data)
    .bind(&pkg.charts)
    .bind(&pkg.snapshot)
    .bind(&cb)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("insert imported template failed: {}", e)))?;

    Ok(TemplateVO {
        id,
        name,
        template_type: Some("self".to_string()),
        category: norm_cat,
        panel_style: Some(pkg.panel_style),
        panel_data: pkg.panel_data,
        charts: pkg.charts,
        snapshot: pkg.snapshot,
        create_by: cb,
        create_time: Some(now_cn()),
    })
}

fn mark_chart_unbound(custom_attr: Option<&str>) -> String {
    let mut obj = match custom_attr.map(str::trim).filter(|s| !s.is_empty()) {
        Some(raw) => match serde_json::from_str::<Value>(raw) {
            Ok(Value::Object(m)) => m,
            _ => serde_json::Map::new(),
        },
        None => serde_json::Map::new(),
    };
    obj.insert("unbound".to_string(), Value::Bool(true));
    serde_json::to_string(&Value::Object(obj)).unwrap_or_else(|_| r#"{"unbound":true}"#.to_string())
}

/// 重写 `panelData` 中的图表 ID（兼容 `{order, layouts}` 对象布局和 `[...]` 数组布局）
pub fn rewrite_panel_data_chart_ids(
    panel_data: Option<&str>,
    id_map: &HashMap<String, String>,
) -> Option<String> {
    let raw = panel_data?;
    if raw.trim().is_empty() || id_map.is_empty() {
        return Some(raw.to_string());
    }
    let Ok(mut root) = serde_json::from_str::<Value>(raw) else {
        return Some(raw.to_string());
    };
    if let Value::Object(ref mut map) = root {
        let has_order = map.get("order").is_some_and(|v| v.is_array());
        let has_layouts = map.get("layouts").is_some_and(|v| v.is_object());
        if has_order && has_layouts {
            if let Some(Value::Array(order)) = map.get_mut("order") {
                for item in order.iter_mut() {
                    let key = match item {
                        Value::String(s) => s.clone(),
                        ref other => other.to_string(),
                    };
                    if let Some(mapped) = id_map.get(&key) {
                        *item = Value::String(mapped.clone());
                    }
                }
            }
            if let Some(Value::Object(layouts)) = map.get_mut("layouts") {
                let keys: Vec<String> = layouts.keys().cloned().collect();
                for k in keys {
                    if let Some(mapped) = id_map.get(&k) {
                        if let Some(val) = layouts.remove(&k) {
                            layouts.insert(mapped.clone(), val);
                        }
                    }
                }
            }
            return serde_json::to_string(&root).ok().or_else(|| Some(raw.to_string()));
        }
    } else if let Value::Array(ref mut arr) = root {
        for item in arr.iter_mut() {
            let key = match item {
                Value::String(s) => s.clone(),
                ref other => other.to_string(),
            };
            if let Some(mapped) = id_map.get(&key) {
                *item = Value::String(mapped.clone());
            }
        }
        return serde_json::to_string(&root).ok().or_else(|| Some(raw.to_string()));
    }
    Some(raw.to_string())
}

/// 使用模板新建大屏（含同名防冲突、图表重建、数据集存在性降级、ID 重写、使用记录落库）
pub async fn use_template(
    state: &DataBiState,
    template_id: i64,
    user_id: Option<i64>,
    username: Option<&str>,
    real_name: Option<&str>,
    panel_name: Option<&str>,
) -> Result<PanelVO, GatewayError> {
    let uid = panel_service::require_authenticated_user(user_id)?;
    let template: BiPanelTemplate = sqlx::query_as(
        "SELECT id, name, template_type, category, panel_style, panel_data, charts, snapshot, \
         create_by, create_time FROM bi_panel_template WHERE id = ?",
    )
    .bind(template_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query template failed: {}", e)))?
    .ok_or_else(|| GatewayError::BadRequest("模板不存在".to_string()))?;

    let base_name = panel_name
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(&template.name);
    let mut final_name = base_name.to_string();
    let mut suffix = 2usize;
    while panel_service::count_name_conflict(state, None, &final_name, "panel", 0, username).await?
        > 0
    {
        final_name = format!("{}({})", base_name, suffix);
        suffix += 1;
    }

    let new_panel_id = next_id();
    let mut panel_data = template.panel_data.clone();

    // 事务外先探测模板引用的数据集存在性（最多 N 次远程探测）
    let parsed_charts: Vec<Value> = template
        .charts
        .as_deref()
        .filter(|s| !s.trim().is_empty())
        .and_then(|s| serde_json::from_str::<Value>(s).ok())
        .and_then(|v| v.as_array().cloned())
        .unwrap_or_default();

    let mut dataset_probe: HashMap<i64, Option<bool>> = HashMap::new();
    for cn in &parsed_charts {
        if let Some(tid) = cn.get("tableId").and_then(parse_json_i64) {
            if let std::collections::hash_map::Entry::Vacant(e) = dataset_probe.entry(tid) {
                let exists = dw_client::dataset_has_fields(state, tid).await;
                e.insert(exists);
            }
        }
    }

    let mut id_map: HashMap<String, String> = HashMap::new();
    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    for cn in &parsed_charts {
        let new_cid = next_id();
        let table_id = cn.get("tableId").and_then(parse_json_i64);
        let mut custom_attr = cn
            .get("customAttr")
            .and_then(|v| v.as_str())
            .map(ToString::to_string);
        if let Some(tid) = table_id {
            if dataset_probe.get(&tid).copied().flatten() == Some(false) {
                custom_attr = Some(mark_chart_unbound(custom_attr.as_deref()));
            }
        }
        let cname = cn
            .get("name")
            .and_then(|v| v.as_str())
            .unwrap_or("未命名图表");
        let ctype = cn.get("type").and_then(|v| v.as_str()).unwrap_or("bar");
        sqlx::query(
            "INSERT INTO bi_chart_view \
             (id, name, title, panel_id, table_id, `type`, render, x_axis, x_axis_ext, y_axis, \
              y_axis_ext, custom_attr, custom_style, custom_filter, result_count, refresh_enable, \
              refresh_time, linkage_config, jump_config, drill_config, advanced_config, create_time, update_time) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())",
        )
        .bind(new_cid)
        .bind(cname)
        .bind(cn.get("title").and_then(|v| v.as_str()))
        .bind(new_panel_id)
        .bind(table_id)
        .bind(ctype)
        .bind(cn.get("render").and_then(|v| v.as_str()))
        .bind(cn.get("xAxis").and_then(|v| v.as_str()))
        .bind(cn.get("xAxisExt").and_then(|v| v.as_str()))
        .bind(cn.get("yAxis").and_then(|v| v.as_str()))
        .bind(cn.get("yAxisExt").and_then(|v| v.as_str()))
        .bind(&custom_attr)
        .bind(cn.get("customStyle").and_then(|v| v.as_str()))
        .bind(cn.get("customFilter").and_then(|v| v.as_str()))
        .bind(cn.get("resultCount").and_then(|v| v.as_i64()).map(|n| n as i32))
        .bind(cn.get("refreshEnable").and_then(|v| v.as_i64()).map(|n| n as i32))
        .bind(cn.get("refreshTime").and_then(|v| v.as_i64()).map(|n| n as i32))
        .bind(cn.get("linkageConfig").and_then(|v| v.as_str()))
        .bind(cn.get("jumpConfig").and_then(|v| v.as_str()))
        .bind(cn.get("drillConfig").and_then(|v| v.as_str()))
        .bind(cn.get("advancedConfig").and_then(|v| v.as_str()))
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("insert rebuilt chart failed: {}", e)))?;

        if let Some(old_id) = cn.get("id").and_then(parse_json_i64) {
            id_map.insert(old_id.to_string(), new_cid.to_string());
        }
    }

    if !id_map.is_empty() {
        panel_data = rewrite_panel_data_chart_ids(panel_data.as_deref(), &id_map);
    }

    sqlx::query(
        "INSERT INTO bi_panel_group \
         (id, name, pid, level, node_type, panel_style, panel_data, snapshot, status, \
          publish_scope, is_home, is_default, create_by, create_time, update_by, update_time, deleted) \
         VALUES (?, ?, 0, 1, 'panel', ?, ?, ?, 'draft', 'ALL', 0, 0, ?, NOW(), ?, NOW(), 0)",
    )
    .bind(new_panel_id)
    .bind(&final_name)
    .bind(&template.panel_style)
    .bind(&panel_data)
    .bind(&template.snapshot)
    .bind(username)
    .bind(username)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("insert panel from template failed: {}", e)))?;

    sqlx::query(
        "INSERT INTO bi_template_usage (id, template_id, panel_id, user_id, username, real_name, create_time) \
         VALUES (?, ?, ?, ?, ?, ?, NOW())",
    )
    .bind(next_id())
    .bind(template_id)
    .bind(new_panel_id)
    .bind(uid)
    .bind(username)
    .bind(real_name)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("insert template usage failed: {}", e)))?;

    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit use_template tx failed: {}", e)))?;

    info!(template_id, new_panel_id, name = %final_name, "[useTemplate] 模板使用完成");
    Ok(PanelVO {
        id: new_panel_id,
        name: final_name,
        pid: 0,
        level: 1,
        node_type: "panel".to_string(),
        panel_style: template.panel_style,
        panel_data,
        snapshot: template.snapshot,
        status: Some("draft".to_string()),
        publish_scope: Some("ALL".to_string()),
        is_home: Some(0),
        is_default: Some(0),
        create_by: username.map(ToString::to_string),
        create_time: Some(now_cn()),
        update_time: Some(now_cn()),
        can_edit: Some(true),
        home_source: None,
        personal_home_id: None,
        children: None,
        charts: None,
        designs: None,
    })
}

pub async fn list_usages(
    state: &DataBiState,
    template_id: i64,
    operator_name: Option<&str>,
) -> Result<Vec<TemplateUsageVO>, GatewayError> {
    let meta: BiPanelTemplate = sqlx::query_as(
        "SELECT id, name, template_type, category, NULL AS panel_style, NULL AS panel_data, \
         NULL AS charts, NULL AS snapshot, create_by, create_time \
         FROM bi_panel_template WHERE id = ?",
    )
    .bind(template_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query template meta failed: {}", e)))?
    .ok_or_else(|| GatewayError::BadRequest("模板不存在".to_string()))?;

    assure_template_access(&meta, operator_name, "仅模板创建者可查看使用记录")?;

    let usages: Vec<BiTemplateUsage> = sqlx::query_as(
        "SELECT id, template_id, panel_id, user_id, username, real_name, create_time \
         FROM bi_template_usage WHERE template_id = ? ORDER BY create_time DESC",
    )
    .bind(template_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query usages failed: {}", e)))?;

    let panel_ids: Vec<i64> = usages
        .iter()
        .map(|u| u.panel_id)
        .collect::<HashSet<_>>()
        .into_iter()
        .collect();
    let mut panel_names: HashMap<i64, String> = HashMap::new();
    if !panel_ids.is_empty() {
        let mut qb: QueryBuilder<MySql> =
            QueryBuilder::new("SELECT id, name FROM bi_panel_group WHERE deleted = 0 AND id IN (");
        let mut sep = qb.separated(", ");
        for pid in panel_ids {
            sep.push_bind(pid);
        }
        qb.push(")");
        if let Ok(rows) = qb.build().fetch_all(&state.db).await {
            for r in rows {
                let id: i64 = r.try_get("id").unwrap_or(0);
                let name: String = r.try_get("name").unwrap_or_default();
                panel_names.insert(id, name);
            }
        }
    }

    Ok(usages
        .into_iter()
        .map(|u| {
            let pid = u.panel_id;
            let mut vo = TemplateUsageVO::from(u);
            vo.panel_name = Some(
                panel_names
                    .get(&pid)
                    .cloned()
                    .unwrap_or_else(|| "（驾驶舱已删除）".to_string()),
            );
            vo
        })
        .collect())
}

pub async fn delete(
    state: &DataBiState,
    id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    let entity: BiPanelTemplate = sqlx::query_as(
        "SELECT id, name, template_type, category, NULL AS panel_style, NULL AS panel_data, \
         NULL AS charts, NULL AS snapshot, create_by, create_time \
         FROM bi_panel_template WHERE id = ?",
    )
    .bind(id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query template failed: {}", e)))?
    .ok_or_else(|| GatewayError::BadRequest("模板不存在".to_string()))?;

    if entity.template_type.as_deref() == Some("system") {
        return Err(GatewayError::BadRequest("系统预置模板不能删除".to_string()));
    }
    assure_template_access(&entity, operator_name, "仅模板创建者可执行该操作")?;
    sqlx::query("DELETE FROM bi_panel_template WHERE id = ?")
        .bind(id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete template failed: {}", e)))?;
    Ok(())
}

pub async fn apply_to_panel(
    state: &DataBiState,
    template_id: i64,
    panel_id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    let template: BiPanelTemplate = sqlx::query_as(
        "SELECT id, name, template_type, category, panel_style, panel_data, charts, snapshot, \
         create_by, create_time FROM bi_panel_template WHERE id = ?",
    )
    .bind(template_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query template failed: {}", e)))?
    .ok_or_else(|| GatewayError::BadRequest("模板不存在".to_string()))?;

    panel_service::assure_write_access(state, panel_id, operator_name).await?;
    let _ = panel_service::select_meta_by_id(state, panel_id)
        .await?
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;

    sqlx::query(
        "UPDATE bi_panel_group SET panel_style = COALESCE(?, panel_style), \
         panel_data = COALESCE(?, panel_data), update_time = NOW() WHERE id = ? AND deleted = 0",
    )
    .bind(&template.panel_style)
    .bind(&template.panel_data)
    .bind(panel_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("apply template failed: {}", e)))?;
    Ok(())
}
