//! 内容型配置版本管理服务（1:1 迁移自 Java `ContentVersionService` + `AgentContentController`）。
//! 统一按「租户 + 内容类型 + 编码 + 版本」管理提示词、技能 SOP、工具说明、话术模板与用户消息：
//! - 生效版本唯一（发布/回滚先归档旧生效版本，并发幂等）
//! - 读取优先 DB、缺失回退，带 TTL 内存缓存且写后即失效
//! - 全量审计流水写入 `ai_content_change_log`

use admin_infra::next_snowflake_id;
use chrono::NaiveDateTime;
use gateway_kernel::GatewayError;
use regex::Regex;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use sqlx::{MySql, MySqlPool, QueryBuilder};
use std::collections::HashMap;
use std::sync::{Arc, LazyLock, RwLock};
use std::time::{Duration, Instant};

pub const TYPE_AGENT_PROMPT: &str = "AGENT_PROMPT";
pub const TYPE_SKILL_INSTRUCTION: &str = "SKILL_INSTRUCTION";
pub const TYPE_TOOL_DESCRIPTION: &str = "TOOL_DESCRIPTION";
pub const TYPE_ANSWER_TEMPLATE: &str = "ANSWER_TEMPLATE";
pub const TYPE_MESSAGE: &str = "MESSAGE";

const STATUS_DRAFT: &str = "DRAFT";
const STATUS_PUBLISHED: &str = "PUBLISHED";
const STATUS_ARCHIVED: &str = "ARCHIVED";

const ACTION_SAVE_DRAFT: &str = "SAVE_DRAFT";
const ACTION_PUBLISH: &str = "PUBLISH";
const ACTION_ROLLBACK: &str = "ROLLBACK";
const ACTION_ARCHIVE: &str = "ARCHIVE";

const MAX_BODY_CHARS: usize = 200_000;
const MAX_NOTE_CHARS: usize = 500;

static TYPE_RE: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"^[A-Z][A-Z0-9_]{1,31}$").unwrap());
static CODE_RE: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"^[A-Za-z0-9_.:-]{1,128}$").unwrap());

// ======================== Entities & DTOs ========================

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct AiContentVersion {
    pub id: i64,
    pub tenant_id: i64,
    pub content_type: String,
    pub content_code: String,
    pub version: i32,
    pub body: String,
    pub checksum: Option<String>,
    pub status: String,
    pub change_note: Option<String>,
    pub created_by: Option<String>,
    pub published_by: Option<String>,
    pub published_at: Option<NaiveDateTime>,
    pub archived_at: Option<NaiveDateTime>,
    pub rolled_back_from: Option<i32>,
    pub deleted: Option<i8>,
    pub created_at: Option<NaiveDateTime>,
    pub updated_at: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct AiContentChangeLog {
    pub id: i64,
    pub tenant_id: i64,
    pub content_type: String,
    pub content_code: String,
    pub action: String,
    pub from_version: Option<i32>,
    pub to_version: Option<i32>,
    pub operator: Option<String>,
    pub reason: Option<String>,
    pub created_at: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
#[serde(rename_all = "camelCase")]
pub struct AiContentSummary {
    pub content_type: String,
    pub content_code: String,
    pub max_version: Option<i32>,
    pub published_version: Option<i32>,
    pub version_count: i64,
    pub updated_at: Option<NaiveDateTime>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ContentQueryReq {
    pub content_type: Option<String>,
    pub content_code: Option<String>,
    pub limit: Option<i32>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ContentDetailReq {
    pub content_type: String,
    pub content_code: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ContentSaveDraftReq {
    pub content_type: String,
    pub content_code: String,
    pub body: String,
    pub change_note: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ContentVersionActionReq {
    pub content_type: String,
    pub content_code: String,
    pub version: i32,
    pub change_note: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ContentHistoryReq {
    pub content_type: String,
    pub content_code: String,
    pub limit: Option<i32>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ContentEvictReq {
    pub content_type: Option<String>,
    pub content_code: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ContentDetailVO {
    pub content_type: String,
    pub content_code: String,
    pub effective_body: Option<String>,
    pub published_version: Option<i32>,
    pub versions: Vec<AiContentVersion>,
    pub history: Vec<AiContentChangeLog>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ContentImportResultVO {
    pub content_type: String,
    pub created: usize,
    pub versions: HashMap<String, i32>,
}

// ======================== Service ========================

type BodyCacheKey = (i64, String, String);
type BodyCacheEntry = (Option<String>, Instant);
type BodyCacheMap = HashMap<BodyCacheKey, BodyCacheEntry>;

#[derive(Clone)]
pub struct ContentVersionService {
    db: MySqlPool,
    cache_ttl: Duration,
    body_cache: Arc<RwLock<BodyCacheMap>>,
}

impl ContentVersionService {
    pub fn new(db: MySqlPool, cache_ttl_seconds: u64) -> Self {
        Self {
            db,
            cache_ttl: Duration::from_secs(cache_ttl_seconds.max(1)),
            body_cache: Arc::new(RwLock::new(HashMap::new())),
        }
    }

    pub async fn published_body(
        &self,
        tenant_id: i64,
        content_type: &str,
        content_code: &str,
    ) -> Result<Option<String>, GatewayError> {
        let ctype = normalize_type(content_type)?;
        let code = normalize_code(content_code)?;
        let key = (tenant_id, ctype.clone(), code.clone());
        let now = Instant::now();
        if let Ok(guard) = self.body_cache.read() {
            if let Some((body, exp)) = guard.get(&key) {
                if *exp > now {
                    return Ok(body.clone());
                }
            }
        }
        let row: Option<(String,)> = sqlx::query_as(
            "SELECT body FROM ai_content_version \
             WHERE tenant_id = ? AND content_type = ? AND content_code = ? \
               AND status = 'PUBLISHED' AND deleted = 0 LIMIT 1",
        )
        .bind(tenant_id)
        .bind(&ctype)
        .bind(&code)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询已发布内容失败: {}", e)))?;

        let body = row.map(|(b,)| b).filter(|b| !b.trim().is_empty());
        if let Ok(mut guard) = self.body_cache.write() {
            guard.insert(key, (body.clone(), now + self.cache_ttl));
        }
        Ok(body)
    }

    pub async fn list_summaries(
        &self,
        tenant_id: i64,
        content_type: Option<&str>,
        content_code: Option<&str>,
        limit: i32,
    ) -> Result<Vec<AiContentSummary>, GatewayError> {
        let ctype = match content_type.map(str::trim).filter(|s| !s.is_empty()) {
            Some(t) => Some(normalize_type(t)?),
            None => None,
        };
        let code = match content_code.map(str::trim).filter(|s| !s.is_empty()) {
            Some(c) => Some(normalize_code(c)?),
            None => None,
        };
        let safe_limit = limit.clamp(1, 500);

        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT content_type, content_code, \
             MAX(version) AS max_version, \
             MAX(CASE WHEN status = 'PUBLISHED' THEN version END) AS published_version, \
             COUNT(*) AS version_count, \
             MAX(updated_at) AS updated_at \
             FROM ai_content_version WHERE tenant_id = ",
        );
        qb.push_bind(tenant_id).push(" AND deleted = 0");
        if let Some(ref t) = ctype {
            qb.push(" AND content_type = ").push_bind(t.as_str());
        }
        if let Some(ref c) = code {
            qb.push(" AND content_code = ").push_bind(c.as_str());
        }
        qb.push(" GROUP BY content_type, content_code ORDER BY content_type, content_code LIMIT ")
            .push_bind(safe_limit);

        qb.build_query_as::<AiContentSummary>()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询内容版本概览失败: {}", e)))
    }

    pub async fn list_versions(
        &self,
        tenant_id: i64,
        content_type: &str,
        content_code: &str,
    ) -> Result<Vec<AiContentVersion>, GatewayError> {
        let ctype = normalize_type(content_type)?;
        let code = normalize_code(content_code)?;
        sqlx::query_as::<_, AiContentVersion>(
            "SELECT id, tenant_id, content_type, content_code, version, body, checksum, status, \
             change_note, created_by, published_by, published_at, archived_at, \
             rolled_back_from, deleted, created_at, updated_at \
             FROM ai_content_version \
             WHERE tenant_id = ? AND content_type = ? AND content_code = ? AND deleted = 0 \
             ORDER BY version DESC",
        )
        .bind(tenant_id)
        .bind(&ctype)
        .bind(&code)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询内容版本列表失败: {}", e)))
    }

    pub async fn history(
        &self,
        tenant_id: i64,
        content_type: &str,
        content_code: &str,
        limit: i32,
    ) -> Result<Vec<AiContentChangeLog>, GatewayError> {
        let ctype = normalize_type(content_type)?;
        let code = normalize_code(content_code)?;
        let safe_limit = limit.clamp(1, 200);
        sqlx::query_as::<_, AiContentChangeLog>(
            "SELECT id, tenant_id, content_type, content_code, action, \
             from_version, to_version, operator, reason, created_at \
             FROM ai_content_change_log \
             WHERE tenant_id = ? AND content_type = ? AND content_code = ? \
             ORDER BY id DESC LIMIT ?",
        )
        .bind(tenant_id)
        .bind(&ctype)
        .bind(&code)
        .bind(safe_limit)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询内容变更历史失败: {}", e)))
    }

    pub async fn detail(
        &self,
        tenant_id: i64,
        content_type: &str,
        content_code: &str,
    ) -> Result<ContentDetailVO, GatewayError> {
        let versions = self
            .list_versions(tenant_id, content_type, content_code)
            .await?;
        let published_version = versions
            .iter()
            .find(|v| v.status.eq_ignore_ascii_case(STATUS_PUBLISHED))
            .map(|v| v.version);
        let effective_body = self
            .published_body(tenant_id, content_type, content_code)
            .await?;
        let history = self
            .history(tenant_id, content_type, content_code, 50)
            .await?;
        Ok(ContentDetailVO {
            content_type: normalize_type(content_type)?,
            content_code: normalize_code(content_code)?,
            effective_body,
            published_version,
            versions,
            history,
        })
    }

    pub async fn save_draft(
        &self,
        tenant_id: i64,
        content_type: &str,
        content_code: &str,
        body: &str,
        change_note: Option<&str>,
        operator: &str,
    ) -> Result<i32, GatewayError> {
        let ctype = normalize_type(content_type)?;
        let code = normalize_code(content_code)?;
        let normalized_body = validate_body(body)?;
        let op = normalize_operator(operator);
        let note = truncate_note(change_note);

        let max_ver: Option<i32> = sqlx::query_scalar(
            "SELECT MAX(version) FROM ai_content_version \
             WHERE tenant_id = ? AND content_type = ? AND content_code = ?",
        )
        .bind(tenant_id)
        .bind(&ctype)
        .bind(&code)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询最大版本号失败: {}", e)))?;
        let next_ver = max_ver.unwrap_or(0) + 1;
        let prev_pub = self.current_published_version(tenant_id, &ctype, &code).await?;

        let id = next_snowflake_id();
        let checksum = sha256_hex(&normalized_body);
        sqlx::query(
            "INSERT INTO ai_content_version \
             (id, tenant_id, content_type, content_code, version, body, checksum, \
              status, change_note, created_by, deleted) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)",
        )
        .bind(id)
        .bind(tenant_id)
        .bind(&ctype)
        .bind(&code)
        .bind(next_ver)
        .bind(&normalized_body)
        .bind(&checksum)
        .bind(STATUS_DRAFT)
        .bind(&note)
        .bind(&op)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("保存内容草稿失败: {}", e)))?;

        self.record_log(
            tenant_id,
            &ctype,
            &code,
            ACTION_SAVE_DRAFT,
            prev_pub,
            Some(next_ver),
            &op,
            note.as_deref(),
        )
        .await?;
        self.evict(tenant_id, &ctype, &code);
        Ok(next_ver)
    }

    pub async fn publish(
        &self,
        tenant_id: i64,
        content_type: &str,
        content_code: &str,
        version: i32,
        change_note: Option<&str>,
        operator: &str,
    ) -> Result<(), GatewayError> {
        self.activate_version(
            tenant_id,
            content_type,
            content_code,
            version,
            change_note,
            operator,
            false,
        )
        .await
    }

    pub async fn rollback(
        &self,
        tenant_id: i64,
        content_type: &str,
        content_code: &str,
        target_version: i32,
        change_note: Option<&str>,
        operator: &str,
    ) -> Result<(), GatewayError> {
        self.activate_version(
            tenant_id,
            content_type,
            content_code,
            target_version,
            change_note,
            operator,
            true,
        )
        .await
    }

    #[allow(clippy::too_many_arguments)]
    async fn activate_version(
        &self,
        tenant_id: i64,
        content_type: &str,
        content_code: &str,
        version: i32,
        change_note: Option<&str>,
        operator: &str,
        is_rollback: bool,
    ) -> Result<(), GatewayError> {
        if version < 1 {
            return Err(GatewayError::BadRequest("版本号必须大于等于 1".to_string()));
        }
        let ctype = normalize_type(content_type)?;
        let code = normalize_code(content_code)?;
        let op = normalize_operator(operator);

        let target: Option<(i64, String)> = sqlx::query_as(
            "SELECT id, status FROM ai_content_version \
             WHERE tenant_id = ? AND content_type = ? AND content_code = ? \
               AND version = ? AND deleted = 0 LIMIT 1",
        )
        .bind(tenant_id)
        .bind(&ctype)
        .bind(&code)
        .bind(version)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询目标内容版本失败: {}", e)))?;

        let (target_id, target_status) = target.ok_or_else(|| {
            GatewayError::NotFound(format!("内容版本不存在: version={}", version))
        })?;
        if target_status.eq_ignore_ascii_case(STATUS_PUBLISHED) {
            return Ok(());
        }

        let prev_pub = self.current_published_version(tenant_id, &ctype, &code).await?;
        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启事务失败: {}", e)))?;

        sqlx::query(
            "UPDATE ai_content_version SET status = 'ARCHIVED', archived_at = NOW() \
             WHERE tenant_id = ? AND content_type = ? AND content_code = ? \
               AND status = 'PUBLISHED' AND deleted = 0",
        )
        .bind(tenant_id)
        .bind(&ctype)
        .bind(&code)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("归档旧生效版本失败: {}", e)))?;

        let rolled_from = if is_rollback { prev_pub } else { None };
        let res = sqlx::query(
            "UPDATE ai_content_version \
             SET status = 'PUBLISHED', published_by = ?, published_at = NOW(), \
                 archived_at = NULL, rolled_back_from = ? \
             WHERE tenant_id = ? AND id = ? AND deleted = 0",
        )
        .bind(&op)
        .bind(rolled_from)
        .bind(tenant_id)
        .bind(target_id)
        .execute(&mut *tx)
        .await;

        match res {
            Ok(_) => {
                tx.commit()
                    .await
                    .map_err(|e| GatewayError::Internal(format!("提交事务失败: {}", e)))?;
            }
            Err(e) if e.to_string().contains("Duplicate entry") => {
                let _ = tx.rollback().await;
                self.evict(tenant_id, &ctype, &code);
                return Ok(());
            }
            Err(e) => {
                let _ = tx.rollback().await;
                return Err(GatewayError::Internal(format!("发布内容版本失败: {}", e)));
            }
        }

        let action = if is_rollback {
            ACTION_ROLLBACK
        } else {
            ACTION_PUBLISH
        };
        self.record_log(
            tenant_id,
            &ctype,
            &code,
            action,
            prev_pub,
            Some(version),
            &op,
            truncate_note(change_note).as_deref(),
        )
        .await?;
        self.evict(tenant_id, &ctype, &code);
        Ok(())
    }

    pub async fn archive(
        &self,
        tenant_id: i64,
        content_type: &str,
        content_code: &str,
        version: i32,
        change_note: Option<&str>,
        operator: &str,
    ) -> Result<(), GatewayError> {
        if version < 1 {
            return Err(GatewayError::BadRequest("版本号必须大于等于 1".to_string()));
        }
        let ctype = normalize_type(content_type)?;
        let code = normalize_code(content_code)?;
        let op = normalize_operator(operator);

        let target: Option<(i64, String)> = sqlx::query_as(
            "SELECT id, status FROM ai_content_version \
             WHERE tenant_id = ? AND content_type = ? AND content_code = ? \
               AND version = ? AND deleted = 0 LIMIT 1",
        )
        .bind(tenant_id)
        .bind(&ctype)
        .bind(&code)
        .bind(version)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询目标内容版本失败: {}", e)))?;

        let (target_id, target_status) = target.ok_or_else(|| {
            GatewayError::NotFound(format!("内容版本不存在: version={}", version))
        })?;
        if target_status.eq_ignore_ascii_case(STATUS_ARCHIVED) {
            return Ok(());
        }

        sqlx::query(
            "UPDATE ai_content_version SET status = 'ARCHIVED', archived_at = NOW() \
             WHERE tenant_id = ? AND id = ? AND deleted = 0",
        )
        .bind(tenant_id)
        .bind(target_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("归档内容版本失败: {}", e)))?;

        self.record_log(
            tenant_id,
            &ctype,
            &code,
            ACTION_ARCHIVE,
            Some(version),
            None,
            &op,
            truncate_note(change_note).as_deref(),
        )
        .await?;
        self.evict(tenant_id, &ctype, &code);
        Ok(())
    }

    /// 批量导入默认话术/消息草稿（人工审核后发布）。
    pub async fn import_defaults(
        &self,
        tenant_id: i64,
        content_type: &str,
        entries: &[(&str, &str)],
        operator: &str,
    ) -> Result<ContentImportResultVO, GatewayError> {
        let mut versions = HashMap::new();
        for (code, body) in entries {
            let v = self
                .save_draft(
                    tenant_id,
                    content_type,
                    code,
                    body,
                    Some("从系统默认配置导入草稿"),
                    operator,
                )
                .await?;
            versions.insert((*code).to_string(), v);
        }
        Ok(ContentImportResultVO {
            content_type: content_type.to_string(),
            created: versions.len(),
            versions,
        })
    }

    pub fn evict(&self, tenant_id: i64, content_type: &str, content_code: &str) {
        if let (Ok(t), Ok(c)) = (normalize_type(content_type), normalize_code(content_code)) {
            if let Ok(mut guard) = self.body_cache.write() {
                guard.remove(&(tenant_id, t, c));
            }
        }
    }

    pub fn evict_all(&self) {
        if let Ok(mut guard) = self.body_cache.write() {
            guard.clear();
        }
    }

    async fn current_published_version(
        &self,
        tenant_id: i64,
        ctype: &str,
        code: &str,
    ) -> Result<Option<i32>, GatewayError> {
        sqlx::query_scalar(
            "SELECT version FROM ai_content_version \
             WHERE tenant_id = ? AND content_type = ? AND content_code = ? \
               AND status = 'PUBLISHED' AND deleted = 0 LIMIT 1",
        )
        .bind(tenant_id)
        .bind(ctype)
        .bind(code)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询当前生效版本失败: {}", e)))
    }

    #[allow(clippy::too_many_arguments)]
    async fn record_log(
        &self,
        tenant_id: i64,
        ctype: &str,
        code: &str,
        action: &str,
        from_ver: Option<i32>,
        to_ver: Option<i32>,
        operator: &str,
        reason: Option<&str>,
    ) -> Result<(), GatewayError> {
        let id = next_snowflake_id();
        sqlx::query(
            "INSERT INTO ai_content_change_log \
             (id, tenant_id, content_type, content_code, action, \
              from_version, to_version, operator, reason) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
        )
        .bind(id)
        .bind(tenant_id)
        .bind(ctype)
        .bind(code)
        .bind(action)
        .bind(from_ver)
        .bind(to_ver)
        .bind(operator)
        .bind(reason)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("写入内容变更流水失败: {}", e)))?;
        Ok(())
    }
}

pub fn default_answer_templates() -> &'static [(&'static str, &'static str)] {
    &[
        ("clarify_ambiguous", "请问您希望查询哪个时间范围或业务口径？"),
        ("empty_result", "当前条件下未查询到匹配数据，建议放宽筛选条件后重试。"),
        ("confirm_write_action", "该操作将修改业务数据，请确认参数无误后审批执行。"),
    ]
}

pub fn default_message_templates() -> &'static [(&'static str, &'static str)] {
    &[
        ("run_cancelled", "任务已由用户主动中止。"),
        ("tool_timeout", "工具调用超时，请稍后重试。"),
        ("permission_denied", "当前账号缺少执行该操作的权限。"),
    ]
}

// ======================== Pure Validation Helpers ========================

pub fn normalize_type(raw: &str) -> Result<String, GatewayError> {
    let t = raw.trim().to_ascii_uppercase();
    if !TYPE_RE.is_match(&t) {
        return Err(GatewayError::BadRequest(format!(
            "非法内容类型 [{}]（仅允许大写字母/数字/下划线，长度 2..=32）",
            raw
        )));
    }
    Ok(t)
}

pub fn normalize_code(raw: &str) -> Result<String, GatewayError> {
    let c = raw.trim();
    if !CODE_RE.is_match(c) {
        return Err(GatewayError::BadRequest(format!(
            "非法内容编码 [{}]（仅允许字母/数字/_.:-，长度 1..=128）",
            raw
        )));
    }
    Ok(c.to_string())
}

pub fn validate_body(raw: &str) -> Result<String, GatewayError> {
    if raw.trim().is_empty() {
        return Err(GatewayError::BadRequest("内容正文不能为空".to_string()));
    }
    if raw.chars().count() > MAX_BODY_CHARS {
        return Err(GatewayError::BadRequest(format!(
            "内容正文超过长度上限（最大 {} 字符）",
            MAX_BODY_CHARS
        )));
    }
    Ok(raw.to_string())
}

pub fn truncate_note(raw: Option<&str>) -> Option<String> {
    let s = raw.map(str::trim).filter(|s| !s.is_empty())?;
    let truncated: String = s.chars().take(MAX_NOTE_CHARS).collect();
    Some(truncated)
}

fn normalize_operator(op: &str) -> String {
    let t = op.trim();
    if t.is_empty() {
        "system".to_string()
    } else {
        t.to_string()
    }
}

pub fn sha256_hex(input: &str) -> String {
    let mut hasher = Sha256::new();
    hasher.update(input.as_bytes());
    let digest = hasher.finalize();
    let mut out = String::with_capacity(64);
    for b in digest {
        out.push_str(&format!("{:02x}", b));
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn validates_type_code_and_checksum() {
        assert_eq!(normalize_type(" agent_prompt ").unwrap(), "AGENT_PROMPT");
        assert!(normalize_type("1invalid").is_err());
        assert_eq!(normalize_code("sales.qa:v1").unwrap(), "sales.qa:v1");
        assert!(normalize_code("bad space").is_err());
        assert!(validate_body("   ").is_err());
        assert_eq!(sha256_hex("hello").len(), 64);
    }

    #[test]
    fn truncates_change_note_safely() {
        let long = "中".repeat(600);
        let t = truncate_note(Some(&long)).unwrap();
        assert_eq!(t.chars().count(), MAX_NOTE_CHARS);
        assert!(truncate_note(Some("   ")).is_none());
    }
}
