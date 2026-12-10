//! 知识库调用方身份验签、双层 ACL 权限过滤与 `perm_bucket_hash` 计算。

use admin_infra::{extract_verified_caller, InternalAuthConfig};
use axum::http::HeaderMap;
use gateway_kernel::{bytes_to_lower_hex, GatewayError, HEADER_INTERNAL_TOKEN, HEADER_TENANT_ID};
use sha2::{Digest, Sha256};
use std::collections::HashSet;
use std::time::Duration;
use tracing::warn;

/// 经网关 HMAC-SHA256 验签后解析出的知识库调用方上下文。
#[derive(Debug, Clone)]
pub struct KbCaller {
    pub tenant_id: i64,
    pub user_id: i64,
    pub username: String,
    pub roles: Vec<String>,
    pub is_super_admin: bool,
}

/// 校验网关/内部身份签名头，并解析 `tenant_id` 与超级管理员标记。
pub fn extract_kb_caller(
    headers: &HeaderMap,
    internal_auth: &InternalAuthConfig,
    default_tenant_id: i64,
) -> Result<KbCaller, GatewayError> {
    let verified = extract_verified_caller(headers, internal_auth)?;
    let user_id: i64 = verified
        .user_id
        .parse()
        .map_err(|_| GatewayError::Unauthorized("非法用户ID".to_string()))?;

    let tenant_id = match headers
        .get(HEADER_TENANT_ID)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty())
    {
        Some(raw) => {
            let parsed: i64 = raw
                .parse()
                .map_err(|_| GatewayError::BadRequest("X-Tenant-Id 非法".to_string()))?;
            if parsed <= 0 {
                return Err(GatewayError::BadRequest("X-Tenant-Id 非法".to_string()));
            }
            parsed
        }
        None => default_tenant_id.max(1),
    };

    let is_super_admin = verified.roles.iter().any(|r| {
        r.eq_ignore_ascii_case("ROLE_ADMIN")
            || r.eq_ignore_ascii_case("admin")
            || r.eq_ignore_ascii_case("super_admin")
    });

    Ok(KbCaller {
        tenant_id,
        user_id,
        username: verified.username,
        roles: verified.roles,
        is_super_admin,
    })
}

/// 计算 V18 `perm_bucket_hash = sha256(tenantId + "|" + normalizedOrgScope + "|" + normalizedAclRoles)`。
pub fn compute_perm_bucket_hash(
    tenant_id: i64,
    org_scope: Option<&str>,
    acl_roles: Option<&str>,
) -> String {
    let norm_org = normalize_csv_tokens(org_scope.unwrap_or(""));
    let norm_roles = normalize_csv_tokens(acl_roles.unwrap_or(""));
    let payload = format!("{}|{}|{}", tenant_id, norm_org, norm_roles);
    let digest = Sha256::digest(payload.as_bytes());
    bytes_to_lower_hex(&digest)
}

/// 将逗号分隔列表去重、去空白并字典序排序，确保同权限桶哈希稳定。
pub fn normalize_csv_tokens(raw: &str) -> String {
    let mut items: Vec<String> = raw
        .split(',')
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .collect();
    items.sort();
    items.dedup();
    items.join(",")
}

/// 解析逗号分隔的 `i64` 列表（忽略空白和非法项）。
pub fn parse_csv_i64(raw: Option<&str>) -> Vec<i64> {
    let Some(s) = raw else {
        return Vec::new();
    };
    let mut out: Vec<i64> = s
        .split(',')
        .filter_map(|p| p.trim().parse::<i64>().ok())
        .filter(|&v| v > 0)
        .collect();
    out.sort_unstable();
    out.dedup();
    out
}

/// 将正整数 ID 列表格式化为去重排序后的逗号分隔串。
pub fn format_csv_i64(ids: &[i64]) -> Option<String> {
    let mut clean: Vec<i64> = ids.iter().copied().filter(|&v| v > 0).collect();
    clean.sort_unstable();
    clean.dedup();
    if clean.is_empty() {
        None
    } else {
        Some(
            clean
                .iter()
                .map(i64::to_string)
                .collect::<Vec<_>>()
                .join(","),
        )
    }
}

/// 判断知识库空间对当前调用方是否可见（对齐 Java `KbBaseService` 角色/组织/用户三元可见性）。
pub fn is_base_visible(
    caller: &KbCaller,
    visible_dept_ids: &HashSet<i64>,
    acl_roles: Option<&str>,
    acl_dept_ids: &[i64],
    acl_user_ids: &[i64],
) -> bool {
    if caller.is_super_admin {
        return true;
    }

    let role_list: Vec<&str> = acl_roles
        .unwrap_or("")
        .split(',')
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .collect();

    // 若三类限制均为空，则租户内公开可见
    if role_list.is_empty() && acl_dept_ids.is_empty() && acl_user_ids.is_empty() {
        return true;
    }

    if acl_user_ids.contains(&caller.user_id) {
        return true;
    }

    if !acl_dept_ids.is_empty() && acl_dept_ids.iter().any(|d| visible_dept_ids.contains(d)) {
        return true;
    }

    if !role_list.is_empty()
        && role_list
            .iter()
            .any(|req_role| caller.roles.iter().any(|r| r.eq_ignore_ascii_case(req_role)))
    {
        return true;
    }

    false
}

/// 判断文档对当前调用方是否可见（支持 `SELF_DEPT` 与 `SELECTED_DEPTS` 组织分享模型）。
pub fn is_doc_visible(
    caller: &KbCaller,
    visible_dept_ids: &HashSet<i64>,
    doc_dept_id: Option<i64>,
    share_type: &str,
    doc_acl_dept_ids: &[i64],
    created_by: Option<i64>,
) -> bool {
    if caller.is_super_admin {
        return true;
    }
    if created_by == Some(caller.user_id) {
        return true;
    }
    if let Some(dept_id) = doc_dept_id {
        if visible_dept_ids.contains(&dept_id) {
            return true;
        }
    } else if doc_acl_dept_ids.is_empty() {
        return true;
    }

    if share_type.eq_ignore_ascii_case("SELECTED_DEPTS") {
        return doc_acl_dept_ids
            .iter()
            .any(|d| visible_dept_ids.contains(d));
    }

    false
}

/// 调用 `admin-core` `POST /internal/org/user-scope` 获取用户可见部门树集合（失败时降级为空集合，避免阻塞主链路）。
pub async fn fetch_user_dept_scope(
    http: &reqwest::Client,
    admin_core_url: &str,
    headers: &HeaderMap,
    internal_auth: &InternalAuthConfig,
    user_id: i64,
) -> HashSet<i64> {
    let url = format!("{}/internal/org/user-scope", admin_core_url.trim_end_matches('/'));
    let mut req = http
        .post(&url)
        .timeout(Duration::from_secs(2))
        .header("X-Gateway-Verified", "1")
        .header(HEADER_INTERNAL_TOKEN, &internal_auth.internal_token)
        .json(&serde_json::json!({ "userId": user_id }));

    for name in ["x-user-id", "x-user-ts", "x-user-sig", "x-tenant-id", "x-tenant-sig", "x-username", "x-acl-roles"] {
        if let Some(val) = headers.get(name).and_then(|v| v.to_str().ok()) {
            req = req.header(name, val);
        }
    }

    match req.send().await {
        Ok(resp) if resp.status().is_success() => {
            if let Ok(json) = resp.json::<serde_json::Value>().await {
                if let Some(arr) = json
                    .get("data")
                    .and_then(|d| d.get("deptIds"))
                    .and_then(|v| v.as_array())
                {
                    return arr.iter().filter_map(|v| v.as_i64()).collect();
                }
            }
            HashSet::new()
        }
        Ok(resp) => {
            warn!(status = %resp.status(), user_id, "fetch user dept scope returned non-200");
            HashSet::new()
        }
        Err(e) => {
            warn!(error = %e, user_id, "fetch user dept scope failed, degrading to empty scope");
            HashSet::new()
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn perm_bucket_hash_is_order_independent() {
        let h1 = compute_perm_bucket_hash(1, Some("10, 20,10"), Some("ROLE_B, ROLE_A"));
        let h2 = compute_perm_bucket_hash(1, Some("20,10"), Some("ROLE_A,ROLE_B"));
        assert_eq!(h1, h2);
        assert_eq!(h1.len(), 64);
    }

    #[test]
    fn base_visibility_respects_public_role_dept_user_and_admin() {
        let caller = KbCaller {
            tenant_id: 1,
            user_id: 100,
            username: "alice".to_string(),
            roles: vec!["ROLE_USER".to_string()],
            is_super_admin: false,
        };
        let depts: HashSet<i64> = [10, 11].into_iter().collect();

        // 租户公开空间
        assert!(is_base_visible(&caller, &depts, None, &[], &[]));
        // 命中角色
        assert!(is_base_visible(&caller, &depts, Some("ROLE_USER,ROLE_AUDIT"), &[], &[]));
        // 命中部门
        assert!(is_base_visible(&caller, &depts, Some("ROLE_OTHER"), &[11, 12], &[]));
        // 命中个人白名单
        assert!(is_base_visible(&caller, &depts, Some("ROLE_OTHER"), &[99], &[100]));
        // 均未命中则拒绝
        assert!(!is_base_visible(&caller, &depts, Some("ROLE_OTHER"), &[99], &[200]));
    }

    #[test]
    fn doc_visibility_enforces_self_dept_and_selected_depts() {
        let caller = KbCaller {
            tenant_id: 1,
            user_id: 100,
            username: "alice".to_string(),
            roles: vec!["ROLE_USER".to_string()],
            is_super_admin: false,
        };
        let depts: HashSet<i64> = [10].into_iter().collect();

        assert!(is_doc_visible(&caller, &depts, Some(10), "SELF_DEPT", &[], Some(200)));
        assert!(!is_doc_visible(&caller, &depts, Some(20), "SELF_DEPT", &[10], Some(200)));
        assert!(is_doc_visible(&caller, &depts, Some(20), "SELECTED_DEPTS", &[10, 30], Some(200)));
        // 创建人本人始终可见
        assert!(is_doc_visible(&caller, &depts, Some(20), "SELF_DEPT", &[], Some(100)));
    }
}
