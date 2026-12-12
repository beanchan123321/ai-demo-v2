//! 图表视图管理服务：单条/批量事务保存、所有权校验、发布态刷新与 Excel 导出。

use crate::config::DataBiState;
use crate::models::{BiChartView, ChartSaveRequest, ChartVO};
use crate::panel_service;
use admin_infra::next_snowflake_id as next_id;
use gateway_kernel::GatewayError;
use rust_xlsxwriter::{Color, Format, Workbook};
use serde_json::Value;
use std::collections::HashSet;
use tracing::warn;

const DEFAULT_RESULT_COUNT: i32 = 1000;
const DEFAULT_REFRESH_SECONDS: i32 = 60;
const MAX_BATCH_SIZE: usize = 200;

async fn select_chart_by_id(
    state: &DataBiState,
    id: i64,
) -> Result<Option<BiChartView>, GatewayError> {
    sqlx::query_as::<_, BiChartView>(
        "SELECT id, name, title, panel_id, table_id, `type`, render, x_axis, x_axis_ext, \
         y_axis, y_axis_ext, custom_attr, custom_style, custom_filter, result_count, \
         refresh_enable, refresh_time, linkage_config, jump_config, drill_config, \
         advanced_config, create_time, update_time \
         FROM bi_chart_view WHERE id = ?",
    )
    .bind(id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query chart failed: {}", e)))
}

fn fill_chart_entity(entity: &mut BiChartView, req: &ChartSaveRequest) {
    entity.name = req
        .name
        .clone()
        .unwrap_or_else(|| "未命名图表".to_string());
    entity.title = req.title.clone();
    entity.table_id = req.table_id;
    entity.chart_type = req
        .chart_type
        .clone()
        .unwrap_or_else(|| "bar".to_string());
    entity.render = Some(
        req.render
            .clone()
            .unwrap_or_else(|| "echarts".to_string()),
    );
    entity.x_axis = req.x_axis.clone();
    entity.x_axis_ext = req.x_axis_ext.clone();
    entity.y_axis = req.y_axis.clone();
    entity.y_axis_ext = req.y_axis_ext.clone();
    entity.custom_attr = req.custom_attr.clone();
    entity.custom_style = req.custom_style.clone();
    entity.custom_filter = req.custom_filter.clone();
    entity.result_count = Some(req.result_count.unwrap_or(DEFAULT_RESULT_COUNT));
    entity.refresh_enable = Some(req.refresh_enable.unwrap_or(0));
    entity.refresh_time = Some(req.refresh_time.unwrap_or(DEFAULT_REFRESH_SECONDS));
    entity.linkage_config = req.linkage_config.clone();
    entity.jump_config = req.jump_config.clone();
    entity.drill_config = req.drill_config.clone();
    entity.advanced_config = req.advanced_config.clone();
}

fn empty_chart(id: i64, panel_id: i64) -> BiChartView {
    BiChartView {
        id,
        name: "未命名图表".to_string(),
        title: None,
        panel_id,
        table_id: None,
        chart_type: "bar".to_string(),
        render: Some("echarts".to_string()),
        x_axis: None,
        x_axis_ext: None,
        y_axis: None,
        y_axis_ext: None,
        custom_attr: None,
        custom_style: None,
        custom_filter: None,
        result_count: Some(DEFAULT_RESULT_COUNT),
        refresh_enable: Some(0),
        refresh_time: Some(DEFAULT_REFRESH_SECONDS),
        linkage_config: None,
        jump_config: None,
        drill_config: None,
        advanced_config: None,
        create_time: None,
        update_time: None,
    }
}

async fn insert_chart_tx(
    tx: &mut sqlx::Transaction<'_, sqlx::MySql>,
    c: &BiChartView,
) -> Result<(), GatewayError> {
    sqlx::query(
        "INSERT INTO bi_chart_view \
         (id, name, title, panel_id, table_id, `type`, render, x_axis, x_axis_ext, y_axis, \
          y_axis_ext, custom_attr, custom_style, custom_filter, result_count, refresh_enable, \
          refresh_time, linkage_config, jump_config, drill_config, advanced_config, create_time, update_time) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())",
    )
    .bind(c.id)
    .bind(&c.name)
    .bind(&c.title)
    .bind(c.panel_id)
    .bind(c.table_id)
    .bind(&c.chart_type)
    .bind(&c.render)
    .bind(&c.x_axis)
    .bind(&c.x_axis_ext)
    .bind(&c.y_axis)
    .bind(&c.y_axis_ext)
    .bind(&c.custom_attr)
    .bind(&c.custom_style)
    .bind(&c.custom_filter)
    .bind(c.result_count)
    .bind(c.refresh_enable)
    .bind(c.refresh_time)
    .bind(&c.linkage_config)
    .bind(&c.jump_config)
    .bind(&c.drill_config)
    .bind(&c.advanced_config)
    .execute(&mut **tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("insert chart failed: {}", e)))?;
    Ok(())
}

async fn update_chart_tx(
    tx: &mut sqlx::Transaction<'_, sqlx::MySql>,
    c: &BiChartView,
) -> Result<(), GatewayError> {
    sqlx::query(
        "UPDATE bi_chart_view SET name = ?, title = ?, table_id = ?, `type` = ?, render = ?, \
         x_axis = ?, x_axis_ext = ?, y_axis = ?, y_axis_ext = ?, custom_attr = ?, \
         custom_style = ?, custom_filter = ?, result_count = ?, refresh_enable = ?, \
         refresh_time = ?, linkage_config = ?, jump_config = ?, drill_config = ?, \
         advanced_config = ?, update_time = NOW() WHERE id = ?",
    )
    .bind(&c.name)
    .bind(&c.title)
    .bind(c.table_id)
    .bind(&c.chart_type)
    .bind(&c.render)
    .bind(&c.x_axis)
    .bind(&c.x_axis_ext)
    .bind(&c.y_axis)
    .bind(&c.y_axis_ext)
    .bind(&c.custom_attr)
    .bind(&c.custom_style)
    .bind(&c.custom_filter)
    .bind(c.result_count)
    .bind(c.refresh_enable)
    .bind(c.refresh_time)
    .bind(&c.linkage_config)
    .bind(&c.jump_config)
    .bind(&c.drill_config)
    .bind(&c.advanced_config)
    .bind(c.id)
    .execute(&mut **tx)
    .await
    .map_err(|e| GatewayError::Internal(format!("update chart failed: {}", e)))?;
    Ok(())
}

/// 保存单张图表（新增或更新），并刷新已发布看板冻结内容
pub async fn save_chart(
    state: &DataBiState,
    panel_id: Option<i64>,
    req: &ChartSaveRequest,
    operator_name: Option<&str>,
) -> Result<i64, GatewayError> {
    let pid = panel_id
        .ok_or_else(|| GatewayError::BadRequest("图表所属驾驶舱ID不能为空".to_string()))?;
    panel_service::assure_write_access(state, pid, operator_name).await?;

    let (mut entity, is_new) = if let Some(cid) = req.id {
        match select_chart_by_id(state, cid).await? {
            Some(existing) => {
                panel_service::assure_write_access(state, existing.panel_id, operator_name).await?;
                (existing, false)
            }
            None => (empty_chart(cid, pid), true),
        }
    } else {
        (empty_chart(next_id(), pid), true)
    };

    fill_chart_entity(&mut entity, req);

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;
    if is_new {
        insert_chart_tx(&mut tx, &entity).await?;
    } else {
        update_chart_tx(&mut tx, &entity).await?;
    }
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit chart tx failed: {}", e)))?;

    panel_service::refresh_published_content(state, entity.panel_id).await?;
    Ok(entity.id)
}

/// 批量保存图表（单事务原子提交 upsert + delete，上限 200）
pub async fn batch_save_charts(
    state: &DataBiState,
    panel_id: Option<i64>,
    charts: Option<&[ChartSaveRequest]>,
    deleted_ids: Option<&[String]>,
    operator_name: Option<&str>,
) -> Result<Vec<String>, GatewayError> {
    let charts_slice = charts.unwrap_or(&[]);
    let deleted_slice = deleted_ids.unwrap_or(&[]);
    if charts_slice.len() > MAX_BATCH_SIZE {
        return Err(GatewayError::BadRequest(
            "单次批量保存图表数量不能超过 200".to_string(),
        ));
    }
    if deleted_slice.len() > MAX_BATCH_SIZE {
        return Err(GatewayError::BadRequest(
            "单次批量删除图表数量不能超过 200".to_string(),
        ));
    }
    if charts_slice.is_empty() && deleted_slice.is_empty() {
        return Ok(Vec::new());
    }

    let mut assured_pids = HashSet::new();
    let mut touched_pids = HashSet::new();
    let mut result_ids = Vec::with_capacity(charts_slice.len());

    // 先在事务外做只读校验与准备，再进单事务原子落库
    let mut ops: Vec<(BiChartView, bool)> = Vec::with_capacity(charts_slice.len());
    for item in charts_slice {
        let pid = item.panel_id.or(panel_id).ok_or_else(|| {
            GatewayError::BadRequest("图表所属驾驶舱ID不能为空".to_string())
        })?;
        if assured_pids.insert(pid) {
            panel_service::assure_write_access(state, pid, operator_name).await?;
        }
        let (mut entity, is_new) = if let Some(cid) = item.id {
            match select_chart_by_id(state, cid).await? {
                Some(existing) => {
                    if assured_pids.insert(existing.panel_id) {
                        panel_service::assure_write_access(state, existing.panel_id, operator_name)
                            .await?;
                    }
                    (existing, false)
                }
                None => (empty_chart(cid, pid), true),
            }
        } else {
            (empty_chart(next_id(), pid), true)
        };
        fill_chart_entity(&mut entity, item);
        touched_pids.insert(entity.panel_id);
        result_ids.push(entity.id.to_string());
        ops.push((entity, is_new));
    }

    let mut ids_to_delete: Vec<i64> = Vec::new();
    for raw in deleted_slice {
        match raw.trim().parse::<i64>() {
            Ok(cid) => {
                if let Some(existing) = select_chart_by_id(state, cid).await? {
                    if assured_pids.insert(existing.panel_id) {
                        panel_service::assure_write_access(state, existing.panel_id, operator_name)
                            .await?;
                    }
                    touched_pids.insert(existing.panel_id);
                    ids_to_delete.push(cid);
                }
            }
            Err(_) => {
                warn!(raw = %raw, "[batchSaveCharts] 无效的待删除图表ID，跳过");
            }
        }
    }

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin batch tx failed: {}", e)))?;
    for (entity, is_new) in &ops {
        if *is_new {
            insert_chart_tx(&mut tx, entity).await?;
        } else {
            update_chart_tx(&mut tx, entity).await?;
        }
    }
    for cid in ids_to_delete {
        sqlx::query("DELETE FROM bi_chart_view WHERE id = ?")
            .bind(cid)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("batch delete chart failed: {}", e)))?;
    }
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit batch tx failed: {}", e)))?;

    for pid in touched_pids {
        panel_service::refresh_published_content(state, pid).await?;
    }
    Ok(result_ids)
}

pub async fn get_by_id(state: &DataBiState, id: i64) -> Result<ChartVO, GatewayError> {
    let entity = select_chart_by_id(state, id)
        .await?
        .ok_or_else(|| GatewayError::BadRequest("图表不存在".to_string()))?;
    Ok(ChartVO::from(entity))
}

pub async fn list_by_panel_id(
    state: &DataBiState,
    panel_id: i64,
) -> Result<Vec<ChartVO>, GatewayError> {
    let rows = panel_service::select_charts_by_panel_id(state, panel_id).await?;
    Ok(rows.into_iter().map(ChartVO::from).collect())
}

pub async fn delete(
    state: &DataBiState,
    id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    let chart = select_chart_by_id(state, id)
        .await?
        .ok_or_else(|| GatewayError::BadRequest("图表不存在".to_string()))?;
    panel_service::assure_write_access(state, chart.panel_id, operator_name).await?;
    sqlx::query("DELETE FROM bi_chart_view WHERE id = ?")
        .bind(id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete chart failed: {}", e)))?;
    Ok(())
}

/// 构造图表数据 Excel（在 `spawn_blocking` 中运行，避免阻塞 Tokio 工作线程）
pub async fn build_chart_excel_bytes(
    fields: Vec<Value>,
    data: Vec<Value>,
) -> Result<Vec<u8>, GatewayError> {
    tokio::task::spawn_blocking(move || -> Result<Vec<u8>, GatewayError> {
        let mut wb = Workbook::new();
        let sheet = wb
            .add_worksheet()
            .set_name("图表数据")
            .map_err(|e| GatewayError::Internal(format!("xlsx sheet failed: {}", e)))?;

        let header_fmt = Format::new()
            .set_bold()
            .set_background_color(Color::RGB(0xD9D9D9));

        for (col, f) in fields.iter().enumerate() {
            let label = f
                .get("label")
                .and_then(|v| v.as_str())
                .filter(|s| !s.trim().is_empty())
                .or_else(|| f.get("name").and_then(|v| v.as_str()))
                .or_else(|| f.get("originName").and_then(|v| v.as_str()))
                .unwrap_or("");
            let _ = sheet.write_string_with_format(0, col as u16, label, &header_fmt);
        }

        for (row_idx, row_val) in data.iter().enumerate() {
            let r = (row_idx + 1) as u32;
            match row_val {
                Value::Array(cells) => {
                    for (col_idx, cell) in cells.iter().enumerate() {
                        write_excel_cell(sheet, r, col_idx as u16, cell);
                    }
                }
                Value::Object(map) => {
                    for (col_idx, f) in fields.iter().enumerate() {
                        let cell = f
                            .get("name")
                            .and_then(|v| v.as_str())
                            .and_then(|k| map.get(k))
                            .or_else(|| {
                                f.get("originName")
                                    .and_then(|v| v.as_str())
                                    .and_then(|k| map.get(k))
                            })
                            .or_else(|| {
                                f.get("label")
                                    .and_then(|v| v.as_str())
                                    .and_then(|k| map.get(k))
                            })
                            .unwrap_or(&Value::Null);
                        write_excel_cell(sheet, r, col_idx as u16, cell);
                    }
                }
                _ => continue,
            }
        }
        sheet.autofit();
        wb.save_to_buffer()
            .map_err(|e| GatewayError::Internal(format!("xlsx save failed: {}", e)))
    })
    .await
    .map_err(|e| GatewayError::Internal(format!("xlsx join failed: {}", e)))?
}

fn write_excel_cell(sheet: &mut rust_xlsxwriter::Worksheet, r: u32, c: u16, cell: &Value) {
    match cell {
        Value::Number(n) => {
            if let Some(f) = n.as_f64() {
                let _ = sheet.write_number(r, c, f);
            } else {
                let _ = sheet.write_string(r, c, n.to_string());
            }
        }
        Value::Null => {
            let _ = sheet.write_string(r, c, "");
        }
        Value::String(s) => {
            let _ = sheet.write_string(r, c, s);
        }
        other => {
            let _ = sheet.write_string(r, c, other.to_string());
        }
    }
}
