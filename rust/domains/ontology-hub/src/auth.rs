//! 租户与操作人上下文提取 + Redis 实时权限校验（等价于 Java `TenantInterceptor` + `RedisPermissionReader` + `OntologyPermissionChecker`）。

use admin_infra::{extract_verified_caller, InternalAuthConfig, RedisHelper};
use axum::http::HeaderMap;
use gateway_kernel::GatewayError;
use redis::AsyncCommands;
use serde::Deserialize;
use std::collections::HashSet;
use tracing::warn;

pub const PERM_MODEL_EDIT: &str = "ontology:model:edit";
pub const PERM_BINDING_MANAGE: &str = "ontology:binding:manage";
pub const PERM_SNAPSHOT_PUBLISH: &str = "ontology:snapshot:publish";
pub const PERM_ACTION_APPROVE: &str = "ontology:action:approve";

#[derive(Debug, Clone)]
pub struct TenantCtx {
    pub tenant_id: i64,
    pub user_id: i64,
    pub username: String,
    pub header_roles: Vec<String>,
}

#[derive(Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RedisPermissionPayload {
    #[serde(default)]
    perm_codes: Vec<String>,
    #[serde(default)]
    role_codes: Vec<String>,
    #[serde(default)]
    roles: Vec<String>,
}

#[derive(Debug, Clone, Default)]
pub struct UserPermissions {
    pub perm_codes: HashSet<String>,
    pub role_codes: HashSet<String>,
}

impl UserPermissions {
    pub fn is_admin(&self) -> bool {
        self.role_codes.iter().any(|r| {
            let up = r.trim().to_ascii_uppercase();
            up == "SUPER_ADMIN" || up == "ADMIN" || up == "ROLE_SUPER_ADMIN" || up == "ROLE_ADMIN"
        })
    }

    pub fn has_perm(&self, perm_code: &str) -> bool {
        if self.is_admin() {
            return true;
        }
        let target = perm_code.trim();
        if target.is_empty() {
            return false;
        }
        self.perm_codes.contains(target) || self.perm_codes.contains("*")
    }
}

/// 从请求头验签并提取租户与操作人上下文（与 `TenantInterceptor` 对齐）。
pub fn extract_tenant_ctx(
    headers: &HeaderMap,
    auth_cfg: &InternalAuthConfig,
) -> Result<TenantCtx, GatewayError> {
    let caller = extract_verified_caller(headers, auth_cfg)?;
    let user_id: i64 = caller
        .user_id
        .trim()
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法的用户身份标识".to_string()))?;
    let tenant_id: i64 = caller
        .tenant_id
        .trim()
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法的租户标识".to_string()))?;
    if tenant_id <= 0 {
        return Err(GatewayError::Unauthorized("租户标识无效".to_string()));
    }
    Ok(TenantCtx {
        tenant_id,
        user_id,
        username: caller.username,
        header_roles: caller.roles,
    })
}

/// 从 Redis 实时读取 `auth:permissions:{userId}`（fail-closed：Redis 不可用或键不存在时返回空集合）。
pub async fn load_user_permissions(
    redis: Option<&RedisHelper>,
    user_id: i64,
) -> UserPermissions {
    let Some(r) = redis else {
        return UserPermissions::default();
    };
    let key = format!("auth:permissions:{}", user_id);
    let mut conn = r.manager.clone();
    let raw: Option<String> = match conn.get(&key).await {
        Ok(v) => v,
        Err(e) => {
            warn!(user_id, error = %e, "读取 Redis 实时权限失败，执行 fail-closed");
            return UserPermissions::default();
        }
    };
    let Some(json_str) = raw else {
        return UserPermissions::default();
    };
    parse_redis_permissions(&json_str)
}

pub fn parse_redis_permissions(json_str: &str) -> UserPermissions {
    let Ok(payload) = serde_json::from_str::<RedisPermissionPayload>(json_str) else {
        return UserPermissions::default();
    };
    let mut out = UserPermissions::default();
    for p in payload.perm_codes {
        let t = p.trim();
        if !t.is_empty() {
            out.perm_codes.insert(t.to_string());
        }
    }
    for r in payload.role_codes.into_iter().chain(payload.roles) {
        let t = r.trim();
        if !t.is_empty() {
            out.role_codes.insert(t.to_string());
        }
    }
    out
}

/// 校验管理写接口所需的 RBAC 权限码（`SUPER_ADMIN` / `ADMIN` 放行）。
pub async fn require_perm(
    redis: Option<&RedisHelper>,
    ctx: &TenantCtx,
    perm_code: &str,
) -> Result<(), GatewayError> {
    let perms = load_user_permissions(redis, ctx.user_id).await;
    if perms.has_perm(perm_code) {
        Ok(())
    } else {
        Err(GatewayError::Forbidden(format!(
            "缺少操作权限: {}",
            perm_code
        )))
    }
}

/// 校验动作执行权限：若动作配置了 `requiredPermCode` 则严格校验；
/// 若未配置 `requiredPermCode`，则仅当 `!requireApproval` 且动作编码以只读前缀开头时放行，否则 fail-closed。
pub fn check_action_permission(
    perms: &UserPermissions,
    action_code: &str,
    required_perm_code: Option<&str>,
    require_approval: bool,
) -> bool {
    if perms.is_admin() {
        return true;
    }
    let req_perm = required_perm_code.map(str::trim).unwrap_or("");
    if !req_perm.is_empty() {
        return perms.has_perm(req_perm);
    }
    if require_approval {
        return false;
    }
    let lower = action_code.trim().to_ascii_lowercase();
    lower.starts_with("read_")
        || lower.starts_with("get_")
        || lower.starts_with("list_")
        || lower.starts_with("query_")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parse_permissions_and_admin_bypass() {
        let p = parse_redis_permissions(
            r#"{"permCodes":["ontology:model:edit"],"roleCodes":["USER"]}"#,
        );
        assert!(p.has_perm(PERM_MODEL_EDIT));
        assert!(!p.has_perm(PERM_SNAPSHOT_PUBLISH));

        let admin = parse_redis_permissions(r#"{"permCodes":[],"roles":["SUPER_ADMIN"]}"#);
        assert!(admin.has_perm(PERM_SNAPSHOT_PUBLISH));
    }

    #[test]
    fn action_perm_fail_closed_for_write_without_perm_code() {
        let user = UserPermissions::default();
        assert!(check_action_permission(&user, "query_orders", None, false));
        assert!(!check_action_permission(&user, "delete_order", None, false));
        assert!(!check_action_permission(&user, "query_orders", None, true));
        assert!(!check_action_permission(
            &user,
            "query_orders",
            Some("order:read"),
            false
        ));
    }
}
