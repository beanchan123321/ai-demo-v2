//! 用户与部门 Excel 导入导出模块
//!
//! 对齐 Java `SysUserImportController`、`SysDepartmentImportController` 与 `SysUserController.export`：
//! - Excel 生成（`rust_xlsxwriter`）、解析（`calamine`）与 BCrypt 哈希均在 `tokio::task::spawn_blocking` 中执行，
//!   避免 CPU 密集型任务阻塞 Tokio 异步工作线程；
//! - 未填写初始密码的新增用户自动生成 12 位随机高强度密码，避免硬编码弱口令。

use crate::{generate_random_password, hash_password_async, SystemState};
use admin_infra::{extract_verified_caller, next_snowflake_id};
use axum::body::Body;
use axum::extract::{Multipart, State};
use axum::http::{header, HeaderMap, StatusCode};
use axum::response::Response;
use axum::routing::{get, post};
use axum::{Json, Router};
use calamine::{open_workbook_from_rs, Data, Reader, Xlsx};
use gateway_kernel::{ApiResponse, GatewayError};
use rust_xlsxwriter::Workbook;
use serde::{Deserialize, Serialize};
use sqlx::{MySql, QueryBuilder, Row};
use std::io::Cursor;
use std::sync::Arc;

/// 注册用户/部门导入导出与模板下载路由。
pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        .route("/api/admin/user/import/template", get(user_import_template))
        .route("/api/admin/user/import", post(import_users))
        .route("/api/admin/user/export", post(export_users))
        .route("/api/admin/dept/import/template", get(dept_import_template))
        .route("/api/admin/dept/import", post(import_depts))
        .with_state(state)
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ImportResult {
    pub total_rows: usize,
    pub success_count: usize,
    pub failure_count: usize,
    pub errors: Vec<String>,
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
struct UserExportRequest {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    username: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_str_non_empty")]
    real_name: Option<String>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i8_flex")]
    status: Option<i8>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    department_id: Option<i64>,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_vec_i64_flex")]
    ids: Option<Vec<i64>>,
}

async fn user_import_template() -> Result<Response, GatewayError> {
    let bytes = tokio::task::spawn_blocking(|| {
        build_template_xlsx(&[
            "用户名*",
            "真实姓名",
            "手机号",
            "邮箱",
            "部门ID",
            "岗位",
            "初始密码(可选)",
        ])
    })
    .await
    .map_err(|e| GatewayError::Internal(format!("excel task join failed: {}", e)))??;
    xlsx_download_response("user-import-template.xlsx", bytes)
}

async fn dept_import_template() -> Result<Response, GatewayError> {
    let bytes = tokio::task::spawn_blocking(|| {
        build_template_xlsx(&[
            "部门名称*",
            "部门编码",
            "父部门ID(0为顶级)",
            "负责人",
            "联系电话",
            "邮箱",
            "排序",
        ])
    })
    .await
    .map_err(|e| GatewayError::Internal(format!("excel task join failed: {}", e)))??;
    xlsx_download_response("dept-import-template.xlsx", bytes)
}

/// 生成单表头 Excel 模板字节流。
pub fn build_template_xlsx(headers: &[&str]) -> Result<Vec<u8>, GatewayError> {
    let mut wb = Workbook::new();
    let ws = wb.add_worksheet();
    for (col, h) in headers.iter().enumerate() {
        let _ = ws.write_string(0, col as u16, *h);
    }
    wb.save_to_buffer()
        .map_err(|e| GatewayError::Internal(format!("excel build failed: {}", e)))
}

fn xlsx_download_response(filename: &str, bytes: Vec<u8>) -> Result<Response, GatewayError> {
    Response::builder()
        .status(StatusCode::OK)
        .header(
            header::CONTENT_TYPE,
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        )
        .header(
            header::CONTENT_DISPOSITION,
            format!("attachment; filename=\"{}\"", filename),
        )
        .body(Body::from(bytes))
        .map_err(|e| GatewayError::Internal(format!("response build failed: {}", e)))
}

async fn export_users(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    body: Option<Json<UserExportRequest>>,
) -> Result<Response, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let req = body.map(|b| b.0).unwrap_or_default();

    let rows = if let Some(ids) = req.ids.as_ref().filter(|v| !v.is_empty()) {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT u.id, u.username, u.real_name, u.phone, u.email, d.name AS dept_name, u.post, u.status \
             FROM sys_user u LEFT JOIN sys_dept d ON d.id = u.department_id \
             WHERE u.deleted = 0 AND u.id IN (",
        );
        let mut sep = qb.separated(", ");
        for id in ids {
            sep.push_bind(*id);
        }
        sep.push_unseparated(") ORDER BY u.id ASC");
        qb.build()
            .fetch_all(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("export users failed: {}", e)))?
    } else {
        let uname = req.username.as_deref().map(|s| format!("%{}%", s.trim()));
        let rname = req.real_name.as_deref().map(|s| format!("%{}%", s.trim()));
        sqlx::query(
            "SELECT u.id, u.username, u.real_name, u.phone, u.email, d.name AS dept_name, u.post, u.status \
             FROM sys_user u LEFT JOIN sys_dept d ON d.id = u.department_id \
             WHERE u.deleted = 0 \
               AND (? IS NULL OR u.username LIKE ? ESCAPE '\\\\') \
               AND (? IS NULL OR u.real_name LIKE ? ESCAPE '\\\\') \
               AND (? IS NULL OR u.status = ?) \
               AND (? IS NULL OR u.department_id = ?) \
             ORDER BY u.id ASC LIMIT 10000",
        )
        .bind(uname.as_deref())
        .bind(uname.as_deref())
        .bind(rname.as_deref())
        .bind(rname.as_deref())
        .bind(req.status)
        .bind(req.status)
        .bind(req.department_id)
        .bind(req.department_id)
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("export users failed: {}", e)))?
    };

    let export_rows: Vec<[String; 8]> = rows
        .iter()
        .map(|r| {
            let st = r.try_get::<i8, _>("status").unwrap_or(1);
            [
                r.try_get::<i64, _>("id").unwrap_or_default().to_string(),
                r.try_get::<String, _>("username").unwrap_or_default(),
                r.try_get::<Option<String>, _>("real_name").ok().flatten().unwrap_or_default(),
                r.try_get::<Option<String>, _>("phone").ok().flatten().unwrap_or_default(),
                r.try_get::<Option<String>, _>("email").ok().flatten().unwrap_or_default(),
                r.try_get::<Option<String>, _>("dept_name").ok().flatten().unwrap_or_default(),
                r.try_get::<Option<String>, _>("post").ok().flatten().unwrap_or_default(),
                if st == 1 { "正常".to_string() } else { "禁用".to_string() },
            ]
        })
        .collect();

    let bytes = tokio::task::spawn_blocking(move || -> Result<Vec<u8>, GatewayError> {
        let mut wb = Workbook::new();
        let ws = wb.add_worksheet();
        for (col, h) in ["ID", "用户名", "真实姓名", "手机号", "邮箱", "部门", "岗位", "状态"]
            .iter()
            .enumerate()
        {
            let _ = ws.write_string(0, col as u16, *h);
        }
        for (idx, cols) in export_rows.iter().enumerate() {
            let row_num = (idx + 1) as u32;
            for (c, val) in cols.iter().enumerate() {
                let _ = ws.write_string(row_num, c as u16, val);
            }
        }
        wb.save_to_buffer()
            .map_err(|e| GatewayError::Internal(format!("excel build failed: {}", e)))
    })
    .await
    .map_err(|e| GatewayError::Internal(format!("excel task join failed: {}", e)))??;

    state.record_operation(
        &caller,
        "用户管理",
        "export",
        "导出用户Excel",
        "POST",
        "/api/admin/user/export",
        Some("SYS_USER"),
        None,
        "MEDIUM",
    );
    xlsx_download_response("users-export.xlsx", bytes)
}

/// 将 Excel 首个工作表解析为字符串二维表（跳过首行表头）。
pub fn parse_xlsx_rows(bytes: Vec<u8>) -> Result<Vec<Vec<String>>, GatewayError> {
    let mut wb: Xlsx<_> = open_workbook_from_rs(Cursor::new(bytes))
        .map_err(|e| GatewayError::BadRequest(format!("无法解析Excel文件: {}", e)))?;
    let sheet_name = wb
        .sheet_names()
        .first()
        .cloned()
        .ok_or_else(|| GatewayError::BadRequest("Excel缺少工作表".to_string()))?;
    let range = wb
        .worksheet_range(&sheet_name)
        .map_err(|e| GatewayError::BadRequest(format!("读取工作表失败: {}", e)))?;

    Ok(range
        .rows()
        .skip(1)
        .map(|row| row.iter().map(|c| cell_str(Some(c))).collect())
        .collect())
}

async fn import_users(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    mut multipart: Multipart,
) -> Result<Json<ApiResponse<ImportResult>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let bytes = read_first_multipart_file(&mut multipart).await?;

    let parsed_rows = tokio::task::spawn_blocking(move || parse_xlsx_rows(bytes))
        .await
        .map_err(|e| GatewayError::Internal(format!("excel parse task failed: {}", e)))??;

    let mut total_rows = 0usize;
    let mut success_count = 0usize;
    let mut errors = Vec::new();

    for (idx, row) in parsed_rows.into_iter().enumerate() {
        let username = row.first().map(|s| s.trim().to_string()).unwrap_or_default();
        if username.is_empty() {
            continue;
        }
        total_rows += 1;
        let real_name = non_empty(row.get(1));
        let phone = non_empty(row.get(2));
        let email = non_empty(row.get(3));
        let dept_id = non_empty(row.get(4)).and_then(|s| s.parse::<i64>().ok());
        let post = non_empty(row.get(5));
        let raw_pwd = non_empty(row.get(6)).unwrap_or_else(|| generate_random_password(12));

        let hash = match hash_password_async(raw_pwd).await {
            Ok(h) => h,
            Err(e) => {
                errors.push(format!("第{}行密码哈希失败: {}", idx + 2, e));
                continue;
            }
        };

        let res = sqlx::query(
            "INSERT INTO sys_user \
             (id, username, password, real_name, phone, email, department_id, post, status, deleted, create_by, create_time, update_time) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1, 0, ?, NOW(), NOW()) \
             ON DUPLICATE KEY UPDATE real_name = VALUES(real_name), phone = VALUES(phone), email = VALUES(email), update_time = NOW()",
        )
        .bind(next_snowflake_id())
        .bind(&username)
        .bind(&hash)
        .bind(real_name.as_deref())
        .bind(phone.as_deref())
        .bind(email.as_deref())
        .bind(dept_id)
        .bind(post.as_deref())
        .bind(op_id)
        .execute(&state.db)
        .await;

        match res {
            Ok(_) => success_count += 1,
            Err(e) => errors.push(format!("第{}行({}): {}", idx + 2, username, e)),
        }
    }

    state.record_operation(
        &caller,
        "用户管理",
        "import",
        &format!("批量导入用户(成功{}/{})", success_count, total_rows),
        "POST",
        "/api/admin/user/import",
        Some("SYS_USER"),
        None,
        "MEDIUM",
    );

    Ok(Json(ApiResponse::ok(ImportResult {
        total_rows,
        success_count,
        failure_count: total_rows.saturating_sub(success_count),
        errors,
    })))
}

async fn import_depts(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    mut multipart: Multipart,
) -> Result<Json<ApiResponse<ImportResult>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let op_id: Option<i64> = caller.user_id.parse().ok();
    let bytes = read_first_multipart_file(&mut multipart).await?;

    let parsed_rows = tokio::task::spawn_blocking(move || parse_xlsx_rows(bytes))
        .await
        .map_err(|e| GatewayError::Internal(format!("excel parse task failed: {}", e)))??;

    let mut total_rows = 0usize;
    let mut success_count = 0usize;
    let mut errors = Vec::new();

    for (idx, row) in parsed_rows.into_iter().enumerate() {
        let name = row.first().map(|s| s.trim().to_string()).unwrap_or_default();
        if name.is_empty() {
            continue;
        }
        total_rows += 1;
        let dept_code = non_empty(row.get(1));
        let parent_id = non_empty(row.get(2))
            .and_then(|s| s.parse::<i64>().ok())
            .unwrap_or(0);
        let leader = non_empty(row.get(3));
        let phone = non_empty(row.get(4));
        let email = non_empty(row.get(5));
        let sort_order = non_empty(row.get(6))
            .and_then(|s| s.parse::<i32>().ok())
            .unwrap_or(0);

        let res = sqlx::query(
            "INSERT INTO sys_dept \
             (id, dept_code, parent_id, name, sort_order, leader, phone, email, status, deleted, create_by, create_time, update_time) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1, 0, ?, NOW(), NOW())",
        )
        .bind(next_snowflake_id())
        .bind(dept_code.as_deref())
        .bind(parent_id)
        .bind(&name)
        .bind(sort_order)
        .bind(leader.as_deref())
        .bind(phone.as_deref())
        .bind(email.as_deref())
        .bind(op_id)
        .execute(&state.db)
        .await;

        match res {
            Ok(_) => success_count += 1,
            Err(e) => errors.push(format!("第{}行({}): {}", idx + 2, name, e)),
        }
    }

    state.record_operation(
        &caller,
        "部门管理",
        "import",
        &format!("批量导入部门(成功{}/{})", success_count, total_rows),
        "POST",
        "/api/admin/dept/import",
        Some("SYS_DEPT"),
        None,
        "MEDIUM",
    );

    Ok(Json(ApiResponse::ok(ImportResult {
        total_rows,
        success_count,
        failure_count: total_rows.saturating_sub(success_count),
        errors,
    })))
}

async fn read_first_multipart_file(multipart: &mut Multipart) -> Result<Vec<u8>, GatewayError> {
    while let Some(field) = multipart
        .next_field()
        .await
        .map_err(|e| GatewayError::BadRequest(format!("读取上传文件失败: {}", e)))?
    {
        if field.name() == Some("file") || field.file_name().is_some() {
            let data = field
                .bytes()
                .await
                .map_err(|e| GatewayError::BadRequest(format!("读取文件内容失败: {}", e)))?;
            return Ok(data.to_vec());
        }
    }
    Err(GatewayError::BadRequest("未检测到上传的Excel文件".to_string()))
}

fn non_empty(s: Option<&String>) -> Option<String> {
    s.map(|v| v.trim().to_string()).filter(|v| !v.is_empty())
}

fn cell_str(cell: Option<&Data>) -> String {
    match cell {
        Some(Data::String(s)) => s.trim().to_string(),
        Some(Data::Int(i)) => i.to_string(),
        Some(Data::Float(f)) => {
            if f.fract() == 0.0 {
                (*f as i64).to_string()
            } else {
                f.to_string()
            }
        }
        Some(Data::Bool(b)) => b.to_string(),
        _ => String::new(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn xlsx_write_and_parse_roundtrip() {
        let mut wb = Workbook::new();
        let ws = wb.add_worksheet();
        let _ = ws.write_string(0, 0, "用户名*");
        let _ = ws.write_string(0, 1, "真实姓名");
        let _ = ws.write_string(1, 0, "alice");
        let _ = ws.write_string(1, 1, "爱丽丝");
        let bytes = wb.save_to_buffer().expect("save xlsx");

        let rows = parse_xlsx_rows(bytes).expect("parse xlsx");
        assert_eq!(rows.len(), 1);
        assert_eq!(rows[0][0], "alice");
        assert_eq!(rows[0][1], "爱丽丝");
    }
}
