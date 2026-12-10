//! 动态模型配置管理与客户端目标缓存（等价于 Java `DynamicModelFactory` + `ModelConfigService`）。

use crate::crypto::AesCryptoService;
use crate::models::{AiModelConfigRow, ModelConfigReq, ModelConfigVO, DEFAULT_TIMEOUT_MS};
use admin_infra::next_snowflake_id;
use gateway_kernel::GatewayError;
use moka::future::Cache;
use once_cell::sync::Lazy;
use regex::Regex;
use reqwest::Client;
use serde_json::{json, Value};
use sqlx::MySqlPool;
use std::sync::Arc;
use std::time::{Duration, Instant};
use tracing::info;

static LOGIC_CODE_RE: Lazy<Regex> = Lazy::new(|| Regex::new(r"^[a-zA-Z0-9._-]{2,64}$").unwrap());
static VERSIONED_BASE_URL: Lazy<Regex> = Lazy::new(|| Regex::new(r".*/v\d+$").unwrap());
static SECRET_MASK_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"(sk-[A-Za-z0-9_-]{8,}|Bearer\s+[A-Za-z0-9._-]+)").unwrap());

#[derive(Debug, Clone)]
pub struct ResolvedModelTarget {
    pub config: AiModelConfigRow,
    pub base_url: String,
    pub api_key: String,
    pub timeout: Duration,
}

pub struct DynamicModelFactory {
    db: MySqlPool,
    crypto: Arc<AesCryptoService>,
    cache: Cache<String, Arc<ResolvedModelTarget>>,
}

impl DynamicModelFactory {
    pub fn new(db: MySqlPool, crypto: Arc<AesCryptoService>) -> Self {
        let cache = Cache::builder()
            .max_capacity(2_000)
            .time_to_live(Duration::from_secs(300))
            .build();
        Self { db, crypto, cache }
    }

    pub async fn get_target(
        &self,
        tenant_id: i64,
        logic_code: &str,
        expected_type: &str,
    ) -> Result<Arc<ResolvedModelTarget>, GatewayError> {
        let key = cache_key(tenant_id, logic_code, expected_type);
        if let Some(hit) = self.cache.get(&key).await {
            return Ok(hit);
        }

        let config = load_by_logic_code(&self.db, tenant_id, logic_code)
            .await?
            .ok_or_else(|| GatewayError::NotFound(format!("未找到逻辑模型配置: {}", logic_code)))?;

        if config.is_enabled != 1 {
            return Err(GatewayError::BadRequest(format!(
                "逻辑模型已停用: {}",
                logic_code
            )));
        }
        if !config.model_type.eq_ignore_ascii_case(expected_type) {
            return Err(GatewayError::BadRequest(format!(
                "模型类型不匹配，期望 {}，实际 {}",
                expected_type, config.model_type
            )));
        }

        let mut api_key = self.crypto.decrypt(&config.api_key_encrypted)?;
        if api_key.trim().is_empty() && config.provider.eq_ignore_ascii_case("OLLAMA") {
            api_key = "ollama".to_string();
        }
        let base_url = if expected_type.eq_ignore_ascii_case("RERANK") {
            config.base_url.trim().trim_end_matches('/').to_string()
        } else {
            normalize_base_url(&config.base_url)
        };
        let timeout_ms = if config.timeout_ms > 0 {
            config.timeout_ms as u64
        } else {
            DEFAULT_TIMEOUT_MS as u64
        };
        let target = Arc::new(ResolvedModelTarget {
            config,
            base_url,
            api_key,
            timeout: Duration::from_millis(timeout_ms),
        });
        self.cache.insert(key, target.clone()).await;
        Ok(target)
    }

    pub async fn evict(&self, tenant_id: i64, logic_code: &str) {
        for mt in ["CHAT", "EMBEDDING", "RERANK"] {
            self.cache.invalidate(&cache_key(tenant_id, logic_code, mt)).await;
        }
        info!(tenant_id, logic_code, "已失效动态模型缓存");
    }
}

pub fn normalize_base_url(base_url: &str) -> String {
    let trimmed = base_url.trim().trim_end_matches('/');
    if VERSIONED_BASE_URL.is_match(trimmed) {
        trimmed.to_string()
    } else {
        format!("{}/v1", trimmed)
    }
}

fn cache_key(tenant_id: i64, logic_code: &str, model_type: &str) -> String {
    format!("{}::{}::{}", tenant_id, logic_code, model_type.to_uppercase())
}

async fn load_by_logic_code(
    db: &MySqlPool,
    tenant_id: i64,
    logic_code: &str,
) -> Result<Option<AiModelConfigRow>, GatewayError> {
    sqlx::query_as(
        "SELECT id, tenant_id, logic_code, model_type, provider, base_url, \
                api_key_encrypted, actual_model_name, timeout_ms, is_enabled, \
                is_deleted, created_at, updated_at \
         FROM ai_model_config \
         WHERE tenant_id = ? AND logic_code = ? AND is_deleted = 0 LIMIT 1",
    )
    .bind(tenant_id)
    .bind(logic_code)
    .fetch_optional(db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询逻辑模型配置失败: {}", e)))
}

pub struct ModelConfigService {
    db: MySqlPool,
    crypto: Arc<AesCryptoService>,
    factory: Arc<DynamicModelFactory>,
    http: Client,
}

impl ModelConfigService {
    pub fn new(
        db: MySqlPool,
        crypto: Arc<AesCryptoService>,
        factory: Arc<DynamicModelFactory>,
        http: Client,
    ) -> Self {
        Self {
            db,
            crypto,
            factory,
            http,
        }
    }

    pub async fn list(
        &self,
        tenant_id: i64,
        model_type: Option<&str>,
        keyword: Option<&str>,
    ) -> Result<Vec<ModelConfigVO>, GatewayError> {
        let mut qb = sqlx::QueryBuilder::new(
            "SELECT id, tenant_id, logic_code, model_type, provider, base_url, \
                    api_key_encrypted, actual_model_name, timeout_ms, is_enabled, \
                    is_deleted, created_at, updated_at \
             FROM ai_model_config WHERE tenant_id = ",
        );
        qb.push_bind(tenant_id);
        qb.push(" AND is_deleted = 0");
        if let Some(mt) = model_type.map(str::trim).filter(|s| !s.is_empty()) {
            qb.push(" AND model_type = ").push_bind(mt);
        }
        if let Some(kw) = keyword.map(str::trim).filter(|s| !s.is_empty()) {
            let like = format!("%{}%", kw);
            qb.push(" AND (logic_code LIKE ")
                .push_bind(like.clone())
                .push(" OR actual_model_name LIKE ")
                .push_bind(like)
                .push(")");
        }
        qb.push(" ORDER BY updated_at DESC, id DESC");

        let rows: Vec<AiModelConfigRow> = qb
            .build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询模型列表失败: {}", e)))?;

        rows.into_iter().map(|r| self.to_vo(r)).collect()
    }

    pub async fn get_by_id(&self, tenant_id: i64, id: i64) -> Result<ModelConfigVO, GatewayError> {
        let row = self.require_existing(tenant_id, id).await?;
        self.to_vo(row)
    }

    pub async fn create(
        &self,
        tenant_id: i64,
        req: ModelConfigReq,
    ) -> Result<ModelConfigVO, GatewayError> {
        validate_req(&req)?;
        let logic_code = req.logic_code.trim();
        if load_by_logic_code(&self.db, tenant_id, logic_code)
            .await?
            .is_some()
        {
            return Err(GatewayError::Conflict(format!(
                "逻辑模型编码已存在: {}",
                logic_code
            )));
        }
        let api_key_plain = req.api_key.as_deref().map(str::trim).unwrap_or("");
        if !req.provider.trim().eq_ignore_ascii_case("OLLAMA") && api_key_plain.is_empty() {
            return Err(GatewayError::BadRequest(
                "新增模型配置时 API Key 不能为空".to_string(),
            ));
        }

        let id = next_snowflake_id();
        let encrypted = if api_key_plain.is_empty() {
            String::new()
        } else {
            self.crypto.encrypt(api_key_plain)?
        };
        let timeout_ms = req.timeout_ms.unwrap_or(DEFAULT_TIMEOUT_MS);
        let is_enabled = req.is_enabled.unwrap_or(1);

        sqlx::query(
            "INSERT INTO ai_model_config ( \
                id, tenant_id, logic_code, model_type, provider, base_url, \
                api_key_encrypted, actual_model_name, timeout_ms, is_enabled, is_deleted \
             ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)",
        )
        .bind(id)
        .bind(tenant_id)
        .bind(logic_code)
        .bind(req.model_type.trim())
        .bind(req.provider.trim())
        .bind(req.base_url.trim())
        .bind(encrypted)
        .bind(req.actual_model_name.trim())
        .bind(timeout_ms)
        .bind(is_enabled)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("新增模型配置失败: {}", e)))?;

        self.factory.evict(tenant_id, logic_code).await;
        info!(tenant_id, id, logic_code, "新增动态模型配置");
        self.get_by_id(tenant_id, id).await
    }

    pub async fn update(
        &self,
        tenant_id: i64,
        id: i64,
        req: ModelConfigReq,
    ) -> Result<ModelConfigVO, GatewayError> {
        validate_req(&req)?;
        let existing = self.require_existing(tenant_id, id).await?;
        let old_code = existing.logic_code.clone();
        let new_code = req.logic_code.trim();
        if old_code != new_code
            && load_by_logic_code(&self.db, tenant_id, new_code)
                .await?
                .is_some()
        {
            return Err(GatewayError::Conflict(format!(
                "逻辑模型编码已存在: {}",
                new_code
            )));
        }
        let api_key_encrypted = match req.api_key.as_deref().map(str::trim) {
            Some(k) if !k.is_empty() => self.crypto.encrypt(k)?,
            _ => existing.api_key_encrypted,
        };
        let timeout_ms = req.timeout_ms.unwrap_or(DEFAULT_TIMEOUT_MS);
        let is_enabled = req.is_enabled.unwrap_or(i32::from(existing.is_enabled));

        sqlx::query(
            "UPDATE ai_model_config \
             SET logic_code = ?, model_type = ?, provider = ?, base_url = ?, \
                 api_key_encrypted = ?, actual_model_name = ?, timeout_ms = ?, is_enabled = ? \
             WHERE id = ? AND tenant_id = ? AND is_deleted = 0",
        )
        .bind(new_code)
        .bind(req.model_type.trim())
        .bind(req.provider.trim())
        .bind(req.base_url.trim())
        .bind(api_key_encrypted)
        .bind(req.actual_model_name.trim())
        .bind(timeout_ms)
        .bind(is_enabled)
        .bind(id)
        .bind(tenant_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新模型配置失败: {}", e)))?;

        self.factory.evict(tenant_id, &old_code).await;
        if old_code != new_code {
            self.factory.evict(tenant_id, new_code).await;
        }
        self.get_by_id(tenant_id, id).await
    }

    pub async fn update_status(
        &self,
        tenant_id: i64,
        id: i64,
        is_enabled: Option<i32>,
    ) -> Result<(), GatewayError> {
        let existing = self.require_existing(tenant_id, id).await?;
        let flag = if is_enabled == Some(1) { 1 } else { 0 };
        sqlx::query(
            "UPDATE ai_model_config SET is_enabled = ? \
             WHERE id = ? AND tenant_id = ? AND is_deleted = 0",
        )
        .bind(flag)
        .bind(id)
        .bind(tenant_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新模型状态失败: {}", e)))?;
        self.factory.evict(tenant_id, &existing.logic_code).await;
        Ok(())
    }

    pub async fn delete(&self, tenant_id: i64, id: i64) -> Result<(), GatewayError> {
        let existing = self.require_existing(tenant_id, id).await?;
        sqlx::query(
            "UPDATE ai_model_config SET is_deleted = ? \
             WHERE id = ? AND tenant_id = ? AND is_deleted = 0",
        )
        .bind(id)
        .bind(id)
        .bind(tenant_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("删除模型配置失败: {}", e)))?;
        self.factory.evict(tenant_id, &existing.logic_code).await;
        Ok(())
    }

    pub async fn test_connection(&self, tenant_id: i64, id: i64) -> Result<Value, GatewayError> {
        let entity = self.require_existing(tenant_id, id).await?;
        if entity.is_enabled != 1 {
            return Err(GatewayError::BadRequest(
                "模型已停用，请先启用后再测试连通性".to_string(),
            ));
        }
        let start = Instant::now();
        let mt = entity.model_type.trim().to_uppercase();
        let res: Result<(), String> = match mt.as_str() {
            "EMBEDDING" => match self.factory.get_target(tenant_id, &entity.logic_code, "EMBEDDING").await {
                Ok(t) => {
                    let url = format!("{}/embeddings", t.base_url);
                    let mut req = self
                        .http
                        .post(url)
                        .timeout(Duration::from_secs(10))
                        .json(&json!({"model": t.config.actual_model_name, "input": ["ping"]}));
                    if !t.api_key.is_empty() {
                        req = req.bearer_auth(&t.api_key);
                    }
                    req.send()
                        .await
                        .and_then(|r| r.error_for_status())
                        .map(|_| ())
                        .map_err(|e| e.to_string())
                }
                Err(e) => Err(e.to_string()),
            },
            "RERANK" => match self.factory.get_target(tenant_id, &entity.logic_code, "RERANK").await {
                Ok(t) => self
                    .http
                    .head(&t.base_url)
                    .timeout(Duration::from_secs(5))
                    .send()
                    .await
                    .map(|_| ())
                    .map_err(|e| e.to_string()),
                Err(e) => Err(e.to_string()),
            },
            _ => match self.factory.get_target(tenant_id, &entity.logic_code, "CHAT").await {
                Ok(t) => {
                    let url = format!("{}/chat/completions", t.base_url);
                    let mut req = self
                        .http
                        .post(url)
                        .timeout(Duration::from_secs(15))
                        .json(&json!({
                            "model": t.config.actual_model_name,
                            "messages": [{"role": "user", "content": "ping"}],
                            "max_tokens": 8
                        }));
                    if !t.api_key.is_empty() {
                        req = req.bearer_auth(&t.api_key);
                    }
                    req.send()
                        .await
                        .and_then(|r| r.error_for_status())
                        .map(|_| ())
                        .map_err(|e| e.to_string())
                }
                Err(e) => Err(e.to_string()),
            },
        };

        let latency_ms = start.elapsed().as_millis() as i64;
        match res {
            Ok(()) => Ok(json!({
                "reachable": true,
                "latencyMs": latency_ms,
                "message": "连通性测试成功"
            })),
            Err(raw) => {
                let safe = SECRET_MASK_RE.replace_all(&raw, "[MASKED]").into_owned();
                Ok(json!({
                    "reachable": false,
                    "latencyMs": latency_ms,
                    "message": safe
                }))
            }
        }
    }

    async fn require_existing(
        &self,
        tenant_id: i64,
        id: i64,
    ) -> Result<AiModelConfigRow, GatewayError> {
        sqlx::query_as(
            "SELECT id, tenant_id, logic_code, model_type, provider, base_url, \
                    api_key_encrypted, actual_model_name, timeout_ms, is_enabled, \
                    is_deleted, created_at, updated_at \
             FROM ai_model_config WHERE id = ? AND tenant_id = ? AND is_deleted = 0",
        )
        .bind(id)
        .bind(tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询模型配置失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound("模型配置不存在".to_string()))
    }

    fn to_vo(&self, row: AiModelConfigRow) -> Result<ModelConfigVO, GatewayError> {
        let plain = self.crypto.decrypt(&row.api_key_encrypted).unwrap_or_default();
        Ok(ModelConfigVO {
            id: row.id,
            tenant_id: row.tenant_id,
            logic_code: row.logic_code,
            model_type: row.model_type,
            provider: row.provider,
            base_url: row.base_url,
            api_key_masked: self.crypto.mask(&plain),
            actual_model_name: row.actual_model_name,
            timeout_ms: row.timeout_ms,
            is_enabled: i32::from(row.is_enabled),
            created_at: row.created_at,
            updated_at: row.updated_at,
        })
    }
}

fn validate_req(req: &ModelConfigReq) -> Result<(), GatewayError> {
    let code = req.logic_code.trim();
    if !LOGIC_CODE_RE.is_match(code) {
        return Err(GatewayError::BadRequest(
            "逻辑模型编码仅支持字母、数字及 ._-，长度 2~64".to_string(),
        ));
    }
    let mt = req.model_type.trim();
    if !matches!(mt, "CHAT" | "EMBEDDING" | "RERANK") {
        return Err(GatewayError::BadRequest(
            "模型类型仅支持 CHAT/EMBEDDING/RERANK".to_string(),
        ));
    }
    let provider = req.provider.trim();
    if !matches!(provider, "OPENAI_COMPATIBLE" | "OLLAMA") {
        return Err(GatewayError::BadRequest(
            "厂商协议仅支持 OPENAI_COMPATIBLE/OLLAMA".to_string(),
        ));
    }
    if req.base_url.trim().is_empty() {
        return Err(GatewayError::BadRequest("基础地址不能为空".to_string()));
    }
    if req.actual_model_name.trim().is_empty() {
        return Err(GatewayError::BadRequest("实际模型名不能为空".to_string()));
    }
    if let Some(ms) = req.timeout_ms {
        if !(1000..=300_000).contains(&ms) {
            return Err(GatewayError::BadRequest(
                "超时范围需在 1000ms ~ 300000ms 之间".to_string(),
            ));
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalize_urls() {
        assert_eq!(normalize_base_url("https://api.openai.com/"), "https://api.openai.com/v1");
        assert_eq!(normalize_base_url("https://api.openai.com/v1/"), "https://api.openai.com/v1");
        assert_eq!(
            normalize_base_url("https://open.bigmodel.cn/api/paas/v4"),
            "https://open.bigmodel.cn/api/paas/v4"
        );
    }
}
