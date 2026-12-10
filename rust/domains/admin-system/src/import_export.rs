use crate::SystemState;
use admin_infra::extract_verified_caller;
use axum::body::Body;
use axum::extract::{Multipart, State};
use axum::http::header::{CONTENT_DISPOSITION, CONTENT_TYPE};
use axum::http::{HeaderMap, StatusCode};
use axum::response::Response;
use axum::routing::{get, post};
use axum::{Json, Router};
use calamine::{open_workbook_auto_from_rs, Data, Reader};
use chrono::Utc;
use gateway_kernel::{ApiResponse, GatewayError};
use rust_xlsxwriter::Workbook;
use serde::Serialize;
use std::io::Cursor;
use std::sync::Arc;

const XLSX_MIME: &str = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        .route("/api/admin/user/import", post(import_users))
        .route("/api/admin/user/import/template", get(user_import_template))
        .route("/api/admin/department/import", post(import_departments))
        .route(
            "/api/admin/department/import/template",
            get(department_import_template),
        )
        .with_state(state)
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ImportResult {
    pub success_count: usize,
    pub fail_count: usize,
    pub errors: Vec<String>,
}

async fn read_uploaded_excel(multipart: &mut Multipart) -> Result<Vec<u8>, GatewayError> {
    while let Some(field) = multipart
        .next_field()
        .await
        .map_err(|e| GatewayError::BadRequest(format!("解析上传文件失败: {}", e)))?
    {
        if field.file_name().is_some() || field.name() == Some("file") {
            let bytes = field
                .bytes()
                .await
                .map_err(|e| GatewayError::BadRequest(format!("读取上传文件失败: {}", e)))?;
            if bytes.is_empty() {
                return Err(GatewayError::BadRequest("上传文件为空".to_string()));
            }
            return Ok(bytes.to_vec());
        }
    }
    Err(GatewayError::BadRequest("未找到上传的Excel文件字段".to_string()))
}

fn cell_to_string(cell: Option<&Data>) -> String {
    match cell {
        Some(Data::String(s)) => s.trim().to_string(),
        Some(Data::Int(i)) => i.to_string(),
        Some(Data::Float(f)) => {
            if f.fract() == 0.0 {
                format!("{:.0}", f)
            } else {
                f.to_string()
            }
        }
        Some(Data::Bool(b)) => b.to_string(),
        _ => String::new(),
    }
}

async fn import_users(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    mut multipart: Multipart,
) -> Result<Json<ApiResponse<ImportResult>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let tenant_id = caller.tenant_id.parse::<i64>().unwrap_or(1);
    let bytes = read_uploaded_excel(&mut multipart).await?;

    let mut wb = open_workbook_auto_from_rs(Cursor::new(bytes))
        .map_err(|e| GatewayError::BadRequest(format!("无法解析Excel文件: {}", e)))?;
    let sheet_name = wb
        .sheet_names()
        .first()
        .cloned()
        .ok_or_else(|| GatewayError::BadRequest("Excel中不包含工作表".to_string()))?;
    let range = wb
        .worksheet_range(&sheet_name)
        .map_err(|e| GatewayError::BadRequest(format!("读取工作表失败: {}", e)))?;

    let default_pwd_hash = bcrypt::hash("ChangeMe@123", 10)
        .map_err(|e| GatewayError::Internal(format!("bcrypt failed: {}", e)))?;

    let mut success_count = 0usize;
    let mut fail_count = 0usize;
    let mut errors = Vec::new();

    // Columns: username | nickname | email | phone | dept_id
    for (idx, row) in range.rows().enumerate().skip(1) {
        let line = idx + 1;
        let username = cell_to_string(row.first());
        if username.is_empty() {
            fail_count += 1;
            errors.push(format!("第{}行: 用户名不能为空", line));
            continue;
        }
        let nickname = cell_to_string(row.get(1));
        let email = cell_to_string(row.get(2));
        let phone = cell_to_string(row.get(3));
        let dept_id = cell_to_string(row.get(4)).parse::<i64>().ok();

        let res = sqlx::query(
            "INSERT INTO sys_user (username, password, nickname, email, phone, dept_id, tenant_id, status, deleted, create_time) \
             VALUES ($1, $2, NULLIF($3, ''), NULLIF($4, ''), NULLIF($5, ''), $6, $7, 1, 0, $8)",
        )
        .bind(&username)
        .bind(&default_pwd_hash)
        .bind(&nickname)
        .bind(&email)
        .bind(&phone)
        .bind(dept_id)
        .bind(tenant_id)
        .bind(Utc::now())
        .execute(&state.pg)
        .await;

        match res {
            Ok(_) => success_count += 1,
            Err(e) => {
                fail_count += 1;
                errors.push(format!("第{}行({}): {}", line, username, e));
            }
        }
    }

    Ok(Json(ApiResponse::ok(ImportResult {
        success_count,
        fail_count,
        errors,
    })))
}

async fn user_import_template(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Response, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let mut wb = Workbook::new();
    let ws = wb.add_worksheet();
    let cols = ["用户名(username)", "昵称(nickname)", "邮箱(email)", "手机号(phone)", "部门ID(deptId)"];
    for (i, title) in cols.iter().enumerate() {
        ws.write_string(0, i as u16, *title)
            .map_err(|e| GatewayError::Internal(format!("xlsx write failed: {}", e)))?;
    }
    let buf = wb
        .save_to_buffer()
        .map_err(|e| GatewayError::Internal(format!("xlsx save failed: {}", e)))?;

    Response::builder()
        .status(StatusCode::OK)
        .header(CONTENT_TYPE, XLSX_MIME)
        .header(
            CONTENT_DISPOSITION,
            "attachment; filename=\"user_import_template.xlsx\"",
        )
        .body(Body::from(buf))
        .map_err(|e| GatewayError::Internal(format!("build xlsx response failed: {}", e)))
}

async fn import_departments(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    mut multipart: Multipart,
) -> Result<Json<ApiResponse<ImportResult>>, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let bytes = read_uploaded_excel(&mut multipart).await?;

    let mut wb = open_workbook_auto_from_rs(Cursor::new(bytes))
        .map_err(|e| GatewayError::BadRequest(format!("无法解析Excel文件: {}", e)))?;
    let sheet_name = wb
        .sheet_names()
        .first()
        .cloned()
        .ok_or_else(|| GatewayError::BadRequest("Excel中不包含工作表".to_string()))?;
    let range = wb
        .worksheet_range(&sheet_name)
        .map_err(|e| GatewayError::BadRequest(format!("读取工作表失败: {}", e)))?;

    let mut success_count = 0usize;
    let mut fail_count = 0usize;
    let mut errors = Vec::new();

    // Columns: dept_name | dept_code | parent_id | sort_order
    for (idx, row) in range.rows().enumerate().skip(1) {
        let line = idx + 1;
        let dept_name = cell_to_string(row.first());
        if dept_name.is_empty() {
            fail_count += 1;
            errors.push(format!("第{}行: 部门名称不能为空", line));
            continue;
        }
        let dept_code = cell_to_string(row.get(1));
        let parent_id = cell_to_string(row.get(2)).parse::<i64>().unwrap_or(0);
        let sort_order = cell_to_string(row.get(3)).parse::<i32>().unwrap_or(0);

        let res = sqlx::query(
            "INSERT INTO sys_department (parent_id, dept_name, dept_code, sort_order, status, deleted, create_time) \
             VALUES ($1, $2, NULLIF($3, ''), $4, 1, 0, $5)",
        )
        .bind(parent_id)
        .bind(&dept_name)
        .bind(&dept_code)
        .bind(sort_order)
        .bind(Utc::now())
        .execute(&state.pg)
        .await;

        match res {
            Ok(_) => success_count += 1,
            Err(e) => {
                fail_count += 1;
                errors.push(format!("第{}行({}): {}", line, dept_name, e));
            }
        }
    }

    Ok(Json(ApiResponse::ok(ImportResult {
        success_count,
        fail_count,
        errors,
    })))
}

async fn department_import_template(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Response, GatewayError> {
    let _caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let mut wb = Workbook::new();
    let ws = wb.add_worksheet();
    let cols = ["部门名称(deptName)", "部门编码(deptCode)", "上级部门ID(parentId)", "排序(sortOrder)"];
    for (i, title) in cols.iter().enumerate() {
        ws.write_string(0, i as u16, *title)
            .map_err(|e| GatewayError::Internal(format!("xlsx write failed: {}", e)))?;
    }
    let buf = wb
        .save_to_buffer()
        .map_err(|e| GatewayError::Internal(format!("xlsx save failed: {}", e)))?;

    Response::builder()
        .status(StatusCode::OK)
        .header(CONTENT_TYPE, XLSX_MIME)
        .header(
            CONTENT_DISPOSITION,
            "attachment; filename=\"department_import_template.xlsx\"",
        )
        .body(Body::from(buf))
        .map_err(|e| GatewayError::Internal(format!("build xlsx response failed: {}", e)))
}
