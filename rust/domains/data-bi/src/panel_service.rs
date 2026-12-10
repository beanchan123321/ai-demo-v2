//! 大屏驾驶舱核心服务：目录树、草稿/发布分离、发布范围授权、5级首页解析、引用反查与所有权收口。

use crate::config::DataBiState;
use crate::models::{
    escape_sql_like, BiChartView, BiPanelDesign, BiPanelGroup, BiPanelHomeScope, BiPanelPublished,
    ChartVO, HomeScopeRequest, HomeScopeVO, PanelMetaRow, PanelRequest, PanelTreeRow, PanelVO,
    PublishRequest,
};
use admin_infra::next_snowflake_id as next_id;
use gateway_kernel::GatewayError;
use serde_json::{json, Value};
use sqlx::{MySql, QueryBuilder, Row};
use std::collections::{HashMap, HashSet};
use tracing::{debug, info, warn};

const NODE_TYPE_PANEL: &str = "panel";
const STATUS_PUBLISHED: &str = "published";
const SCOPE_ALL: &str = "ALL";
const SCOPE_SELECTED: &str = "SELECTED";
const SCOPE_ROLE: &str = "ROLE";
const SCOPE_ROLE_GROUP: &str = "ROLE_GROUP";
const SCOPE_GLOBAL: &str = "GLOBAL";
const SCOPE_USER: &str = "USER";

const DEFAULT_PANEL_STYLE: &str =
    r##"{"width":1920,"height":1080,"backgroundColor":"#131e3a","theme":"dark"}"##;

/// 归属判定（写口径）：仅创建者本人可编辑（双方 trim + 非空，admin 不豁免、无主行 fail-closed）
pub fn is_editable_by(create_by: Option<&str>, operator_name: Option<&str>) -> bool {
    let (Some(c), Some(o)) = (create_by, operator_name) else {
        return false;
    };
    let owner = c.trim();
    let op = o.trim();
    !owner.is_empty() && !op.is_empty() && owner == op
}

pub fn require_authenticated_user(user_id: Option<i64>) -> Result<i64, GatewayError> {
    match user_id {
        Some(uid) if uid > 0 => Ok(uid),
        _ => Err(GatewayError::Unauthorized("未登录或用户身份无效".to_string())),
    }
}

pub fn require_operator_name(operator_name: Option<&str>) -> Result<&str, GatewayError> {
    match operator_name.map(str::trim) {
        Some(op) if !op.is_empty() => Ok(op),
        _ => Err(GatewayError::Unauthorized("未登录或缺少用户身份".to_string())),
    }
}

pub async fn select_meta_by_id(
    state: &DataBiState,
    id: i64,
) -> Result<Option<PanelMetaRow>, GatewayError> {
    sqlx::query_as::<_, PanelMetaRow>(
        "SELECT id, name, pid, level, node_type, status, publish_scope, is_home, is_default, \
         create_by, create_time, update_by, update_time, deleted \
         FROM bi_panel_group WHERE id = ? AND deleted = 0",
    )
    .bind(id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query panel meta failed: {}", e)))
}

async fn select_full_by_id(
    state: &DataBiState,
    id: i64,
) -> Result<Option<BiPanelGroup>, GatewayError> {
    sqlx::query_as::<_, BiPanelGroup>(
        "SELECT id, name, pid, level, node_type, panel_style, panel_data, snapshot, status, \
         publish_scope, is_home, is_default, create_by, create_time, update_by, update_time, deleted \
         FROM bi_panel_group WHERE id = ? AND deleted = 0",
    )
    .bind(id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query panel failed: {}", e)))
}

pub async fn select_charts_by_panel_id(
    state: &DataBiState,
    panel_id: i64,
) -> Result<Vec<BiChartView>, GatewayError> {
    sqlx::query_as::<_, BiChartView>(
        "SELECT id, name, title, panel_id, table_id, `type`, render, x_axis, x_axis_ext, \
         y_axis, y_axis_ext, custom_attr, custom_style, custom_filter, result_count, \
         refresh_enable, refresh_time, linkage_config, jump_config, drill_config, \
         advanced_config, create_time, update_time \
         FROM bi_chart_view WHERE panel_id = ? ORDER BY create_time ASC",
    )
    .bind(panel_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query charts failed: {}", e)))
}

pub async fn select_designs_by_panel_id(
    state: &DataBiState,
    panel_id: i64,
) -> Result<Vec<BiPanelDesign>, GatewayError> {
    sqlx::query_as::<_, BiPanelDesign>(
        "SELECT id, panel_id, component_id, component_type, component_style, \
         component_position, component_details, update_time \
         FROM bi_panel_design WHERE panel_id = ?",
    )
    .bind(panel_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query designs failed: {}", e)))
}

/// 草稿读私有：非 published 的 panel 仅创建者本人可读，其余 403
pub async fn assure_draft_read_access(
    state: &DataBiState,
    id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    let Some(meta) = select_meta_by_id(state, id).await? else {
        return Ok(());
    };
    let is_draft_panel = meta.node_type == NODE_TYPE_PANEL
        && !meta
            .status
            .as_deref()
            .is_some_and(|s| s.eq_ignore_ascii_case(STATUS_PUBLISHED));
    if !is_draft_panel {
        return Ok(());
    }
    if !is_editable_by(meta.create_by.as_deref(), operator_name) {
        warn!(
            operator = ?operator_name,
            owner = ?meta.create_by,
            panel_id = id,
            "【数据安全】草稿读拦截"
        );
        return Err(GatewayError::Forbidden("看板不存在或无权查看".to_string()));
    }
    Ok(())
}

/// 大屏写操作所有权校验：仅创建者本人可修改/删除
pub async fn assure_write_access(
    state: &DataBiState,
    id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    let meta = select_meta_by_id(state, id)
        .await?
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;
    if is_editable_by(meta.create_by.as_deref(), operator_name) {
        return Ok(());
    }
    warn!(
        operator = ?operator_name,
        owner = ?meta.create_by,
        panel_id = id,
        "【等保2.0】大屏所有权拦截"
    );
    Err(GatewayError::Forbidden("仅驾驶舱创建者可执行该操作".to_string()))
}

async fn exists_published_by_id_for_user(
    state: &DataBiState,
    id: i64,
    user_id: i64,
) -> Result<bool, GatewayError> {
    let row = sqlx::query(
        "SELECT 1 FROM bi_panel_group p \
         WHERE p.id = ? AND p.deleted = 0 AND p.node_type = 'panel' AND p.status = 'published' \
           AND (COALESCE(p.publish_scope, 'ALL') = 'ALL' \
             OR (p.publish_scope = 'SELECTED' AND EXISTS ( \
                 SELECT 1 FROM bi_panel_publish_user pu WHERE pu.panel_id = p.id AND pu.user_id = ?)) \
             OR (p.publish_scope = 'ROLE' AND EXISTS ( \
                 SELECT 1 FROM bi_panel_publish_target t \
                 INNER JOIN sys_user.sys_user_role ur ON ur.role_id = t.target_id \
                 WHERE t.panel_id = p.id AND t.target_type = 'ROLE' AND ur.user_id = ?)) \
             OR (p.publish_scope = 'ROLE_GROUP' AND EXISTS ( \
                 SELECT 1 FROM bi_panel_publish_target t \
                 INNER JOIN sys_user.sys_user_role_group ug ON ug.group_id = t.target_id \
                 WHERE t.panel_id = p.id AND t.target_type = 'ROLE_GROUP' AND ug.user_id = ?))) \
         LIMIT 1",
    )
    .bind(id)
    .bind(user_id)
    .bind(user_id)
    .bind(user_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("check published access failed: {}", e)))?;
    Ok(row.is_some())
}

async fn load_readable_panel_meta(
    state: &DataBiState,
    id: i64,
    user_id: i64,
) -> Result<PanelMetaRow, GatewayError> {
    require_authenticated_user(Some(user_id))?;
    let panel = select_meta_by_id(state, id)
        .await?
        .ok_or_else(|| GatewayError::Forbidden("看板不存在或无权查看".to_string()))?;
    let is_published_panel = panel.node_type == NODE_TYPE_PANEL
        && panel
            .status
            .as_deref()
            .is_some_and(|s| s.eq_ignore_ascii_case(STATUS_PUBLISHED));
    if is_published_panel && !exists_published_by_id_for_user(state, id, user_id).await? {
        return Err(GatewayError::Forbidden("看板不存在或无权查看".to_string()));
    }
    Ok(panel)
}

pub async fn ensure_panel_read_access(
    state: &DataBiState,
    id: i64,
    user_id: i64,
) -> Result<(), GatewayError> {
    let _ = load_readable_panel_meta(state, id, user_id).await?;
    Ok(())
}

pub async fn ensure_published_access(
    state: &DataBiState,
    id: i64,
    user_id: i64,
) -> Result<(), GatewayError> {
    require_authenticated_user(Some(user_id))?;
    if !exists_published_by_id_for_user(state, id, user_id).await? {
        return Err(GatewayError::Forbidden("看板不存在或无权查看".to_string()));
    }
    Ok(())
}

pub async fn ensure_published_chart_data_access(
    state: &DataBiState,
    panel_id: i64,
    chart_id: Option<i64>,
    dataset_id: i64,
    user_id: i64,
) -> Result<(), GatewayError> {
    let panel = load_readable_panel_meta(state, panel_id, user_id).await?;
    if !panel
        .status
        .as_deref()
        .is_some_and(|s| s.eq_ignore_ascii_case(STATUS_PUBLISHED))
    {
        return Ok(());
    }
    // 大屏管理者（角色授过 /bi/dashboard 菜单）编辑已发布大屏时放行预览查询
    let grant_cnt: i64 = sqlx::query_scalar(
        "SELECT COUNT(1) FROM sys_user.sys_user_role ur \
         INNER JOIN sys_user.sys_role_menu rm ON rm.role_id = ur.role_id \
         INNER JOIN sys_user.sys_menu m ON m.id = rm.menu_id AND m.deleted = 0 \
         WHERE ur.user_id = ? AND m.path = '/bi/dashboard' AND m.menu_type = 1 AND m.status = 1",
    )
    .bind(user_id)
    .fetch_one(&state.db)
    .await
    .unwrap_or(0);
    if grant_cnt > 0 {
        return Ok(());
    }
    let Some(cid) = chart_id else {
        return Err(GatewayError::Forbidden("图表或数据集不属于该已发布看板".to_string()));
    };
    let row = sqlx::query("SELECT panel_id, table_id FROM bi_chart_view WHERE id = ?")
        .bind(cid)
        .fetch_optional(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query chart binding failed: {}", e)))?;
    let Some(r) = row else {
        return Err(GatewayError::Forbidden("图表或数据集不属于该已发布看板".to_string()));
    };
    let c_panel_id: i64 = r.try_get("panel_id").unwrap_or(-1);
    let c_table_id: Option<i64> = r.try_get("table_id").ok();
    if c_panel_id != panel_id || c_table_id != Some(dataset_id) {
        return Err(GatewayError::Forbidden("图表或数据集不属于该已发布看板".to_string()));
    }
    Ok(())
}

/// 目录树查询（按操作人可见性过滤 + 递归回填 `canEdit`）
pub async fn tree(
    state: &DataBiState,
    keyword: Option<&str>,
    operator_name: Option<&str>,
    user_id: Option<i64>,
) -> Result<Vec<PanelVO>, GatewayError> {
    let op_bind = operator_name.unwrap_or("");
    let uid_bind = user_id.unwrap_or(-1);

    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT p.id, p.name, p.pid, p.level, p.node_type, p.snapshot, p.status, \
         p.publish_scope, p.is_home, p.is_default, p.create_by, p.create_time, \
         p.update_by, p.update_time \
         FROM bi_panel_group p WHERE p.deleted = 0 AND ( \
           (p.node_type IS NULL OR p.node_type != 'panel') \
           OR ((p.status IS NULL OR p.status != 'published') AND p.create_by = ",
    );
    qb.push_bind(op_bind);
    qb.push(
        ") OR (p.status = 'published' AND (p.create_by = ",
    );
    qb.push_bind(op_bind);
    qb.push(
        " OR COALESCE(p.publish_scope, 'ALL') = 'ALL' \
         OR (p.publish_scope = 'SELECTED' AND EXISTS ( \
             SELECT 1 FROM bi_panel_publish_user pu WHERE pu.panel_id = p.id AND pu.user_id = ",
    );
    qb.push_bind(uid_bind);
    qb.push(
        ")) OR (p.publish_scope = 'ROLE' AND EXISTS ( \
             SELECT 1 FROM bi_panel_publish_target t \
             INNER JOIN sys_user.sys_user_role ur ON ur.role_id = t.target_id \
             WHERE t.panel_id = p.id AND t.target_type = 'ROLE' AND ur.user_id = ",
    );
    qb.push_bind(uid_bind);
    qb.push(
        ")) OR (p.publish_scope = 'ROLE_GROUP' AND EXISTS ( \
             SELECT 1 FROM bi_panel_publish_target t \
             INNER JOIN sys_user.sys_user_role_group ug ON ug.group_id = t.target_id \
             WHERE t.panel_id = p.id AND t.target_type = 'ROLE_GROUP' AND ug.user_id = ",
    );
    qb.push_bind(uid_bind);
    qb.push(")))))");

    if let Some(kw) = keyword.map(str::trim).filter(|s| !s.is_empty()) {
        let escaped = format!("%{}%", escape_sql_like(kw));
        qb.push(" AND p.name LIKE ");
        qb.push_bind(escaped);
        qb.push(" ESCAPE '\\\\'");
    }
    qb.push(" ORDER BY p.node_type ASC, p.create_time DESC");

    let rows: Vec<PanelTreeRow> = qb
        .build_query_as()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query panel tree failed: {}", e)))?;

    let mut grouped: HashMap<i64, Vec<PanelTreeRow>> = HashMap::new();
    for r in rows {
        grouped.entry(r.pid).or_default().push(r);
    }

    fn build_children(
        grouped: &HashMap<i64, Vec<PanelTreeRow>>,
        pid: i64,
        operator_name: Option<&str>,
    ) -> Vec<PanelVO> {
        let Some(children) = grouped.get(&pid) else {
            return Vec::new();
        };
        children
            .iter()
            .map(|c| {
                let mut vo = PanelVO::from(c.clone());
                vo.can_edit = Some(is_editable_by(vo.create_by.as_deref(), operator_name));
                vo.children = Some(build_children(grouped, c.id, operator_name));
                vo
            })
            .collect()
    }

    Ok(build_children(&grouped, 0, operator_name))
}

/// 大屏详情（含图表列表与组件布局，带草稿读私有守卫）
pub async fn get_by_id(
    state: &DataBiState,
    id: i64,
    operator_name: Option<&str>,
) -> Result<PanelVO, GatewayError> {
    assure_draft_read_access(state, id, operator_name).await?;
    let entity = select_full_by_id(state, id)
        .await?
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;
    let charts = select_charts_by_panel_id(state, id).await?;
    let designs = select_designs_by_panel_id(state, id).await?;
    let mut vo = PanelVO::from(entity);
    vo.charts = Some(charts.into_iter().map(ChartVO::from).collect());
    vo.designs = Some(designs);
    Ok(vo)
}

/// 冻结当前草稿内容到 `bi_panel_published`
pub async fn freeze_published_content(
    state: &DataBiState,
    panel_id: i64,
    scope: &str,
) -> Result<(), GatewayError> {
    let Some(full) = select_full_by_id(state, panel_id).await? else {
        return Ok(());
    };
    let charts = select_charts_by_panel_id(state, panel_id).await?;
    let mut content = serde_json::Map::new();
    content.insert(
        "panelData".to_string(),
        Value::String(full.panel_data.unwrap_or_else(|| "[]".to_string())),
    );
    content.insert(
        "panelStyle".to_string(),
        Value::String(full.panel_style.unwrap_or_else(|| "{}".to_string())),
    );
    if let Some(snap) = full.snapshot {
        content.insert("snapshot".to_string(), Value::String(snap));
    }
    content.insert(
        "charts".to_string(),
        serde_json::to_value(&charts).unwrap_or_else(|_| json!([])),
    );
    let content_str = serde_json::to_string(&Value::Object(content))
        .map_err(|_| GatewayError::Internal("发布内容处理失败，请稍后重试".to_string()))?;

    sqlx::query(
        "INSERT INTO bi_panel_published (panel_id, content, publish_scope, published_time) \
         VALUES (?, ?, ?, NOW()) \
         ON DUPLICATE KEY UPDATE content = VALUES(content), publish_scope = VALUES(publish_scope), published_time = NOW()",
    )
    .bind(panel_id)
    .bind(content_str)
    .bind(scope)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("upsert bi_panel_published failed: {}", e)))?;
    Ok(())
}

/// 回填发布冻结内容到实体，返回冻结图表列表；无冻结内容或解析失败时返回 `None` 回退实时行
pub async fn apply_published_content(
    state: &DataBiState,
    entity: &mut BiPanelGroup,
) -> Option<Vec<BiChartView>> {
    if entity.status.as_deref() != Some(STATUS_PUBLISHED) {
        return None;
    }
    let pp = sqlx::query_as::<_, BiPanelPublished>(
        "SELECT panel_id, content, publish_scope, published_by, published_time \
         FROM bi_panel_published WHERE panel_id = ?",
    )
    .bind(entity.id)
    .fetch_optional(&state.db)
    .await
    .ok()??;

    let root: Value = serde_json::from_str(&pp.content).ok()?;
    if let Some(s) = root.get("panelData").and_then(|v| v.as_str()) {
        entity.panel_data = Some(s.to_string());
    }
    if let Some(s) = root.get("panelStyle").and_then(|v| v.as_str()) {
        entity.panel_style = Some(s.to_string());
    }
    if let Some(s) = root.get("snapshot").and_then(|v| v.as_str()) {
        entity.snapshot = Some(s.to_string());
    }
    let charts_val = root.get("charts")?;
    serde_json::from_value::<Vec<BiChartView>>(charts_val.clone()).ok()
}

/// 冻结内容优先取图；冻结内容确认不存在直接返回 `None`；无冻结内容回退实时行
pub async fn get_published_chart_vo(
    state: &DataBiState,
    panel_id: i64,
    chart_id: i64,
) -> Result<Option<ChartVO>, GatewayError> {
    let pp = sqlx::query_as::<_, BiPanelPublished>(
        "SELECT panel_id, content, publish_scope, published_by, published_time \
         FROM bi_panel_published WHERE panel_id = ?",
    )
    .bind(panel_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query bi_panel_published failed: {}", e)))?;

    if let Some(published) = pp {
        if let Ok(root) = serde_json::from_str::<Value>(&published.content) {
            if let Some(arr) = root.get("charts").and_then(|v| v.as_array()) {
                for item in arr {
                    if item
                        .get("id")
                        .and_then(crate::models::parse_json_i64)
                        == Some(chart_id)
                    {
                        if let Ok(c) = serde_json::from_value::<BiChartView>(item.clone()) {
                            return Ok(Some(ChartVO::from(c)));
                        }
                    }
                }
                return Ok(None);
            }
        }
    }

    let live = sqlx::query_as::<_, BiChartView>(
        "SELECT id, name, title, panel_id, table_id, `type`, render, x_axis, x_axis_ext, \
         y_axis, y_axis_ext, custom_attr, custom_style, custom_filter, result_count, \
         refresh_enable, refresh_time, linkage_config, jump_config, drill_config, \
         advanced_config, create_time, update_time \
         FROM bi_chart_view WHERE id = ?",
    )
    .bind(chart_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query live chart failed: {}", e)))?;

    Ok(live.filter(|c| c.panel_id == panel_id).map(ChartVO::from))
}

pub async fn refresh_published_content(state: &DataBiState, panel_id: i64) -> Result<(), GatewayError> {
    let Some(meta) = select_meta_by_id(state, panel_id).await? else {
        return Ok(());
    };
    if !meta
        .status
        .as_deref()
        .is_some_and(|s| s.eq_ignore_ascii_case(STATUS_PUBLISHED))
    {
        return Ok(());
    }
    let pp_scope: Option<String> =
        sqlx::query_scalar("SELECT publish_scope FROM bi_panel_published WHERE panel_id = ?")
            .bind(panel_id)
            .fetch_optional(&state.db)
            .await
            .ok()
            .flatten()
            .flatten();
    let scope = pp_scope
        .filter(|s| !s.trim().is_empty())
        .or(meta.publish_scope)
        .unwrap_or_else(|| SCOPE_ALL.to_string());
    freeze_published_content(state, panel_id, &scope).await?;
    info!(panel_id, %scope, "[refreshPublishedContent] 发布冻结内容已刷新");
    Ok(())
}

/// 当前用户获准查看的已发布看板卡片列表
pub async fn list_published_for_user(
    state: &DataBiState,
    user_id: i64,
) -> Result<Vec<PanelVO>, GatewayError> {
    require_authenticated_user(Some(user_id))?;
    let rows = sqlx::query_as::<_, PanelTreeRow>(
        "SELECT p.id, p.name, p.pid, p.level, p.node_type, p.snapshot, p.status, \
         p.publish_scope, p.is_home, p.is_default, p.create_by, p.create_time, \
         p.update_by, p.update_time \
         FROM bi_panel_group p \
         WHERE p.deleted = 0 AND p.node_type = 'panel' AND p.status = 'published' \
           AND (COALESCE(p.publish_scope, 'ALL') = 'ALL' \
             OR (p.publish_scope = 'SELECTED' AND EXISTS ( \
                 SELECT 1 FROM bi_panel_publish_user pu WHERE pu.panel_id = p.id AND pu.user_id = ?)) \
             OR (p.publish_scope = 'ROLE' AND EXISTS ( \
                 SELECT 1 FROM bi_panel_publish_target t \
                 INNER JOIN sys_user.sys_user_role ur ON ur.role_id = t.target_id \
                 WHERE t.panel_id = p.id AND t.target_type = 'ROLE' AND ur.user_id = ?)) \
             OR (p.publish_scope = 'ROLE_GROUP' AND EXISTS ( \
                 SELECT 1 FROM bi_panel_publish_target t \
                 INNER JOIN sys_user.sys_user_role_group ug ON ug.group_id = t.target_id \
                 WHERE t.panel_id = p.id AND t.target_type = 'ROLE_GROUP' AND ug.user_id = ?))) \
         ORDER BY p.update_time DESC, p.id DESC",
    )
    .bind(user_id)
    .bind(user_id)
    .bind(user_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query published panels failed: {}", e)))?;

    let mut frozen_snaps: HashMap<i64, String> = HashMap::new();
    if !rows.is_empty() {
        let mut qb: QueryBuilder<MySql> =
            QueryBuilder::new("SELECT panel_id, content FROM bi_panel_published WHERE panel_id IN (");
        let mut sep = qb.separated(", ");
        for r in &rows {
            sep.push_bind(r.id);
        }
        qb.push(")");
        if let Ok(blobs) = qb.build().fetch_all(&state.db).await {
            for b in blobs {
                let pid: i64 = b.try_get("panel_id").unwrap_or(0);
                let content: String = b.try_get("content").unwrap_or_default();
                if let Ok(v) = serde_json::from_str::<Value>(&content) {
                    if let Some(snap) = v.get("snapshot").and_then(|s| s.as_str()) {
                        frozen_snaps.insert(pid, snap.to_string());
                    }
                }
            }
        }
    }

    Ok(rows
        .into_iter()
        .map(|r| {
            let pid = r.id;
            let mut vo = PanelVO::from(r);
            vo.panel_style = None;
            vo.panel_data = None;
            if let Some(snap) = frozen_snaps.remove(&pid) {
                vo.snapshot = Some(snap);
            }
            vo
        })
        .collect())
}

/// 按当前用户授权查询已发布看板详情
pub async fn get_published_for_user(
    state: &DataBiState,
    id: i64,
    user_id: i64,
) -> Result<PanelVO, GatewayError> {
    require_authenticated_user(Some(user_id))?;
    if !exists_published_by_id_for_user(state, id, user_id).await? {
        return Err(GatewayError::Forbidden("看板不存在或无权查看".to_string()));
    }
    let mut entity = select_full_by_id(state, id)
        .await?
        .ok_or_else(|| GatewayError::Forbidden("看板不存在或无权查看".to_string()))?;
    let charts = match apply_published_content(state, &mut entity).await {
        Some(frozen) => frozen,
        None => select_charts_by_panel_id(state, id).await?,
    };
    let designs = select_designs_by_panel_id(state, id).await?;
    let mut vo = PanelVO::from(entity);
    vo.charts = Some(charts.into_iter().map(ChartVO::from).collect());
    vo.designs = Some(designs);
    Ok(vo)
}

/// 同名唯一校验（panel 按创建者隔离，folder 同层级唯一）
pub async fn count_name_conflict(
    state: &DataBiState,
    exclude_id: Option<i64>,
    name: &str,
    node_type: &str,
    pid: i64,
    create_by: Option<&str>,
) -> Result<i64, GatewayError> {
    let mut qb: QueryBuilder<MySql> =
        QueryBuilder::new("SELECT COUNT(*) FROM bi_panel_group WHERE deleted = 0 AND name = ");
    qb.push_bind(name);
    qb.push(" AND node_type = ");
    qb.push_bind(node_type);
    if let Some(eid) = exclude_id {
        qb.push(" AND id != ");
        qb.push_bind(eid);
    }
    if let Some(cb) = create_by.map(str::trim).filter(|s| !s.is_empty()) {
        qb.push(" AND create_by = ");
        qb.push_bind(cb);
    }
    if node_type == "folder" {
        qb.push(" AND pid = ");
        qb.push_bind(pid);
    }
    let cnt: i64 = qb
        .build_query_scalar()
        .fetch_one(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("count name conflict failed: {}", e)))?;
    Ok(cnt)
}

async fn assert_name_unique(
    state: &DataBiState,
    exclude_id: Option<i64>,
    name: Option<&str>,
    node_type: &str,
    pid: i64,
    create_by: Option<&str>,
) -> Result<String, GatewayError> {
    let trimmed = name.unwrap_or("").trim();
    if trimmed.is_empty() {
        return Err(GatewayError::BadRequest("驾驶舱名称不能为空".to_string()));
    }
    if count_name_conflict(state, exclude_id, trimmed, node_type, pid, create_by).await? > 0 {
        return Err(GatewayError::BadRequest(format!(
            "名称「{}」已被您创建的其他驾驶舱使用，请更换后重试",
            trimmed
        )));
    }
    Ok(trimmed.to_string())
}

/// 创建大屏或文件夹
pub async fn save(
    state: &DataBiState,
    req: &PanelRequest,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    let operator = require_operator_name(operator_name)?;
    let pid = req.pid.unwrap_or(0);
    let node_type = req.node_type.as_deref().unwrap_or(NODE_TYPE_PANEL);
    let name = assert_name_unique(state, None, req.name.as_deref(), node_type, pid, Some(operator)).await?;

    let level = if pid > 0 {
        select_meta_by_id(state, pid)
            .await?
            .map(|p| p.level + 1)
            .unwrap_or(1)
    } else {
        1
    };

    let (panel_style, panel_data, snapshot, status, publish_scope) = if node_type == NODE_TYPE_PANEL {
        (
            Some(
                req.panel_style
                    .clone()
                    .unwrap_or_else(|| DEFAULT_PANEL_STYLE.to_string()),
            ),
            Some(req.panel_data.clone().unwrap_or_else(|| "[]".to_string())),
            req.snapshot.clone(),
            Some("draft".to_string()),
            Some(SCOPE_ALL.to_string()),
        )
    } else {
        (None, None, None, None, None)
    };

    let id = next_id();
    sqlx::query(
        "INSERT INTO bi_panel_group \
         (id, name, pid, level, node_type, panel_style, panel_data, snapshot, status, \
          publish_scope, is_home, is_default, create_by, create_time, update_by, update_time, deleted) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, ?, NOW(), ?, NOW(), 0)",
    )
    .bind(id)
    .bind(name)
    .bind(pid)
    .bind(level)
    .bind(node_type)
    .bind(panel_style)
    .bind(panel_data)
    .bind(snapshot)
    .bind(status)
    .bind(publish_scope)
    .bind(operator)
    .bind(operator)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("insert panel failed: {}", e)))?;
    Ok(())
}

/// 更新大屏
pub async fn update(
    state: &DataBiState,
    id: i64,
    req: &PanelRequest,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    assure_write_access(state, id, operator_name).await?;
    let meta = select_meta_by_id(state, id)
        .await?
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;

    let mut qb: QueryBuilder<MySql> = QueryBuilder::new("UPDATE bi_panel_group SET ");
    let mut sep = qb.separated(", ");
    if let Some(ref raw_name) = req.name {
        let new_name = assert_name_unique(
            state,
            Some(id),
            Some(raw_name),
            &meta.node_type,
            meta.pid,
            meta.create_by.as_deref(),
        )
        .await?;
        sep.push("name = ");
        sep.push_bind_unseparated(new_name);
    }
    if let Some(ref ps) = req.panel_style {
        sep.push("panel_style = ");
        sep.push_bind_unseparated(ps);
    }
    if let Some(ref pd) = req.panel_data {
        sep.push("panel_data = ");
        sep.push_bind_unseparated(pd);
    }
    if let Some(ref snap) = req.snapshot {
        sep.push("snapshot = ");
        sep.push_bind_unseparated(snap);
    }
    if let Some(ref st) = req.status {
        sep.push("status = ");
        sep.push_bind_unseparated(st);
    }
    if let Some(op) = operator_name {
        sep.push("update_by = ");
        sep.push_bind_unseparated(op);
    }
    sep.push("update_time = NOW()");
    qb.push(" WHERE id = ");
    qb.push_bind(id);
    qb.push(" AND deleted = 0");

    qb.build()
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("update panel failed: {}", e)))?;
    Ok(())
}

/// 轻量改名
pub async fn rename_panel(
    state: &DataBiState,
    id: i64,
    name: &str,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    assure_write_access(state, id, operator_name).await?;
    let meta = select_meta_by_id(state, id)
        .await?
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;
    let new_name = assert_name_unique(
        state,
        Some(id),
        Some(name),
        &meta.node_type,
        meta.pid,
        meta.create_by.as_deref(),
    )
    .await?;

    sqlx::query(
        "UPDATE bi_panel_group SET name = ?, update_by = ?, update_time = NOW() \
         WHERE id = ? AND deleted = 0",
    )
    .bind(new_name)
    .bind(operator_name)
    .bind(id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("rename panel failed: {}", e)))?;
    Ok(())
}

/// 删除大屏（含级联清理，单事务原子提交）
pub async fn delete(
    state: &DataBiState,
    id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    assure_write_access(state, id, operator_name).await?;
    let meta = select_meta_by_id(state, id)
        .await?
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;
    if meta.is_default == Some(1) {
        return Err(GatewayError::BadRequest("系统内置驾驶舱不可删除".to_string()));
    }
    if meta.node_type == "folder" {
        let child_cnt: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM bi_panel_group WHERE pid = ? AND deleted = 0",
        )
        .bind(id)
        .fetch_one(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("count children failed: {}", e)))?;
        if child_cnt > 0 {
            return Err(GatewayError::BadRequest("文件夹下存在子项，无法删除".to_string()));
        }
    }

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;
    sqlx::query("DELETE FROM bi_chart_view WHERE panel_id = ?")
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete charts failed: {}", e)))?;
    sqlx::query("DELETE FROM bi_panel_design WHERE panel_id = ?")
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete designs failed: {}", e)))?;
    sqlx::query("DELETE FROM bi_panel_link WHERE panel_id = ?")
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete links failed: {}", e)))?;
    sqlx::query("DELETE FROM bi_panel_share WHERE panel_id = ?")
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete shares failed: {}", e)))?;
    sqlx::query("DELETE FROM bi_panel_filter WHERE panel_id = ?")
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete filters failed: {}", e)))?;
    sqlx::query("DELETE FROM bi_panel_publish_user WHERE panel_id = ?")
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete publish users failed: {}", e)))?;
    sqlx::query("DELETE FROM bi_panel_publish_target WHERE panel_id = ?")
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete publish targets failed: {}", e)))?;
    sqlx::query("DELETE FROM bi_panel_home_scope WHERE panel_id = ?")
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete home scopes failed: {}", e)))?;
    sqlx::query("UPDATE bi_panel_group SET deleted = 1, update_time = NOW() WHERE id = ?")
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("soft delete panel failed: {}", e)))?;
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;
    Ok(())
}

/// 设为默认驾驶舱
pub async fn set_default_panel(
    state: &DataBiState,
    id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    assure_write_access(state, id, operator_name).await?;
    let meta = select_meta_by_id(state, id)
        .await?
        .filter(|m| m.node_type == NODE_TYPE_PANEL)
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;
    if !meta
        .status
        .as_deref()
        .is_some_and(|s| s.eq_ignore_ascii_case(STATUS_PUBLISHED))
    {
        return Err(GatewayError::BadRequest("请先发布驾驶舱，再设为系统内置".to_string()));
    }
    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;
    sqlx::query("UPDATE bi_panel_group SET is_default = 0 WHERE is_default = 1")
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear default failed: {}", e)))?;
    sqlx::query(
        "UPDATE bi_panel_group SET is_default = 1, update_by = 'system', update_time = NOW() \
         WHERE id = ? AND deleted = 0",
    )
    .bind(id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("set default failed: {}", e)))?;
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;
    Ok(())
}

/// 取消默认驾驶舱
pub async fn unset_default_panel(
    state: &DataBiState,
    id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    assure_write_access(state, id, operator_name).await?;
    let meta = select_meta_by_id(state, id)
        .await?
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;
    if meta.is_default != Some(1) {
        return Ok(());
    }
    sqlx::query(
        "UPDATE bi_panel_group SET is_default = 0, update_time = NOW() WHERE id = ? AND deleted = 0",
    )
    .bind(id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("unset default failed: {}", e)))?;
    Ok(())
}

fn dedup_positive_ids(raw: Option<&[i64]>, err_msg: &str) -> Result<Vec<i64>, GatewayError> {
    let Some(slice) = raw else {
        return Ok(Vec::new());
    };
    let mut seen = HashSet::new();
    let mut out = Vec::with_capacity(slice.len());
    for &id in slice {
        if id <= 0 {
            return Err(GatewayError::BadRequest(err_msg.to_string()));
        }
        if seen.insert(id) {
            out.push(id);
        }
    }
    Ok(out)
}

/// 发布大屏并原子更新授权目标与冻结内容
pub async fn publish(
    state: &DataBiState,
    id: i64,
    req: &PublishRequest,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    assure_write_access(state, id, operator_name).await?;
    let meta = select_meta_by_id(state, id)
        .await?
        .filter(|m| m.node_type == NODE_TYPE_PANEL)
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;
    let _ = meta;

    let scope = req
        .scope
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(|s| s.to_ascii_uppercase())
        .unwrap_or_else(|| SCOPE_ALL.to_string());
    if !matches!(
        scope.as_str(),
        SCOPE_ALL | SCOPE_SELECTED | SCOPE_ROLE | SCOPE_ROLE_GROUP
    ) {
        return Err(GatewayError::BadRequest(
            "发布范围仅支持 ALL/SELECTED/ROLE/ROLE_GROUP".to_string(),
        ));
    }

    let user_ids = dedup_positive_ids(req.target_user_ids.as_deref(), "指定用户ID无效")?;
    let role_ids = dedup_positive_ids(req.target_role_ids.as_deref(), "发布目标ID无效")?;
    let group_ids = dedup_positive_ids(req.target_role_group_ids.as_deref(), "发布目标ID无效")?;

    if scope == SCOPE_SELECTED && user_ids.is_empty() {
        return Err(GatewayError::BadRequest("指定用户发布时至少选择一位用户".to_string()));
    }
    if scope == SCOPE_ROLE && role_ids.is_empty() {
        return Err(GatewayError::BadRequest("指定角色发布时至少选择一个角色".to_string()));
    }
    if scope == SCOPE_ROLE_GROUP && group_ids.is_empty() {
        return Err(GatewayError::BadRequest("指定角色组发布时至少选择一个角色组".to_string()));
    }

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;

    sqlx::query("DELETE FROM bi_panel_publish_user WHERE panel_id = ?")
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear publish users failed: {}", e)))?;
    sqlx::query("DELETE FROM bi_panel_publish_target WHERE panel_id = ?")
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear publish targets failed: {}", e)))?;

    if scope == SCOPE_SELECTED && !user_ids.is_empty() {
        let mut qb: QueryBuilder<MySql> =
            QueryBuilder::new("INSERT INTO bi_panel_publish_user (panel_id, user_id, create_time) ");
        qb.push_values(user_ids, |mut b, uid| {
            b.push_bind(id).push_bind(uid).push("NOW()");
        });
        qb.build()
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert publish users failed: {}", e)))?;
    } else if scope == SCOPE_ROLE && !role_ids.is_empty() {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "INSERT INTO bi_panel_publish_target (id, panel_id, target_type, target_id, create_time) ",
        );
        qb.push_values(role_ids, |mut b, rid| {
            b.push_bind(next_id())
                .push_bind(id)
                .push_bind(SCOPE_ROLE)
                .push_bind(rid)
                .push("NOW()");
        });
        qb.build()
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert role targets failed: {}", e)))?;
    } else if scope == SCOPE_ROLE_GROUP && !group_ids.is_empty() {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "INSERT INTO bi_panel_publish_target (id, panel_id, target_type, target_id, create_time) ",
        );
        qb.push_values(group_ids, |mut b, gid| {
            b.push_bind(next_id())
                .push_bind(id)
                .push_bind(SCOPE_ROLE_GROUP)
                .push_bind(gid)
                .push("NOW()");
        });
        qb.build()
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert group targets failed: {}", e)))?;
    }

    sqlx::query(
        "UPDATE bi_panel_group SET publish_scope = ?, status = 'published', update_time = NOW() \
         WHERE id = ? AND deleted = 0",
    )
    .bind(&scope)
    .bind(id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("update panel publish failed: {}", e)))?;

    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit publish tx failed: {}", e)))?;

    freeze_published_content(state, id, &scope).await?;
    Ok(())
}

/// 查询发布范围与授权名单
pub async fn get_publish_info(state: &DataBiState, panel_id: i64) -> Result<Value, GatewayError> {
    let meta = select_meta_by_id(state, panel_id)
        .await?
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;
    let published = meta
        .status
        .as_deref()
        .is_some_and(|s| s.eq_ignore_ascii_case(STATUS_PUBLISHED));
    let scope_str = if published {
        Some(
            meta.publish_scope
                .clone()
                .unwrap_or_else(|| SCOPE_ALL.to_string()),
        )
    } else {
        None
    };

    let users = if published && meta.publish_scope.as_deref() == Some(SCOPE_SELECTED) {
        let rows = sqlx::query(
            "SELECT pu.user_id AS id, u.username AS username, IFNULL(u.real_name, u.username) AS realName \
             FROM bi_panel_publish_user pu \
             LEFT JOIN sys_user.sys_user u ON u.id = pu.user_id \
             WHERE pu.panel_id = ? ORDER BY pu.create_time",
        )
        .bind(panel_id)
        .fetch_all(&state.db)
        .await
        .unwrap_or_default();
        rows.into_iter()
            .map(|r| {
                json!({
                    "id": r.try_get::<i64, _>("id").unwrap_or(0),
                    "username": r.try_get::<Option<String>, _>("username").ok().flatten(),
                    "realName": r.try_get::<Option<String>, _>("realName").ok().flatten(),
                })
            })
            .collect::<Vec<_>>()
    } else {
        Vec::new()
    };

    let roles = if published && meta.publish_scope.as_deref() == Some(SCOPE_ROLE) {
        let rows = sqlx::query(
            "SELECT t.target_id AS id, IFNULL(r.role_name, '') AS name \
             FROM bi_panel_publish_target t \
             LEFT JOIN sys_user.sys_role r ON r.id = t.target_id \
             WHERE t.panel_id = ? AND t.target_type = 'ROLE' ORDER BY t.create_time",
        )
        .bind(panel_id)
        .fetch_all(&state.db)
        .await
        .unwrap_or_default();
        rows.into_iter()
            .map(|r| {
                json!({
                    "id": r.try_get::<i64, _>("id").unwrap_or(0),
                    "name": r.try_get::<String, _>("name").unwrap_or_default(),
                })
            })
            .collect::<Vec<_>>()
    } else {
        Vec::new()
    };

    let role_groups = if published && meta.publish_scope.as_deref() == Some(SCOPE_ROLE_GROUP) {
        let rows = sqlx::query(
            "SELECT t.target_id AS id, IFNULL(g.group_name, '') AS name \
             FROM bi_panel_publish_target t \
             LEFT JOIN sys_user.sys_role_group g ON g.id = t.target_id \
             WHERE t.panel_id = ? AND t.target_type = 'ROLE_GROUP' ORDER BY t.create_time",
        )
        .bind(panel_id)
        .fetch_all(&state.db)
        .await
        .unwrap_or_default();
        rows.into_iter()
            .map(|r| {
                json!({
                    "id": r.try_get::<i64, _>("id").unwrap_or(0),
                    "name": r.try_get::<String, _>("name").unwrap_or_default(),
                })
            })
            .collect::<Vec<_>>()
    } else {
        Vec::new()
    };

    Ok(json!({
        "status": meta.status,
        "publishScope": scope_str,
        "users": users,
        "roles": roles,
        "roleGroups": role_groups,
    }))
}

/// 取消发布
pub async fn unpublish(
    state: &DataBiState,
    id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    assure_write_access(state, id, operator_name).await?;
    let _ = select_meta_by_id(state, id)
        .await?
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;
    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;
    sqlx::query("DELETE FROM bi_panel_publish_user WHERE panel_id = ?")
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear publish users failed: {}", e)))?;
    sqlx::query(
        "UPDATE bi_panel_group SET status = 'draft', publish_scope = 'ALL', update_time = NOW() \
         WHERE id = ? AND deleted = 0",
    )
    .bind(id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("unpublish failed: {}", e)))?;
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;
    Ok(())
}

/// 设为全局首页驾驶舱
pub async fn set_home_panel(
    state: &DataBiState,
    id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    assure_write_access(state, id, operator_name).await?;
    let meta = select_meta_by_id(state, id)
        .await?
        .filter(|m| m.node_type == NODE_TYPE_PANEL)
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;
    if !meta
        .status
        .as_deref()
        .is_some_and(|s| s.eq_ignore_ascii_case(STATUS_PUBLISHED))
    {
        return Err(GatewayError::BadRequest("请先发布驾驶舱，再设为首页".to_string()));
    }
    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;
    sqlx::query("UPDATE bi_panel_group SET is_home = 0, update_time = NOW() WHERE is_home = 1")
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("clear home failed: {}", e)))?;
    sqlx::query(
        "UPDATE bi_panel_group SET is_home = 1, update_time = NOW() WHERE id = ? AND deleted = 0",
    )
    .bind(id)
    .execute(&mut *tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("set home failed: {}", e)))?;
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit tx failed: {}", e)))?;
    Ok(())
}

async fn try_home_panel(state: &DataBiState, panel_id: Option<i64>, user_id: i64) -> Option<PanelVO> {
    let pid = panel_id?;
    get_published_for_user(state, pid, user_id).await.ok()
}

/// 5 级首页解析：`USER > ROLE_GROUP > ROLE > GLOBAL > DEFAULT`
pub async fn get_home_panel_for_user(
    state: &DataBiState,
    user_id: i64,
) -> Result<Option<PanelVO>, GatewayError> {
    require_authenticated_user(Some(user_id))?;

    let personal: Option<BiPanelHomeScope> = sqlx::query_as(
        "SELECT id, scope_type, scope_id, panel_id, create_by, create_time, update_by, update_time \
         FROM bi_panel_home_scope WHERE scope_type = 'USER' AND scope_id = ?",
    )
    .bind(user_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query personal home failed: {}", e)))?;
    let personal_panel_id = personal.map(|p| p.panel_id);

    // 1. 个人专属首页
    if let Some(mut vo) = try_home_panel(state, personal_panel_id, user_id).await {
        vo.home_source = Some("USER".to_string());
        vo.personal_home_id = personal_panel_id;
        return Ok(Some(vo));
    }

    // 2. 角色组专属首页
    let group_ids: Vec<i64> = sqlx::query_scalar(
        "SELECT g.id FROM sys_user.sys_user_role_group ug \
         INNER JOIN sys_user.sys_role_group g ON g.id = ug.group_id \
         WHERE ug.user_id = ? AND g.status = 1 AND g.deleted = 0",
    )
    .bind(user_id)
    .fetch_all(&state.db)
    .await
    .unwrap_or_default();
    if !group_ids.is_empty() {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT panel_id FROM bi_panel_home_scope WHERE scope_type = 'ROLE_GROUP' AND scope_id IN (",
        );
        let mut sep = qb.separated(", ");
        for gid in group_ids {
            sep.push_bind(gid);
        }
        qb.push(") ORDER BY update_time DESC");
        if let Ok(pids) = qb.build_query_scalar::<i64>().fetch_all(&state.db).await {
            for pid in pids {
                if let Some(mut vo) = try_home_panel(state, Some(pid), user_id).await {
                    vo.home_source = Some("ROLE_GROUP".to_string());
                    vo.personal_home_id = personal_panel_id;
                    return Ok(Some(vo));
                }
            }
        }
    }

    // 3. 角色级首页
    let role_ids: Vec<i64> = sqlx::query_scalar(
        "SELECT r.id FROM sys_user.sys_user_role ur \
         INNER JOIN sys_user.sys_role r ON r.id = ur.role_id \
         WHERE ur.user_id = ? AND r.status = 1 AND r.deleted = 0",
    )
    .bind(user_id)
    .fetch_all(&state.db)
    .await
    .unwrap_or_default();
    if !role_ids.is_empty() {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT panel_id FROM bi_panel_home_scope WHERE scope_type = 'ROLE' AND scope_id IN (",
        );
        let mut sep = qb.separated(", ");
        for rid in role_ids {
            sep.push_bind(rid);
        }
        qb.push(") ORDER BY update_time DESC");
        if let Ok(pids) = qb.build_query_scalar::<i64>().fetch_all(&state.db).await {
            for pid in pids {
                if let Some(mut vo) = try_home_panel(state, Some(pid), user_id).await {
                    vo.home_source = Some("ROLE".to_string());
                    vo.personal_home_id = personal_panel_id;
                    return Ok(Some(vo));
                }
            }
        }
    }

    // 4. 全局首页
    let global_id: Option<i64> = sqlx::query_scalar(
        "SELECT id FROM bi_panel_group WHERE deleted = 0 AND node_type = 'panel' AND is_home = 1 LIMIT 1",
    )
    .fetch_optional(&state.db)
    .await
    .ok()
    .flatten();
    if let Some(mut vo) = try_home_panel(state, global_id, user_id).await {
        vo.home_source = Some("GLOBAL".to_string());
        vo.personal_home_id = personal_panel_id;
        return Ok(Some(vo));
    }

    // 5. 默认驾驶舱兜底
    let default_id: Option<i64> = sqlx::query_scalar(
        "SELECT id FROM bi_panel_group WHERE deleted = 0 AND node_type = 'panel' \
         AND is_default = 1 AND status = 'published' LIMIT 1",
    )
    .fetch_optional(&state.db)
    .await
    .ok()
    .flatten();
    if let Some(mut vo) = try_home_panel(state, default_id, user_id).await {
        vo.home_source = Some("DEFAULT".to_string());
        vo.personal_home_id = personal_panel_id;
        return Ok(Some(vo));
    }

    debug!(user_id, "[getHomePanelForUser] 5级首页均未命中");
    Ok(None)
}

/// 按作用域设置首页驾驶舱
pub async fn set_home_scope(
    state: &DataBiState,
    panel_id: i64,
    req: &HomeScopeRequest,
    operator_user_id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    require_authenticated_user(Some(operator_user_id))?;
    let scope_type = req
        .scope_type
        .as_deref()
        .map(str::trim)
        .unwrap_or("")
        .to_ascii_uppercase();
    if !matches!(
        scope_type.as_str(),
        SCOPE_GLOBAL | SCOPE_ROLE_GROUP | SCOPE_ROLE | SCOPE_USER
    ) {
        return Err(GatewayError::BadRequest(
            "作用域类型仅支持 GLOBAL / ROLE_GROUP / ROLE / USER".to_string(),
        ));
    }
    if scope_type == SCOPE_GLOBAL {
        return set_home_panel(state, panel_id, operator_name).await;
    }

    let meta = select_meta_by_id(state, panel_id)
        .await?
        .filter(|m| m.node_type == NODE_TYPE_PANEL)
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;
    if !meta
        .status
        .as_deref()
        .is_some_and(|s| s.eq_ignore_ascii_case(STATUS_PUBLISHED))
    {
        return Err(GatewayError::BadRequest("请先发布驾驶舱，再设为首页".to_string()));
    }

    let scope_id = if scope_type == SCOPE_USER {
        let target = req
            .target_user_id
            .filter(|&uid| uid > 0)
            .unwrap_or(operator_user_id);
        if target != operator_user_id {
            assure_write_access(state, panel_id, operator_name).await?;
        }
        target
    } else {
        let sid = req.scope_id.filter(|&v| v > 0).ok_or_else(|| {
            let msg = if scope_type == SCOPE_ROLE {
                "角色首页必须指定角色"
            } else {
                "角色组首页必须指定角色组"
            };
            GatewayError::BadRequest(msg.to_string())
        })?;
        assure_write_access(state, panel_id, operator_name).await?;
        sid
    };

    let op_str = operator_user_id.to_string();
    sqlx::query(
        "INSERT INTO bi_panel_home_scope (id, scope_type, scope_id, panel_id, create_by, create_time, update_by, update_time) \
         VALUES (?, ?, ?, ?, ?, NOW(), ?, NOW()) \
         ON DUPLICATE KEY UPDATE panel_id = VALUES(panel_id), update_by = VALUES(update_by), update_time = NOW()",
    )
    .bind(next_id())
    .bind(&scope_type)
    .bind(scope_id)
    .bind(panel_id)
    .bind(&op_str)
    .bind(&op_str)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("upsert home scope failed: {}", e)))?;
    Ok(())
}

/// 查询全部首页作用域绑定（按绑定大屏创建者隔离回传）
pub async fn list_home_scopes(
    state: &DataBiState,
    operator_name: Option<&str>,
) -> Result<Vec<HomeScopeVO>, GatewayError> {
    let op = require_operator_name(operator_name)?;
    let scopes: Vec<BiPanelHomeScope> = sqlx::query_as(
        "SELECT id, scope_type, scope_id, panel_id, create_by, create_time, update_by, update_time \
         FROM bi_panel_home_scope ORDER BY update_time DESC",
    )
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query home scopes failed: {}", e)))?;
    if scopes.is_empty() {
        return Ok(Vec::new());
    }

    let panel_ids: Vec<i64> = scopes
        .iter()
        .map(|s| s.panel_id)
        .collect::<HashSet<_>>()
        .into_iter()
        .collect();
    let mut qb: QueryBuilder<MySql> =
        QueryBuilder::new("SELECT id, name, create_by FROM bi_panel_group WHERE deleted = 0 AND id IN (");
    let mut sep = qb.separated(", ");
    for pid in panel_ids {
        sep.push_bind(pid);
    }
    qb.push(")");

    let rows = qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query panel names failed: {}", e)))?;
    let mut metas: HashMap<i64, (String, Option<String>)> = HashMap::new();
    for r in rows {
        let id: i64 = r.try_get("id").unwrap_or(0);
        let name: String = r.try_get("name").unwrap_or_default();
        let cb: Option<String> = r.try_get("create_by").ok().flatten();
        metas.insert(id, (name, cb));
    }

    Ok(scopes
        .into_iter()
        .filter_map(|s| {
            let (pname, cb) = metas.get(&s.panel_id)?;
            if !is_editable_by(cb.as_deref(), Some(op)) {
                return None;
            }
            Some(HomeScopeVO {
                id: s.id,
                scope_type: s.scope_type,
                scope_id: s.scope_id,
                panel_id: s.panel_id,
                panel_name: pname.clone(),
                update_by: s.update_by,
                update_time: s.update_time,
            })
        })
        .collect())
}

/// 解除首页作用域绑定
pub async fn delete_home_scope(
    state: &DataBiState,
    scope_type: &str,
    scope_id: i64,
    operator_user_id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    let st = scope_type.trim().to_ascii_uppercase();
    if st != SCOPE_ROLE_GROUP && st != SCOPE_USER {
        return Err(GatewayError::BadRequest(
            "作用域类型仅支持 ROLE_GROUP / USER".to_string(),
        ));
    }
    if st == SCOPE_USER && scope_id != operator_user_id {
        return Err(GatewayError::Forbidden("仅可解除本人的个性化首页".to_string()));
    }
    if st == SCOPE_ROLE_GROUP {
        let panel_id: Option<i64> = sqlx::query_scalar(
            "SELECT panel_id FROM bi_panel_home_scope WHERE scope_type = ? AND scope_id = ?",
        )
        .bind(&st)
        .bind(scope_id)
        .fetch_optional(&state.db)
        .await
        .ok()
        .flatten();
        if let Some(pid) = panel_id {
            assure_write_access(state, pid, operator_name).await?;
        }
    }
    sqlx::query("DELETE FROM bi_panel_home_scope WHERE scope_type = ? AND scope_id = ?")
        .bind(&st)
        .bind(scope_id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete home scope failed: {}", e)))?;
    Ok(())
}

/// 引用指定数据集的大屏清单（图表绑定 / 过滤组件 / 画布组件三条通道）
pub async fn list_ref_panels_by_dataset(
    state: &DataBiState,
    dataset_id: i64,
) -> Result<Vec<Value>, GatewayError> {
    if dataset_id <= 0 {
        return Err(GatewayError::BadRequest("数据集ID无效".to_string()));
    }
    let rows = sqlx::query(
        "SELECT p.id AS id, p.name AS name, p.status AS status \
         FROM bi_panel_group p \
         WHERE p.deleted = 0 \
           AND (EXISTS (SELECT 1 FROM bi_chart_view c WHERE c.panel_id = p.id AND c.table_id = ?) \
             OR EXISTS (SELECT 1 FROM bi_panel_filter f WHERE f.panel_id = p.id AND f.dataset_id = ?) \
             OR EXISTS ( \
                 SELECT 1 FROM JSON_TABLE( \
                     IF(JSON_VALID(p.panel_data), p.panel_data, JSON_ARRAY()), \
                     '$.components[*]' COLUMNS (ds VARCHAR(64) PATH '$.props.datasetId') \
                 ) jt WHERE jt.ds = CAST(? AS CHAR) \
             )) \
         ORDER BY p.name",
    )
    .bind(dataset_id)
    .bind(dataset_id)
    .bind(dataset_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query ref panels failed: {}", e)))?;

    Ok(rows
        .into_iter()
        .map(|r| {
            json!({
                "id": r.try_get::<i64, _>("id").unwrap_or(0),
                "name": r.try_get::<String, _>("name").unwrap_or_default(),
                "status": r.try_get::<Option<String>, _>("status").ok().flatten(),
            })
        })
        .collect())
}
