use crate::SystemState;
use admin_infra::verify_internal_token;
use axum::extract::{Path, State};
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use gateway_kernel::{ApiResponse, GatewayError};
use serde::Deserialize;
use sqlx::Row;
use std::sync::Arc;

pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        .route("/internal/org/users/:id", get(get_internal_user))
        .route("/internal/org/users/batch", post(batch_internal_users))
        .route("/internal/org/departments/list", get(list_internal_depts))
        .with_state(state)
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BatchUserIdsReq {
    pub user_ids: Vec<i64>,
}

async fn get_internal_user(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    verify_internal_token(&headers, &state.internal_auth)?;
    let row = sqlx::query(
        "SELECT id, username, nickname, email, dept_id, status FROM sys_user WHERE id = $1 AND deleted = 0",
    )
    .bind(id)
    .fetch_optional(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("internal query user failed: {}", e)))?;

    let Some(r) = row else {
        return Err(GatewayError::NotFound("用户不存在".to_string()));
    };
    Ok(Json(ApiResponse::ok(serde_json::json!({
        "id": r.try_get::<i64, _>("id").unwrap_or_default(),
        "username": r.try_get::<String, _>("username").unwrap_or_default(),
        "nickname": r.try_get::<Option<String>, _>("nickname").ok().flatten(),
        "email": r.try_get::<Option<String>, _>("email").ok().flatten(),
        "deptId": r.try_get::<Option<i64>, _>("dept_id").ok().flatten(),
        "status": r.try_get::<i16, _>("status").unwrap_or(1),
    }))))
}

async fn batch_internal_users(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    Json(req): Json<BatchUserIdsReq>,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    verify_internal_token(&headers, &state.internal_auth)?;
    if req.user_ids.is_empty() {
        return Ok(Json(ApiResponse::ok(Vec::new())));
    }
    let rows = sqlx::query(
        "SELECT id, username, nickname, email, dept_id, status FROM sys_user \
         WHERE id = ANY($1) AND deleted = 0",
    )
    .bind(&req.user_ids)
    .fetch_all(&state.pg)
    .await
    .map_err(|e| GatewayError::Internal(format!("batch internal users failed: {}", e)))?;

    let list = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "username": r.try_get::<String, _>("username").unwrap_or_default(),
                "nickname": r.try_get::<Option<String>, _>("nickname").ok().flatten(),
                "email": r.try_get::<Option<String>, _>("email").ok().flatten(),
                "deptId": r.try_get::<Option<i64>, _>("dept_id").ok().flatten(),
                "status": r.try_get::<i16, _>("status").unwrap_or(1),
            })
        })
        .collect();
    Ok(Json(ApiResponse::ok(list)))
}

async fn list_internal_depts(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
) -> Result<Json<ApiResponse<Vec<serde_json::Value>>>, GatewayError> {
    verify_internal_token(&headers, &state.internal_auth)?;
    let rows = sqlx::query(
        "SELECT id, parent_id, dept_name, dept_code FROM sys_department WHERE deleted = 0 ORDER BY sort_order ASC, id ASC",
    )
    .fetch_all(&state.pg)
    .await
    .unwrap_or_default();

    let list = rows
        .iter()
        .map(|r| {
            serde_json::json!({
                "id": r.try_get::<i64, _>("id").unwrap_or_default(),
                "parentId": r.try_get::<i64, _>("parent_id").unwrap_or(0),
                "deptName": r.try_get::<String, _>("dept_name").unwrap_or_default(),
                "deptCode": r.try_get::<Option<String>, _>("dept_code").ok().flatten(),
            })
        })
        .collect();
    Ok(Json(ApiResponse::ok(list)))
}
