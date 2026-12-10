//! 内部组织行级可见范围接口（`POST /internal/org/user-scope`），供下游微服务鉴权裁剪数据。

use crate::SystemState;
use admin_infra::extract_verified_caller;
use axum::extract::State;
use axum::http::HeaderMap;
use axum::routing::post;
use axum::{Json, Router};
use gateway_kernel::{ApiResponse, GatewayError};
use sqlx::Row;
use std::collections::{HashMap, HashSet, VecDeque};
use std::sync::Arc;

/// Aligned 1:1 with Java `InternalOrgController` (`/internal/org/user-scope`).
pub fn routes(state: Arc<SystemState>) -> Router {
    Router::new()
        .route("/internal/org/user-scope", post(user_scope))
        .with_state(state)
}

async fn user_scope(
    State(state): State<Arc<SystemState>>,
    headers: HeaderMap,
    body: Option<Json<serde_json::Value>>,
) -> Result<Json<ApiResponse<serde_json::Value>>, GatewayError> {
    let caller = extract_verified_caller(&headers, &state.internal_auth)?;
    let operator_id: i64 = caller
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("身份签名缺失或无效".to_string()))?;

    let target_user_id = match body.and_then(|b| b.0.get("userId").cloned()) {
        None | Some(serde_json::Value::Null) => operator_id,
        Some(serde_json::Value::Number(n)) => n
            .as_i64()
            .filter(|&v| v > 0)
            .ok_or_else(|| GatewayError::BadRequest("userId 非法".to_string()))?,
        Some(serde_json::Value::String(s)) => s
            .trim()
            .parse::<i64>()
            .ok()
            .filter(|&v| v > 0)
            .ok_or_else(|| GatewayError::BadRequest("userId 非法".to_string()))?,
        _ => return Err(GatewayError::BadRequest("userId 非法".to_string())),
    };

    // Check if target user is super-admin (ROLE_ADMIN / admin / super_admin)
    let role_rows = sqlx::query(
        "SELECT r.role_code FROM sys_role r \
         INNER JOIN sys_user_role ur ON ur.role_id = r.id \
         WHERE ur.user_id = ? AND r.deleted = 0 AND r.status = 1",
    )
    .bind(target_user_id)
    .fetch_all(&state.db)
    .await
    .unwrap_or_default();

    let is_super = role_rows.iter().any(|r| {
        r.try_get::<String, _>("role_code")
            .map(|c| {
                c.eq_ignore_ascii_case("ROLE_ADMIN")
                    || c.eq_ignore_ascii_case("admin")
                    || c.eq_ignore_ascii_case("super_admin")
            })
            .unwrap_or(false)
    });

    let all_depts = sqlx::query(
        "SELECT id, parent_id FROM sys_dept WHERE deleted = 0 ORDER BY sort_order ASC, id ASC",
    )
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query sys_dept failed: {}", e)))?;

    if is_super {
        let dept_ids: Vec<i64> = all_depts
            .iter()
            .filter_map(|r| r.try_get::<i64, _>("id").ok())
            .collect();
        return Ok(Json(ApiResponse::ok(serde_json::json!({ "deptIds": dept_ids }))));
    }

    let user_dept_id: Option<i64> = sqlx::query_scalar(
        "SELECT department_id FROM sys_user WHERE id = ? AND deleted = 0 LIMIT 1",
    )
    .bind(target_user_id)
    .fetch_optional(&state.db)
    .await
    .unwrap_or(None)
    .flatten();

    let Some(root_dept) = user_dept_id else {
        return Ok(Json(ApiResponse::ok(serde_json::json!({ "deptIds": [] }))));
    };

    let mut children: HashMap<i64, Vec<i64>> = HashMap::new();
    for r in &all_depts {
        let id: i64 = r.try_get("id").unwrap_or_default();
        let pid: i64 = r.try_get::<Option<i64>, _>("parent_id").ok().flatten().unwrap_or(0);
        children.entry(pid).or_default().push(id);
    }

    let mut visited = HashSet::new();
    let mut queue = VecDeque::new();
    let mut dept_ids = Vec::new();
    visited.insert(root_dept);
    queue.push_back(root_dept);
    while let Some(curr) = queue.pop_front() {
        dept_ids.push(curr);
        if let Some(subs) = children.get(&curr) {
            for &sub in subs {
                if visited.insert(sub) {
                    queue.push_back(sub);
                }
            }
        }
    }

    Ok(Json(ApiResponse::ok(serde_json::json!({ "deptIds": dept_ids }))))
}
