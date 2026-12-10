//! 协作与配置服务：公开链接（BCrypt + 时效 + 失败限流）、分享、过滤组件、用户收藏。

use crate::config::DataBiState;
use crate::models::{
    now_cn, BiPanelFilter, BiPanelGroup, BiPanelLink, BiPanelShare, BiUserFavorite, ChartVO,
    FilterSaveRequest, FilterVO, LinkRequest, LinkVO, PanelVO, ShareRequest, ShareVO,
};
use crate::panel_service;
use admin_infra::next_snowflake_id as next_id;
use chrono::{Duration, NaiveDateTime};
use gateway_kernel::{bytes_to_lower_hex, GatewayError};
use rand::RngCore;
use serde_json::{json, Map, Value};
use sha2::{Digest, Sha256};
use tracing::{info, warn};
use uuid::Uuid;

const LINK_FAIL_PREFIX: &str = "bi:link:fail:";
const MAX_LINK_FAIL: u64 = 5;
const LINK_FAIL_WINDOW_SECS: i64 = 15 * 60;
const DEFAULT_EXPIRE_DAYS: i64 = 30;
const MAX_EXPIRE_DAYS: i64 = 90;
const MIN_LINK_PWD_LEN: usize = 8;

fn random_token_hex() -> String {
    let mut bytes = [0u8; 32];
    rand::thread_rng().fill_bytes(&mut bytes);
    bytes_to_lower_hex(&bytes)
}

fn link_fail_key(token: &str, client_ip: &str) -> String {
    let mut hasher = Sha256::new();
    hasher.update(format!("{}|{}", token, client_ip).as_bytes());
    let digest = hasher.finalize();
    format!("{}{}", LINK_FAIL_PREFIX, bytes_to_lower_hex(&digest[..16]))
}

fn assert_password_strength(raw: Option<&str>) -> Result<&str, GatewayError> {
    let Some(p) = raw else {
        return Err(GatewayError::BadRequest("链接访问密码至少 8 位".to_string()));
    };
    if p.trim().len() < MIN_LINK_PWD_LEN {
        return Err(GatewayError::BadRequest("链接访问密码至少 8 位".to_string()));
    }
    Ok(p)
}

fn resolve_expire_time(expire_days: Option<i32>) -> NaiveDateTime {
    let days = match expire_days {
        Some(d) if d > 0 => i64::from(d).min(MAX_EXPIRE_DAYS),
        _ => DEFAULT_EXPIRE_DAYS,
    };
    now_cn() + Duration::days(days)
}

fn assert_not_expired(link: &BiPanelLink) -> Result<(), GatewayError> {
    match link.expire_time {
        Some(exp) if exp >= now_cn() => Ok(()),
        _ => Err(GatewayError::BadRequest(
            "链接已过期，请联系分享者重新生成".to_string(),
        )),
    }
}

fn build_context_snapshot(
    user_id: &str,
    username: Option<&str>,
    dept_id: Option<i64>,
    dept_ids: &[String],
) -> Result<String, GatewayError> {
    let msg = "无法取得完整分享者用户与部门上下文，链接未创建";
    let uname = username
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::BadRequest(msg.to_string()))?;
    let did = dept_id.ok_or_else(|| GatewayError::BadRequest(msg.to_string()))?;
    if user_id.trim().is_empty() || dept_ids.is_empty() {
        return Err(GatewayError::BadRequest(msg.to_string()));
    }
    serde_json::to_string(&json!({
        "CURRENT_USER_ID": user_id,
        "CURRENT_USER_NAME": uname,
        "CURRENT_USER_DEPT": did.to_string(),
        "CURRENT_DEPT_AND_CHILDREN": dept_ids,
    }))
    .map_err(|_| GatewayError::Internal("无法保存分享者上下文".to_string()))
}

async fn get_fail_count(state: &DataBiState, key: &str) -> u64 {
    if let Some(ref redis) = state.redis {
        if let Ok(Some(val)) = redis.get_string(key).await {
            if let Ok(n) = val.parse::<u64>() {
                return n;
            }
        }
    }
    state.link_fail_fallback.get(key).await.unwrap_or(0)
}

async fn incr_fail_count(state: &DataBiState, key: &str) -> u64 {
    if let Some(ref redis) = state.redis {
        if let Ok(cnt) = crate::config::redis_incr_with_ttl(redis, key, LINK_FAIL_WINDOW_SECS as u64).await {
            return cnt;
        }
    }
    let next = state.link_fail_fallback.get(key).await.unwrap_or(0) + 1;
    state.link_fail_fallback.insert(key.to_string(), next).await;
    next
}

async fn clear_fail_count(state: &DataBiState, key: &str) {
    if let Some(ref redis) = state.redis {
        let _ = redis.del(key).await;
    }
    state.link_fail_fallback.invalidate(key).await;
}

/// 获取或创建公开链接
#[allow(clippy::too_many_arguments)]
pub async fn link_get_or_create(
    state: &DataBiState,
    panel_id: i64,
    req: &LinkRequest,
    user_id: &str,
    username: Option<&str>,
    dept_id: Option<i64>,
    dept_ids: &[String],
    operator_name: Option<&str>,
) -> Result<LinkVO, GatewayError> {
    panel_service::assure_write_access(state, panel_id, operator_name).await?;
    let existing: Option<BiPanelLink> = sqlx::query_as(
        "SELECT id, panel_id, valid, enable_pwd, pwd, expire_time, create_time, token, context_snapshot \
         FROM bi_panel_link WHERE panel_id = ?",
    )
    .bind(panel_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query link failed: {}", e)))?;

    let link = match existing {
        None => {
            let valid = req.valid.unwrap_or(1);
            let enable_pwd = req.enable_pwd.unwrap_or(0);
            let pwd_hash = if enable_pwd == 1 {
                let raw = assert_password_strength(req.pwd.as_deref())?.to_string();
                let hashed = tokio::task::spawn_blocking(move || {
                    bcrypt::hash(raw, bcrypt::DEFAULT_COST)
                })
                .await
                .map_err(|e| GatewayError::Internal(format!("bcrypt join failed: {}", e)))?
                .map_err(|e| GatewayError::Internal(format!("bcrypt hash failed: {}", e)))?;
                Some(hashed)
            } else {
                None
            };
            let token = random_token_hex();
            let snapshot = build_context_snapshot(user_id, username, dept_id, dept_ids)?;
            let expire_time = resolve_expire_time(req.expire_days);
            let id = next_id();
            sqlx::query(
                "INSERT INTO bi_panel_link \
                 (id, panel_id, valid, enable_pwd, pwd, expire_time, create_time, token, context_snapshot) \
                 VALUES (?, ?, ?, ?, ?, ?, NOW(), ?, ?)",
            )
            .bind(id)
            .bind(panel_id)
            .bind(valid)
            .bind(enable_pwd)
            .bind(&pwd_hash)
            .bind(expire_time)
            .bind(&token)
            .bind(&snapshot)
            .execute(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert link failed: {}", e)))?;
            BiPanelLink {
                id,
                panel_id,
                valid,
                enable_pwd: Some(enable_pwd),
                pwd: pwd_hash,
                expire_time: Some(expire_time),
                create_time: Some(now_cn()),
                token,
                context_snapshot: Some(snapshot),
            }
        }
        Some(mut link) => {
            if link
                .context_snapshot
                .as_deref()
                .map(str::trim)
                .is_none_or(str::is_empty)
            {
                link.token = random_token_hex();
                link.context_snapshot =
                    Some(build_context_snapshot(user_id, username, dept_id, dept_ids)?);
            }
            if let Some(v) = req.valid {
                link.valid = v;
            }
            if let Some(ep) = req.enable_pwd {
                link.enable_pwd = Some(ep);
            }
            if link.enable_pwd == Some(1) {
                if let Some(raw_pwd) = req.pwd.as_deref().filter(|s| !s.trim().is_empty()) {
                    let raw = assert_password_strength(Some(raw_pwd))?.to_string();
                    let hashed = tokio::task::spawn_blocking(move || {
                        bcrypt::hash(raw, bcrypt::DEFAULT_COST)
                    })
                    .await
                    .map_err(|e| GatewayError::Internal(format!("bcrypt join failed: {}", e)))?
                    .map_err(|e| GatewayError::Internal(format!("bcrypt hash failed: {}", e)))?;
                    link.pwd = Some(hashed);
                }
            } else {
                link.pwd = None;
            }
            link.expire_time = Some(resolve_expire_time(req.expire_days));
            sqlx::query(
                "UPDATE bi_panel_link SET valid = ?, enable_pwd = ?, pwd = ?, expire_time = ?, \
                 token = ?, context_snapshot = ? WHERE id = ?",
            )
            .bind(link.valid)
            .bind(link.enable_pwd)
            .bind(&link.pwd)
            .bind(link.expire_time)
            .bind(&link.token)
            .bind(&link.context_snapshot)
            .bind(link.id)
            .execute(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("update link failed: {}", e)))?;
            link
        }
    };
    Ok(LinkVO::from(link))
}

pub async fn link_get_by_panel_id(
    state: &DataBiState,
    panel_id: i64,
) -> Result<Option<LinkVO>, GatewayError> {
    let link: Option<BiPanelLink> = sqlx::query_as(
        "SELECT id, panel_id, valid, enable_pwd, pwd, expire_time, create_time, token, context_snapshot \
         FROM bi_panel_link WHERE panel_id = ?",
    )
    .bind(panel_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query link failed: {}", e)))?;
    Ok(link.map(LinkVO::from))
}

pub async fn link_get_context_snapshot(
    state: &DataBiState,
    token: &str,
) -> Result<Map<String, Value>, GatewayError> {
    let msg = "链接无效或缺少分享者上下文";
    let link: BiPanelLink = sqlx::query_as(
        "SELECT id, panel_id, valid, enable_pwd, pwd, expire_time, create_time, token, context_snapshot \
         FROM bi_panel_link WHERE token = ?",
    )
    .bind(token)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query link by token failed: {}", e)))?
    .ok_or_else(|| GatewayError::BadRequest(msg.to_string()))?;

    if link.valid != 1 {
        return Err(GatewayError::BadRequest(msg.to_string()));
    }
    let raw_snap = link
        .context_snapshot
        .as_deref()
        .filter(|s| !s.trim().is_empty())
        .ok_or_else(|| GatewayError::BadRequest(msg.to_string()))?;
    assert_not_expired(&link)?;

    let snap: Value = serde_json::from_str(raw_snap)
        .map_err(|_| GatewayError::BadRequest("分享者上下文快照无效".to_string()))?;
    let uid = snap
        .get("CURRENT_USER_ID")
        .and_then(crate::models::parse_json_i64)
        .ok_or_else(|| GatewayError::BadRequest("分享者上下文快照无效".to_string()))?;
    let uname = snap
        .get("CURRENT_USER_NAME")
        .and_then(|v| v.as_str())
        .unwrap_or_default()
        .to_string();
    let did = snap
        .get("CURRENT_USER_DEPT")
        .and_then(crate::models::parse_json_i64)
        .ok_or_else(|| GatewayError::BadRequest("分享者上下文快照无效".to_string()))?;
    let dids = snap
        .get("CURRENT_DEPT_AND_CHILDREN")
        .cloned()
        .unwrap_or_else(|| json!([]));

    let mut map = Map::new();
    map.insert("userId".to_string(), json!(uid));
    map.insert("username".to_string(), json!(uname));
    map.insert("deptId".to_string(), json!(did));
    map.insert("deptIds".to_string(), dids);
    Ok(map)
}

/// 通过公开链接查看大屏（含时效、BCrypt 密码与失败限流校验、冻结内容读取）
pub async fn link_view_by_token(
    state: &DataBiState,
    token: &str,
    pwd: Option<&str>,
    client_ip: &str,
) -> Result<PanelVO, GatewayError> {
    let mut link: BiPanelLink = sqlx::query_as(
        "SELECT id, panel_id, valid, enable_pwd, pwd, expire_time, create_time, token, context_snapshot \
         FROM bi_panel_link WHERE token = ?",
    )
    .bind(token)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query link failed: {}", e)))?
    .ok_or_else(|| GatewayError::BadRequest("链接不存在".to_string()))?;

    if link.valid != 1 {
        return Err(GatewayError::BadRequest("链接已失效".to_string()));
    }
    assert_not_expired(&link)?;

    if link.enable_pwd == Some(1) {
        let fail_key = link_fail_key(token, client_ip);
        if get_fail_count(state, &fail_key).await >= MAX_LINK_FAIL {
            warn!(key = %fail_key, "[viewByLinkId] 链接密码尝试次数超限");
            return Err(GatewayError::BadRequest(
                "密码错误次数过多，请 15 分钟后重试".to_string(),
            ));
        }

        let matched = match (pwd, link.pwd.as_deref().filter(|s| !s.trim().is_empty())) {
            (Some(raw), Some(stored)) if stored.starts_with("$2") => {
                let raw_owned = raw.to_string();
                let stored_owned = stored.to_string();
                tokio::task::spawn_blocking(move || bcrypt::verify(raw_owned, &stored_owned))
                    .await
                    .ok()
                    .and_then(Result::ok)
                    .unwrap_or(false)
            }
            (Some(raw), Some(stored))
                if gateway_kernel::constant_time_eq(raw.as_bytes(), stored.as_bytes()) =>
            {
                // 透明升级历史明文密码为 BCrypt
                let raw_owned = raw.to_string();
                if let Ok(Ok(hashed)) = tokio::task::spawn_blocking(move || {
                    bcrypt::hash(raw_owned, bcrypt::DEFAULT_COST)
                })
                .await
                {
                    let _ = sqlx::query("UPDATE bi_panel_link SET pwd = ? WHERE id = ?")
                        .bind(&hashed)
                        .bind(link.id)
                        .execute(&state.db)
                        .await;
                    link.pwd = Some(hashed);
                    info!(panel_id = link.panel_id, "历史明文链接密码已透明升级为 BCrypt");
                }
                true
            }
            _ => false,
        };

        if !matched {
            let times = incr_fail_count(state, &fail_key).await;
            warn!(times, "[viewByLinkId] 密码错误");
            return Err(GatewayError::BadRequest("密码错误".to_string()));
        }
        clear_fail_count(state, &fail_key).await;
    }

    if link
        .context_snapshot
        .as_deref()
        .map(str::trim)
        .is_none_or(str::is_empty)
    {
        return Err(GatewayError::BadRequest(
            "该旧链接缺少可验证的分享者上下文，请由有权限的用户重新创建分享链接".to_string(),
        ));
    }

    let mut panel: BiPanelGroup = sqlx::query_as(
        "SELECT id, name, pid, level, node_type, panel_style, panel_data, snapshot, status, \
         publish_scope, is_home, is_default, create_by, create_time, update_by, update_time, deleted \
         FROM bi_panel_group WHERE id = ? AND deleted = 0",
    )
    .bind(link.panel_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query panel failed: {}", e)))?
    .ok_or_else(|| GatewayError::BadRequest("驾驶舱不存在".to_string()))?;

    let charts = match panel_service::apply_published_content(state, &mut panel).await {
        Some(frozen) => frozen,
        None => panel_service::select_charts_by_panel_id(state, panel.id).await?,
    };
    let mut vo = PanelVO::from(panel);
    vo.charts = Some(charts.into_iter().map(ChartVO::from).collect());
    Ok(vo)
}

// ═══════════════════════════════════════════════════════════════════════════
// ShareService
// ═══════════════════════════════════════════════════════════════════════════

pub async fn share_list_by_panel_id(
    state: &DataBiState,
    panel_id: i64,
) -> Result<Vec<ShareVO>, GatewayError> {
    let rows: Vec<BiPanelShare> = sqlx::query_as(
        "SELECT id, panel_id, target_type, target_id, create_time \
         FROM bi_panel_share WHERE panel_id = ? ORDER BY create_time DESC",
    )
    .bind(panel_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query shares failed: {}", e)))?;
    Ok(rows.into_iter().map(ShareVO::from).collect())
}

pub async fn share_create(
    state: &DataBiState,
    req: &ShareRequest,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    let panel_id = req
        .panel_id
        .ok_or_else(|| GatewayError::BadRequest("驾驶舱ID不能为空".to_string()))?;
    panel_service::assure_write_access(state, panel_id, operator_name).await?;
    let target_ids = req
        .target_ids
        .as_deref()
        .filter(|s| !s.is_empty())
        .ok_or_else(|| GatewayError::BadRequest("分享目标不能为空".to_string()))?;
    let target_type = req.target_type.as_deref().unwrap_or("user");

    let mut tx = state
        .db
        .begin()
        .await
        .map_err(|e| GatewayError::Internal(format!("begin tx failed: {}", e)))?;
    for &tid in target_ids {
        sqlx::query(
            "DELETE FROM bi_panel_share WHERE panel_id = ? AND target_type = ? AND target_id = ?",
        )
        .bind(panel_id)
        .bind(target_type)
        .bind(tid)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete dup share failed: {}", e)))?;
        sqlx::query(
            "INSERT INTO bi_panel_share (id, panel_id, target_type, target_id, create_time) \
             VALUES (?, ?, ?, ?, NOW())",
        )
        .bind(next_id())
        .bind(panel_id)
        .bind(target_type)
        .bind(tid)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("insert share failed: {}", e)))?;
    }
    tx.commit()
        .await
        .map_err(|e| GatewayError::Internal(format!("commit share tx failed: {}", e)))?;
    Ok(())
}

pub async fn share_delete(
    state: &DataBiState,
    id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    let share: BiPanelShare = sqlx::query_as(
        "SELECT id, panel_id, target_type, target_id, create_time FROM bi_panel_share WHERE id = ?",
    )
    .bind(id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query share failed: {}", e)))?
    .ok_or_else(|| GatewayError::BadRequest("分享记录不存在".to_string()))?;

    panel_service::assure_write_access(state, share.panel_id, operator_name).await?;
    sqlx::query("DELETE FROM bi_panel_share WHERE id = ?")
        .bind(id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete share failed: {}", e)))?;
    Ok(())
}

// ═══════════════════════════════════════════════════════════════════════════
// FilterService
// ═══════════════════════════════════════════════════════════════════════════

pub async fn filter_list_by_panel_id(
    state: &DataBiState,
    panel_id: i64,
) -> Result<Vec<FilterVO>, GatewayError> {
    let rows: Vec<BiPanelFilter> = sqlx::query_as(
        "SELECT id, panel_id, component_id, filter_type, field_name, dataset_id, label, \
         default_value, options_json, style_json, required, create_time, update_time \
         FROM bi_panel_filter WHERE panel_id = ? ORDER BY create_time ASC",
    )
    .bind(panel_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query filters failed: {}", e)))?;
    Ok(rows.into_iter().map(FilterVO::from).collect())
}

pub async fn filter_save(
    state: &DataBiState,
    panel_id: Option<i64>,
    req: &FilterSaveRequest,
    operator_name: Option<&str>,
) -> Result<i64, GatewayError> {
    let filter_type = req.filter_type.as_deref().unwrap_or("select");
    let required = req.required.unwrap_or(0) as i8;

    if let Some(fid) = req.id {
        let existing: BiPanelFilter = sqlx::query_as(
            "SELECT id, panel_id, component_id, filter_type, field_name, dataset_id, label, \
             default_value, options_json, style_json, required, create_time, update_time \
             FROM bi_panel_filter WHERE id = ?",
        )
        .bind(fid)
        .fetch_optional(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query filter failed: {}", e)))?
        .ok_or_else(|| GatewayError::BadRequest("过滤组件不存在".to_string()))?;

        panel_service::assure_write_access(state, existing.panel_id, operator_name).await?;
        sqlx::query(
            "UPDATE bi_panel_filter SET filter_type = ?, field_name = ?, dataset_id = ?, \
             label = ?, default_value = ?, options_json = ?, style_json = ?, required = ?, \
             update_time = NOW() WHERE id = ?",
        )
        .bind(filter_type)
        .bind(&req.field_name)
        .bind(req.dataset_id)
        .bind(&req.label)
        .bind(&req.default_value)
        .bind(&req.options_json)
        .bind(&req.style_json)
        .bind(required)
        .bind(fid)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("update filter failed: {}", e)))?;
        Ok(fid)
    } else {
        let pid = panel_id
            .ok_or_else(|| GatewayError::BadRequest("过滤组件所属驾驶舱ID不能为空".to_string()))?;
        panel_service::assure_write_access(state, pid, operator_name).await?;
        let fid = next_id();
        let comp_id = req
            .component_id
            .clone()
            .unwrap_or_else(|| Uuid::new_v4().to_string());
        sqlx::query(
            "INSERT INTO bi_panel_filter \
             (id, panel_id, component_id, filter_type, field_name, dataset_id, label, \
              default_value, options_json, style_json, required, create_time, update_time) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())",
        )
        .bind(fid)
        .bind(pid)
        .bind(&comp_id)
        .bind(filter_type)
        .bind(&req.field_name)
        .bind(req.dataset_id)
        .bind(&req.label)
        .bind(&req.default_value)
        .bind(&req.options_json)
        .bind(&req.style_json)
        .bind(required)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("insert filter failed: {}", e)))?;
        Ok(fid)
    }
}

pub async fn filter_delete(
    state: &DataBiState,
    id: i64,
    operator_name: Option<&str>,
) -> Result<(), GatewayError> {
    let existing_panel: Option<i64> =
        sqlx::query_scalar("SELECT panel_id FROM bi_panel_filter WHERE id = ?")
            .bind(id)
            .fetch_optional(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("query filter failed: {}", e)))?;
    let panel_id =
        existing_panel.ok_or_else(|| GatewayError::BadRequest("过滤组件不存在".to_string()))?;
    panel_service::assure_write_access(state, panel_id, operator_name).await?;
    sqlx::query("DELETE FROM bi_panel_filter WHERE id = ?")
        .bind(id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete filter failed: {}", e)))?;
    Ok(())
}

// ═══════════════════════════════════════════════════════════════════════════
// FavoriteService
// ═══════════════════════════════════════════════════════════════════════════

pub async fn favorite_list_by_user(
    state: &DataBiState,
    user_id: i64,
    target_type: Option<&str>,
) -> Result<Vec<BiUserFavorite>, GatewayError> {
    if let Some(tt) = target_type.map(str::trim).filter(|s| !s.is_empty()) {
        sqlx::query_as::<_, BiUserFavorite>(
            "SELECT id, user_id, target_type, target_id, create_time \
             FROM bi_user_favorite WHERE user_id = ? AND target_type = ? ORDER BY create_time DESC",
        )
        .bind(user_id)
        .bind(tt)
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query favorites failed: {}", e)))
    } else {
        sqlx::query_as::<_, BiUserFavorite>(
            "SELECT id, user_id, target_type, target_id, create_time \
             FROM bi_user_favorite WHERE user_id = ? ORDER BY create_time DESC",
        )
        .bind(user_id)
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query favorites failed: {}", e)))
    }
}

pub async fn favorite_toggle(
    state: &DataBiState,
    user_id: i64,
    target_type: &str,
    target_id: i64,
) -> Result<Option<i64>, GatewayError> {
    let existing: Option<i64> = sqlx::query_scalar(
        "SELECT id FROM bi_user_favorite WHERE user_id = ? AND target_type = ? AND target_id = ?",
    )
    .bind(user_id)
    .bind(target_type)
    .bind(target_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("query favorite failed: {}", e)))?;

    if let Some(fid) = existing {
        sqlx::query("DELETE FROM bi_user_favorite WHERE id = ?")
            .bind(fid)
            .execute(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("delete favorite failed: {}", e)))?;
        return Ok(None);
    }

    let id = next_id();
    sqlx::query(
        "INSERT INTO bi_user_favorite (id, user_id, target_type, target_id, create_time) \
         VALUES (?, ?, ?, ?, NOW())",
    )
    .bind(id)
    .bind(user_id)
    .bind(target_type)
    .bind(target_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("insert favorite failed: {}", e)))?;
    Ok(Some(id))
}

pub async fn favorite_check(
    state: &DataBiState,
    user_id: i64,
    target_type: &str,
    target_id: i64,
) -> Result<bool, GatewayError> {
    let found: Option<i64> = sqlx::query_scalar(
        "SELECT id FROM bi_user_favorite WHERE user_id = ? AND target_type = ? AND target_id = ?",
    )
    .bind(user_id)
    .bind(target_type)
    .bind(target_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("check favorite failed: {}", e)))?;
    Ok(found.is_some())
}
