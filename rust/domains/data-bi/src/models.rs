//! `data-bi` 全部实体、VO 与请求 DTO（与 Java `api/data-bi` 1:1 字段与序列化契约对齐）。

use chrono::NaiveDateTime;
use serde::{Deserialize, Deserializer, Serialize, Serializer};

/// 将 Snowflake `i64` 序列化为字符串（对齐 Java `@JsonSerialize(using = ToStringSerializer.class)`）
pub fn ser_i64_str<S: Serializer>(v: &i64, s: S) -> Result<S::Ok, S::Error> {
    s.serialize_str(&v.to_string())
}

pub fn ser_opt_i64_str<S: Serializer>(v: &Option<i64>, s: S) -> Result<S::Ok, S::Error> {
    match v {
        Some(n) => s.serialize_str(&n.to_string()),
        None => s.serialize_none(),
    }
}

/// 兼容前端传数字或字符串 ID
pub fn de_i64_flex<'de, D: Deserializer<'de>>(d: D) -> Result<i64, D::Error> {
    let v = serde_json::Value::deserialize(d)?;
    parse_json_i64(&v).ok_or_else(|| serde::de::Error::custom("ID格式无效"))
}

pub fn de_opt_i64_flex<'de, D: Deserializer<'de>>(d: D) -> Result<Option<i64>, D::Error> {
    let opt = Option::<serde_json::Value>::deserialize(d)?;
    match opt {
        None | Some(serde_json::Value::Null) => Ok(None),
        Some(serde_json::Value::String(s)) if s.trim().is_empty() => Ok(None),
        Some(v) => parse_json_i64(&v)
            .map(Some)
            .ok_or_else(|| serde::de::Error::custom("ID格式无效")),
    }
}

pub fn de_opt_vec_i64_flex<'de, D: Deserializer<'de>>(
    d: D,
) -> Result<Option<Vec<i64>>, D::Error> {
    let opt = Option::<Vec<serde_json::Value>>::deserialize(d)?;
    match opt {
        None => Ok(None),
        Some(items) => {
            let mut out = Vec::with_capacity(items.len());
            for item in items {
                let n = parse_json_i64(&item)
                    .ok_or_else(|| serde::de::Error::custom("ID格式无效"))?;
                out.push(n);
            }
            Ok(Some(out))
        }
    }
}

pub fn parse_json_i64(v: &serde_json::Value) -> Option<i64> {
    match v {
        serde_json::Value::Number(n) => n.as_i64(),
        serde_json::Value::String(s) => s.trim().parse::<i64>().ok(),
        _ => None,
    }
}

/// `yyyy-MM-dd HH:mm:ss` 序列化（用于 `HomeScopeVO.updateTime`）
pub fn ser_opt_dt_space<S: Serializer>(v: &Option<NaiveDateTime>, s: S) -> Result<S::Ok, S::Error> {
    match v {
        Some(dt) => s.serialize_str(&dt.format("%Y-%m-%d %H:%M:%S").to_string()),
        None => s.serialize_none(),
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// 通用请求体 DTO
// ═══════════════════════════════════════════════════════════════════════════

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IdSo {
    #[serde(deserialize_with = "de_i64_flex")]
    pub id: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PanelIdSo {
    #[serde(deserialize_with = "de_i64_flex")]
    pub panel_id: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DatasetIdSo {
    #[serde(deserialize_with = "de_i64_flex")]
    pub dataset_id: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FavoriteToggleRequest {
    pub target_type: String,
    #[serde(deserialize_with = "de_i64_flex")]
    pub target_id: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PublishedChartQuerySo {
    #[serde(deserialize_with = "de_i64_flex")]
    pub panel_id: i64,
    #[serde(deserialize_with = "de_i64_flex")]
    pub chart_id: i64,
    pub custom_filter: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PanelViewRequest {
    pub link_id: Option<String>,
    pub pwd: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PanelViewChartRequest {
    pub link_id: Option<String>,
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub chart_id: Option<i64>,
    pub pwd: Option<String>,
    pub custom_filter: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PanelRequest {
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub id: Option<i64>,
    pub name: Option<String>,
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub pid: Option<i64>,
    pub node_type: Option<String>,
    pub panel_style: Option<String>,
    pub panel_data: Option<String>,
    pub snapshot: Option<String>,
    pub status: Option<String>,
    pub keyword: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PublishRequest {
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub id: Option<i64>,
    pub scope: Option<String>,
    #[serde(default, deserialize_with = "de_opt_vec_i64_flex")]
    pub target_user_ids: Option<Vec<i64>>,
    #[serde(default, deserialize_with = "de_opt_vec_i64_flex")]
    pub target_role_ids: Option<Vec<i64>>,
    #[serde(default, deserialize_with = "de_opt_vec_i64_flex")]
    pub target_role_group_ids: Option<Vec<i64>>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HomeScopeRequest {
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub panel_id: Option<i64>,
    pub scope_type: Option<String>,
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub scope_id: Option<i64>,
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub target_user_id: Option<i64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HomeScopeDeleteRequest {
    pub scope_type: String,
    #[serde(deserialize_with = "de_i64_flex")]
    pub scope_id: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LinkRequest {
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub panel_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub valid: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub enable_pwd: Option<i32>,
    pub pwd: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub expire_days: Option<i32>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ShareRequest {
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub panel_id: Option<i64>,
    pub target_type: Option<String>,
    #[serde(default, deserialize_with = "de_opt_vec_i64_flex")]
    pub target_ids: Option<Vec<i64>>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChartSaveRequest {
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub id: Option<i64>,
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub panel_id: Option<i64>,
    pub name: Option<String>,
    pub title: Option<String>,
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub table_id: Option<i64>,
    #[serde(rename = "type")]
    pub chart_type: Option<String>,
    pub render: Option<String>,
    pub x_axis: Option<String>,
    pub x_axis_ext: Option<String>,
    pub y_axis: Option<String>,
    pub y_axis_ext: Option<String>,
    pub custom_attr: Option<String>,
    pub custom_style: Option<String>,
    pub custom_filter: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub result_count: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub refresh_enable: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub refresh_time: Option<i32>,
    pub linkage_config: Option<String>,
    pub jump_config: Option<String>,
    pub drill_config: Option<String>,
    pub advanced_config: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChartBatchSaveRequest {
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub panel_id: Option<i64>,
    pub charts: Option<Vec<ChartSaveRequest>>,
    pub deleted_ids: Option<Vec<String>>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FilterSaveRequest {
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub id: Option<i64>,
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub panel_id: Option<i64>,
    pub component_id: Option<String>,
    pub filter_type: Option<String>,
    pub field_name: Option<String>,
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub dataset_id: Option<i64>,
    pub label: Option<String>,
    pub default_value: Option<String>,
    pub options_json: Option<String>,
    pub style_json: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub required: Option<i32>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TemplateRequest {
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub id: Option<i64>,
    pub name: Option<String>,
    pub template_type: Option<String>,
    pub category: Option<String>,
    pub panel_style: Option<String>,
    pub panel_data: Option<String>,
    pub charts: Option<String>,
    pub snapshot: Option<String>,
    pub create_by: Option<String>,
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub source_panel_id: Option<i64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TemplateApplySo {
    #[serde(deserialize_with = "de_i64_flex")]
    pub template_id: i64,
    #[serde(deserialize_with = "de_i64_flex")]
    pub panel_id: i64,
}

// ═══════════════════════════════════════════════════════════════════════════
// 数据库实体 & VO
// ═══════════════════════════════════════════════════════════════════════════

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct BiPanelGroup {
    pub id: i64,
    pub name: String,
    pub pid: i64,
    pub level: i32,
    pub node_type: String,
    pub panel_style: Option<String>,
    pub panel_data: Option<String>,
    pub snapshot: Option<String>,
    pub status: Option<String>,
    pub publish_scope: Option<String>,
    pub is_home: Option<i8>,
    pub is_default: Option<i8>,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_by: Option<String>,
    pub update_time: Option<NaiveDateTime>,
    pub deleted: i32,
}

#[derive(Debug, Clone, sqlx::FromRow)]
pub struct PanelMetaRow {
    pub id: i64,
    pub name: String,
    pub pid: i64,
    pub level: i32,
    pub node_type: String,
    pub status: Option<String>,
    pub publish_scope: Option<String>,
    pub is_home: Option<i8>,
    pub is_default: Option<i8>,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_by: Option<String>,
    pub update_time: Option<NaiveDateTime>,
    pub deleted: i32,
}

#[derive(Debug, Clone, sqlx::FromRow)]
pub struct PanelTreeRow {
    pub id: i64,
    pub name: String,
    pub pid: i64,
    pub level: i32,
    pub node_type: String,
    pub snapshot: Option<String>,
    pub status: Option<String>,
    pub publish_scope: Option<String>,
    pub is_home: Option<i8>,
    pub is_default: Option<i8>,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_by: Option<String>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct BiChartView {
    #[serde(deserialize_with = "de_i64_flex")]
    pub id: i64,
    pub name: String,
    pub title: Option<String>,
    #[serde(deserialize_with = "de_i64_flex")]
    pub panel_id: i64,
    #[serde(default, deserialize_with = "de_opt_i64_flex")]
    pub table_id: Option<i64>,
    #[serde(rename = "type")]
    #[sqlx(rename = "type")]
    pub chart_type: String,
    pub render: Option<String>,
    pub x_axis: Option<String>,
    pub x_axis_ext: Option<String>,
    pub y_axis: Option<String>,
    pub y_axis_ext: Option<String>,
    pub custom_attr: Option<String>,
    pub custom_style: Option<String>,
    pub custom_filter: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub result_count: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub refresh_enable: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub refresh_time: Option<i32>,
    pub linkage_config: Option<String>,
    pub jump_config: Option<String>,
    pub drill_config: Option<String>,
    pub advanced_config: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct BiPanelDesign {
    #[serde(serialize_with = "ser_i64_str")]
    pub id: i64,
    #[serde(serialize_with = "ser_i64_str")]
    pub panel_id: i64,
    pub component_id: String,
    pub component_type: String,
    pub component_style: Option<String>,
    pub component_position: Option<String>,
    pub component_details: Option<String>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChartVO {
    #[serde(serialize_with = "ser_i64_str", deserialize_with = "de_i64_flex")]
    pub id: i64,
    pub name: String,
    pub title: Option<String>,
    #[serde(serialize_with = "ser_i64_str", deserialize_with = "de_i64_flex")]
    pub panel_id: i64,
    #[serde(
        serialize_with = "ser_opt_i64_str",
        default,
        deserialize_with = "de_opt_i64_flex"
    )]
    pub table_id: Option<i64>,
    #[serde(rename = "type")]
    pub chart_type: String,
    pub render: Option<String>,
    pub x_axis: Option<String>,
    pub x_axis_ext: Option<String>,
    pub y_axis: Option<String>,
    pub y_axis_ext: Option<String>,
    pub custom_attr: Option<String>,
    pub custom_style: Option<String>,
    pub custom_filter: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub result_count: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub refresh_enable: Option<i32>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i32_flex")]
    pub refresh_time: Option<i32>,
    pub linkage_config: Option<String>,
    pub jump_config: Option<String>,
    pub drill_config: Option<String>,
    pub advanced_config: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
    pub dataset_name: Option<String>,
}

impl From<BiChartView> for ChartVO {
    fn from(e: BiChartView) -> Self {
        Self {
            id: e.id,
            name: e.name,
            title: e.title,
            panel_id: e.panel_id,
            table_id: e.table_id,
            chart_type: e.chart_type,
            render: e.render,
            x_axis: e.x_axis,
            x_axis_ext: e.x_axis_ext,
            y_axis: e.y_axis,
            y_axis_ext: e.y_axis_ext,
            custom_attr: e.custom_attr,
            custom_style: e.custom_style,
            custom_filter: e.custom_filter,
            result_count: e.result_count,
            refresh_enable: e.refresh_enable,
            refresh_time: e.refresh_time,
            linkage_config: e.linkage_config,
            jump_config: e.jump_config,
            drill_config: e.drill_config,
            advanced_config: e.advanced_config,
            create_time: e.create_time,
            update_time: e.update_time,
            dataset_name: None,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PanelVO {
    #[serde(serialize_with = "ser_i64_str")]
    pub id: i64,
    pub name: String,
    #[serde(serialize_with = "ser_i64_str")]
    pub pid: i64,
    pub level: i32,
    pub node_type: String,
    pub panel_style: Option<String>,
    pub panel_data: Option<String>,
    pub snapshot: Option<String>,
    pub status: Option<String>,
    pub publish_scope: Option<String>,
    pub is_home: Option<i32>,
    pub is_default: Option<i32>,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
    pub can_edit: Option<bool>,
    pub home_source: Option<String>,
    #[serde(serialize_with = "ser_opt_i64_str")]
    pub personal_home_id: Option<i64>,
    pub children: Option<Vec<PanelVO>>,
    pub charts: Option<Vec<ChartVO>>,
    pub designs: Option<Vec<BiPanelDesign>>,
}

impl From<BiPanelGroup> for PanelVO {
    fn from(e: BiPanelGroup) -> Self {
        Self {
            id: e.id,
            name: e.name,
            pid: e.pid,
            level: e.level,
            node_type: e.node_type,
            panel_style: e.panel_style,
            panel_data: e.panel_data,
            snapshot: e.snapshot,
            status: e.status,
            publish_scope: e.publish_scope,
            is_home: e.is_home.map(i32::from),
            is_default: e.is_default.map(i32::from),
            create_by: e.create_by,
            create_time: e.create_time,
            update_time: e.update_time,
            can_edit: None,
            home_source: None,
            personal_home_id: None,
            children: None,
            charts: None,
            designs: None,
        }
    }
}

impl From<PanelTreeRow> for PanelVO {
    fn from(e: PanelTreeRow) -> Self {
        Self {
            id: e.id,
            name: e.name,
            pid: e.pid,
            level: e.level,
            node_type: e.node_type,
            panel_style: None,
            panel_data: None,
            snapshot: e.snapshot,
            status: e.status,
            publish_scope: e.publish_scope,
            is_home: e.is_home.map(i32::from),
            is_default: e.is_default.map(i32::from),
            create_by: e.create_by,
            create_time: e.create_time,
            update_time: e.update_time,
            can_edit: None,
            home_source: None,
            personal_home_id: None,
            children: None,
            charts: None,
            designs: None,
        }
    }
}

#[derive(Debug, Clone, sqlx::FromRow)]
pub struct BiPanelPublished {
    pub panel_id: i64,
    pub content: String,
    pub publish_scope: Option<String>,
    pub published_by: Option<String>,
    pub published_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, sqlx::FromRow)]
pub struct BiPanelHomeScope {
    pub id: i64,
    pub scope_type: String,
    pub scope_id: i64,
    pub panel_id: i64,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub update_by: Option<String>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct HomeScopeVO {
    #[serde(serialize_with = "ser_i64_str")]
    pub id: i64,
    pub scope_type: String,
    #[serde(serialize_with = "ser_i64_str")]
    pub scope_id: i64,
    #[serde(serialize_with = "ser_i64_str")]
    pub panel_id: i64,
    pub panel_name: String,
    pub update_by: Option<String>,
    #[serde(serialize_with = "ser_opt_dt_space")]
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, sqlx::FromRow)]
pub struct BiPanelLink {
    pub id: i64,
    pub panel_id: i64,
    pub valid: i32,
    pub enable_pwd: Option<i32>,
    pub pwd: Option<String>,
    pub expire_time: Option<NaiveDateTime>,
    pub create_time: Option<NaiveDateTime>,
    pub token: String,
    #[sqlx(try_from = "OptSqlText")]
    pub context_snapshot: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LinkVO {
    #[serde(serialize_with = "ser_i64_str")]
    pub id: i64,
    #[serde(serialize_with = "ser_i64_str")]
    pub panel_id: i64,
    pub token: String,
    pub context_ready: bool,
    pub valid: i32,
    pub enable_pwd: Option<i32>,
    pub pwd_set: bool,
    pub link_url: String,
    pub expire_time: Option<NaiveDateTime>,
    pub create_time: Option<NaiveDateTime>,
}

impl From<BiPanelLink> for LinkVO {
    fn from(e: BiPanelLink) -> Self {
        let context_ready = e
            .context_snapshot
            .as_deref()
            .is_some_and(|s| !s.trim().is_empty());
        let pwd_set = e.pwd.as_deref().is_some_and(|s| !s.trim().is_empty());
        let link_url = format!("/bi/view/{}", e.token);
        Self {
            id: e.id,
            panel_id: e.panel_id,
            token: e.token,
            context_ready,
            valid: e.valid,
            enable_pwd: e.enable_pwd,
            pwd_set,
            link_url,
            expire_time: e.expire_time,
            create_time: e.create_time,
        }
    }
}

#[derive(Debug, Clone, sqlx::FromRow)]
pub struct BiPanelShare {
    pub id: i64,
    pub panel_id: i64,
    pub target_type: String,
    pub target_id: i64,
    pub create_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ShareVO {
    #[serde(serialize_with = "ser_i64_str")]
    pub id: i64,
    #[serde(serialize_with = "ser_i64_str")]
    pub panel_id: i64,
    pub target_type: String,
    #[serde(serialize_with = "ser_i64_str")]
    pub target_id: i64,
    pub target_name: Option<String>,
    pub create_time: Option<NaiveDateTime>,
}

impl From<BiPanelShare> for ShareVO {
    fn from(e: BiPanelShare) -> Self {
        Self {
            id: e.id,
            panel_id: e.panel_id,
            target_type: e.target_type,
            target_id: e.target_id,
            target_name: None,
            create_time: e.create_time,
        }
    }
}

#[derive(Debug, Clone, sqlx::FromRow)]
pub struct BiPanelFilter {
    pub id: i64,
    pub panel_id: i64,
    pub component_id: String,
    pub filter_type: String,
    pub field_name: Option<String>,
    pub dataset_id: Option<i64>,
    pub label: Option<String>,
    pub default_value: Option<String>,
    pub options_json: Option<String>,
    pub style_json: Option<String>,
    pub required: i8,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct FilterVO {
    #[serde(serialize_with = "ser_i64_str")]
    pub id: i64,
    #[serde(serialize_with = "ser_i64_str")]
    pub panel_id: i64,
    pub component_id: String,
    pub filter_type: String,
    pub field_name: Option<String>,
    #[serde(serialize_with = "ser_opt_i64_str")]
    pub dataset_id: Option<i64>,
    pub label: Option<String>,
    pub default_value: Option<String>,
    pub options_json: Option<String>,
    pub style_json: Option<String>,
    pub required: i32,
    pub create_time: Option<NaiveDateTime>,
    pub update_time: Option<NaiveDateTime>,
}

impl From<BiPanelFilter> for FilterVO {
    fn from(e: BiPanelFilter) -> Self {
        Self {
            id: e.id,
            panel_id: e.panel_id,
            component_id: e.component_id,
            filter_type: e.filter_type,
            field_name: e.field_name,
            dataset_id: e.dataset_id,
            label: e.label,
            default_value: e.default_value,
            options_json: e.options_json,
            style_json: e.style_json,
            required: i32::from(e.required),
            create_time: e.create_time,
            update_time: e.update_time,
        }
    }
}

#[derive(Debug, Clone, Serialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct BiUserFavorite {
    #[serde(serialize_with = "ser_i64_str")]
    pub id: i64,
    #[serde(serialize_with = "ser_i64_str")]
    pub user_id: i64,
    pub target_type: String,
    #[serde(serialize_with = "ser_i64_str")]
    pub target_id: i64,
    pub create_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, sqlx::FromRow)]
pub struct BiPanelTemplate {
    pub id: i64,
    pub name: String,
    pub template_type: Option<String>,
    pub category: Option<String>,
    pub panel_style: Option<String>,
    pub panel_data: Option<String>,
    pub charts: Option<String>,
    pub snapshot: Option<String>,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TemplateVO {
    #[serde(serialize_with = "ser_i64_str")]
    pub id: i64,
    pub name: String,
    pub template_type: Option<String>,
    pub category: Option<String>,
    pub panel_style: Option<String>,
    pub panel_data: Option<String>,
    pub charts: Option<String>,
    pub snapshot: Option<String>,
    pub create_by: Option<String>,
    pub create_time: Option<NaiveDateTime>,
}

impl From<BiPanelTemplate> for TemplateVO {
    fn from(e: BiPanelTemplate) -> Self {
        Self {
            id: e.id,
            name: e.name,
            template_type: e.template_type,
            category: e.category,
            panel_style: e.panel_style,
            panel_data: e.panel_data,
            charts: e.charts,
            snapshot: e.snapshot,
            create_by: e.create_by,
            create_time: e.create_time,
        }
    }
}

#[derive(Debug, Clone, sqlx::FromRow)]
pub struct BiTemplateUsage {
    pub id: i64,
    pub template_id: i64,
    pub panel_id: i64,
    pub user_id: i64,
    pub username: Option<String>,
    pub real_name: Option<String>,
    pub create_time: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TemplateUsageVO {
    #[serde(serialize_with = "ser_i64_str")]
    pub user_id: i64,
    pub username: Option<String>,
    pub real_name: Option<String>,
    #[serde(serialize_with = "ser_i64_str")]
    pub panel_id: i64,
    pub panel_name: Option<String>,
    pub create_time: Option<NaiveDateTime>,
    pub used_at: Option<NaiveDateTime>,
}

impl From<BiTemplateUsage> for TemplateUsageVO {
    fn from(e: BiTemplateUsage) -> Self {
        Self {
            user_id: e.user_id,
            username: e.username,
            real_name: e.real_name,
            panel_id: e.panel_id,
            panel_name: None,
            create_time: e.create_time,
            used_at: e.create_time,
        }
    }
}

/// 中国标准时间（Asia/Shanghai, UTC+8）当前 `NaiveDateTime`
pub fn now_cn() -> NaiveDateTime {
    let offset = chrono::FixedOffset::east_opt(8 * 3600).expect("UTC+8 valid");
    chrono::Utc::now().with_timezone(&offset).naive_local()
}

/// 转义 SQL LIKE 通配符（`\`、`%`、`_`），配合 `ESCAPE '\\\\'`
pub fn escape_sql_like(input: &str) -> String {
    gateway_kernel::sql_like_escape(input)
}


/// 兼容 MySQL/MariaDB `utf8mb4_bin` 排序规则下 `LONGTEXT`/`TEXT` 在二进制协议中被标记为 `BLOB` 的解码包装器。
#[derive(Debug, Clone, Default)]
pub struct SqlText(pub String);

impl sqlx::Type<sqlx::MySql> for SqlText {
    fn type_info() -> sqlx::mysql::MySqlTypeInfo {
        <String as sqlx::Type<sqlx::MySql>>::type_info()
    }
    fn compatible(ty: &sqlx::mysql::MySqlTypeInfo) -> bool {
        <String as sqlx::Type<sqlx::MySql>>::compatible(ty)
            || <Vec<u8> as sqlx::Type<sqlx::MySql>>::compatible(ty)
    }
}

impl<'r> sqlx::Decode<'r, sqlx::MySql> for SqlText {
    fn decode(
        value: sqlx::mysql::MySqlValueRef<'r>,
    ) -> Result<Self, sqlx::error::BoxDynError> {
        let bytes = <Vec<u8> as sqlx::Decode<'r, sqlx::MySql>>::decode(value)?;
        Ok(SqlText(String::from_utf8_lossy(&bytes).into_owned()))
    }
}

impl From<SqlText> for String {
    fn from(v: SqlText) -> Self {
        v.0
    }
}

#[derive(Debug, Clone, Default)]
pub struct OptSqlText(pub Option<String>);

impl sqlx::Type<sqlx::MySql> for OptSqlText {
    fn type_info() -> sqlx::mysql::MySqlTypeInfo {
        <String as sqlx::Type<sqlx::MySql>>::type_info()
    }
    fn compatible(ty: &sqlx::mysql::MySqlTypeInfo) -> bool {
        <SqlText as sqlx::Type<sqlx::MySql>>::compatible(ty)
    }
}

impl<'r> sqlx::Decode<'r, sqlx::MySql> for OptSqlText {
    fn decode(
        value: sqlx::mysql::MySqlValueRef<'r>,
    ) -> Result<Self, sqlx::error::BoxDynError> {
        let opt = <Option<SqlText> as sqlx::Decode<'r, sqlx::MySql>>::decode(value)?;
        Ok(OptSqlText(opt.map(|s| s.0)))
    }
}

impl From<OptSqlText> for Option<String> {
    fn from(v: OptSqlText) -> Self {
        v.0
    }
}
