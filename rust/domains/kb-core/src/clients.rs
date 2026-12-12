//! 外部引擎客户端封装：`AiGatewayClient`、`EsClient`、`MilvusClient`。
//!
//! 所有外部依赖均遵循故障隔离与超时兜底原则，当 ES / Milvus / AI Gateway 离线或未启用时，
//! 调用方可以安全降级至 MySQL 关键词检索或友好提示而不触发服务崩溃。

use crate::{AiGatewayClientConfig, EsClientConfig, MilvusClientConfig};
use gateway_kernel::{GatewayError, HEADER_INTERNAL_TOKEN};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::sync::Arc;
use std::time::Duration;
use tokio::sync::RwLock;
use tracing::warn;

/// 单路召回命中项（Milvus / ES / MySQL 统一中间表示）。
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EngineHit {
    pub chunk_id: i64,
    pub doc_id: i64,
    pub kb_id: i64,
    pub content: String,
    pub score: f64,
    pub source: String,
}

/// 知识切片双写索引记录（供 `FAST_INDEX` Worker 同步至 ES 与 Milvus）。
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChunkIndexRecord {
    pub chunk_id: i64,
    pub tenant_id: i64,
    pub kb_id: i64,
    pub doc_id: i64,
    pub doc_status: String,
    pub content: String,
    pub window_content: String,
    pub section_path: Option<String>,
}

/// Wiki 词条 ES 索引记录（供 `SLOW_SEMANTIC` Worker 同步至 `kb_wiki_idx`）。
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WikiIndexRecord {
    pub wiki_id: i64,
    pub tenant_id: i64,
    pub kb_id: i64,
    pub title: String,
    pub summary: String,
    pub approval_status: String,
    pub perm_bucket_hash: String,
}

/// 语义层元数据索引文档（隔离于 `bizScene=SEMANTIC_LAYER`）。
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemanticDocRecord {
    pub doc_id: String,
    pub doc_type: String,
    pub code: String,
    pub model_id: Option<i64>,
    pub name: String,
    #[serde(default)]
    pub text: Option<String>,
    #[serde(default)]
    pub synonyms: Option<Vec<String>>,
    #[serde(default)]
    pub enum_values: Option<Vec<String>>,
    #[serde(default)]
    pub formula_desc: Option<String>,
    #[serde(default)]
    pub status: Option<String>,
}

/// 语义层检索单条命中。
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SemanticHitRecord {
    pub doc_id: String,
    pub doc_type: String,
    pub code: String,
    pub model_id: Option<i64>,
    pub name: String,
    pub score: f64,
    pub source: String,
}

/// `ai-gateway-service` HTTP 客户端：支持 Embedding、Rerank、非流式与流式对话。
#[derive(Clone)]
pub struct AiGatewayClient {
    pub config: AiGatewayClientConfig,
    internal_token: String,
    http: reqwest::Client,
}

impl AiGatewayClient {
    pub fn new(
        config: AiGatewayClientConfig,
        internal_token: String,
        http: reqwest::Client,
    ) -> Self {
        Self {
            config,
            internal_token,
            http,
        }
    }

    /// 调用 `POST /v1/embeddings` 批量生成向量。
    pub async fn embed(&self, texts: &[String]) -> Result<Vec<Vec<f32>>, GatewayError> {
        if texts.is_empty() {
            return Ok(Vec::new());
        }
        let url = format!("{}/v1/embeddings", self.config.base_url.trim_end_matches('/'));
        let resp = self
            .http
            .post(&url)
            .timeout(Duration::from_secs(20))
            .header("X-Gateway-Verified", "1")
            .header(HEADER_INTERNAL_TOKEN, &self.internal_token)
            .json(&json!({
                "model": self.config.embed_logic_code,
                "input": texts
            }))
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("embedding request failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "embedding status {}",
                resp.status()
            )));
        }

        let body: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::Internal(format!("embedding json parse failed: {}", e)))?;

        let arr = body
            .get("data")
            .and_then(|d| d.as_array())
            .ok_or_else(|| GatewayError::Internal("embedding response missing data".to_string()))?;

        let mut vectors = Vec::with_capacity(arr.len());
        for item in arr {
            let emb = item
                .get("embedding")
                .and_then(|e| e.as_array())
                .ok_or_else(|| GatewayError::Internal("missing embedding vector".to_string()))?;
            let vec: Vec<f32> = emb
                .iter()
                .filter_map(|v| v.as_f64().map(|f| f as f32))
                .collect();
            vectors.push(vec);
        }
        Ok(vectors)
    }

    /// 调用 `POST /v1/rerank` 对候选文本执行 Cross-Encoder 精排，返回 `(index, relevance_score)`。
    pub async fn rerank(
        &self,
        query: &str,
        documents: &[String],
        timeout_ms: u64,
    ) -> Result<Vec<(usize, f64)>, GatewayError> {
        if documents.is_empty() {
            return Ok(Vec::new());
        }
        let url = format!("{}/v1/rerank", self.config.base_url.trim_end_matches('/'));
        let resp = self
            .http
            .post(&url)
            .timeout(Duration::from_millis(timeout_ms.max(500)))
            .header("X-Gateway-Verified", "1")
            .header(HEADER_INTERNAL_TOKEN, &self.internal_token)
            .json(&json!({
                "model": self.config.rerank_logic_code,
                "query": query,
                "documents": documents
            }))
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("rerank request failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "rerank status {}",
                resp.status()
            )));
        }

        let body: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::Internal(format!("rerank json parse failed: {}", e)))?;

        let results = body
            .get("results")
            .or_else(|| body.get("data"))
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default();

        let mut scores = Vec::with_capacity(results.len());
        for item in results {
            if let (Some(idx), Some(score)) = (
                item.get("index").and_then(|v| v.as_u64()),
                item.get("relevance_score")
                    .or_else(|| item.get("score"))
                    .and_then(|v| v.as_f64()),
            ) {
                scores.push((idx as usize, score));
            }
        }
        Ok(scores)
    }

    /// 调用 `POST /v1/chat/completions`（非流式）用于 Wiki 合成、问句改写与意图分类。
    pub async fn chat_complete(
        &self,
        logic_code: Option<&str>,
        system_prompt: &str,
        user_query: &str,
        temperature: f64,
    ) -> Result<String, GatewayError> {
        let model = logic_code
            .filter(|s| !s.trim().is_empty())
            .unwrap_or(&self.config.chat_strong_logic_code);
        let url = format!(
            "{}/v1/chat/completions",
            self.config.base_url.trim_end_matches('/')
        );
        let resp = self
            .http
            .post(&url)
            .timeout(Duration::from_secs(self.config.timeout_secs.max(45)))
            .header("X-Gateway-Verified", "1")
            .header(HEADER_INTERNAL_TOKEN, &self.internal_token)
            .json(&json!({
                "model": model,
                "stream": false,
                "temperature": temperature,
                "messages": [
                    { "role": "system", "content": system_prompt },
                    { "role": "user", "content": user_query }
                ]
            }))
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("chat complete failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "chat complete status {}",
                resp.status()
            )));
        }

        let body: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::Internal(format!("chat complete parse failed: {}", e)))?;

        let content = body
            .get("choices")
            .and_then(|c| c.get(0))
            .and_then(|c| c.get("message"))
            .and_then(|m| m.get("content"))
            .and_then(|s| s.as_str())
            .unwrap_or("")
            .trim()
            .to_string();
        Ok(content)
    }

    /// 调用 `POST /v1/chat/completions`（`stream: true`）返回原始流式 HTTP 响应。
    pub async fn chat_stream(
        &self,
        logic_code: Option<&str>,
        system_prompt: &str,
        user_query: &str,
        temperature: f64,
    ) -> Result<reqwest::Response, GatewayError> {
        let model = logic_code
            .filter(|s| !s.trim().is_empty())
            .unwrap_or(&self.config.chat_fast_logic_code);
        let url = format!(
            "{}/v1/chat/completions",
            self.config.base_url.trim_end_matches('/')
        );
        let resp = self
            .http
            .post(&url)
            .timeout(Duration::from_secs(self.config.timeout_secs.max(30)))
            .header("X-Gateway-Verified", "1")
            .header(HEADER_INTERNAL_TOKEN, &self.internal_token)
            .json(&json!({
                "model": model,
                "stream": true,
                "temperature": temperature,
                "messages": [
                    { "role": "system", "content": system_prompt },
                    { "role": "user", "content": user_query }
                ]
            }))
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("chat stream failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "chat stream status {}",
                resp.status()
            )));
        }
        Ok(resp)
    }
}

/// Elasticsearch REST 客户端（BM25 召回 + 切片/Wiki 写入 + 语义层元数据读写）。
#[derive(Clone)]
pub struct EsClient {
    pub config: EsClientConfig,
    http: reqwest::Client,
}

impl EsClient {
    pub fn new(config: EsClientConfig, http: reqwest::Client) -> Self {
        Self { config, http }
    }

    fn apply_auth(&self, req: reqwest::RequestBuilder) -> reqwest::RequestBuilder {
        if !self.config.username.is_empty() {
            req.basic_auth(&self.config.username, Some(&self.config.password))
        } else {
            req
        }
    }

    /// 批量写入切片文档至 `kb_chunk_idx`。
    pub async fn bulk_upsert_chunks(
        &self,
        chunks: &[ChunkIndexRecord],
    ) -> Result<usize, GatewayError> {
        if !self.config.enabled || chunks.is_empty() {
            return Ok(0);
        }
        let mut ndjson = String::new();
        for c in chunks {
            let meta = json!({
                "index": {
                    "_index": self.config.chunk_index,
                    "_id": c.chunk_id.to_string()
                }
            });
            let payload = json!({
                "chunk_id": c.chunk_id,
                "tenant_id": c.tenant_id,
                "kb_id": c.kb_id,
                "doc_id": c.doc_id,
                "doc_status": c.doc_status,
                "content": c.content,
                "window_content": c.window_content,
                "section_path": c.section_path.as_deref().unwrap_or("")
            });
            ndjson.push_str(&meta.to_string());
            ndjson.push('\n');
            ndjson.push_str(&payload.to_string());
            ndjson.push('\n');
        }

        let url = format!("{}/_bulk?refresh=wait_for", self.config.base_url.trim_end_matches('/'));
        let resp = self
            .apply_auth(
                self.http
                    .post(&url)
                    .timeout(Duration::from_secs(15))
                    .header("Content-Type", "application/x-ndjson")
                    .body(ndjson),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("es chunk bulk failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "es chunk bulk status {}",
                resp.status()
            )));
        }
        Ok(chunks.len())
    }

    /// 按 `tenant_id` 与 `doc_id` 清理 `kb_chunk_idx` 中的历史切片。
    pub async fn delete_chunks_by_doc(
        &self,
        tenant_id: i64,
        doc_id: i64,
    ) -> Result<(), GatewayError> {
        if !self.config.enabled {
            return Ok(());
        }
        let url = format!(
            "{}/{}/_delete_by_query?conflicts=proceed&refresh=true",
            self.config.base_url.trim_end_matches('/'),
            self.config.chunk_index
        );
        let body = json!({
            "query": {
                "bool": {
                    "filter": [
                        { "term": { "tenant_id": tenant_id } },
                        { "term": { "doc_id": doc_id } }
                    ]
                }
            }
        });
        let resp = self
            .apply_auth(
                self.http
                    .post(&url)
                    .timeout(Duration::from_secs(10))
                    .json(&body),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("es delete_by_query failed: {}", e)))?;

        if !resp.status().is_success() && resp.status().as_u16() != 404 {
            return Err(GatewayError::ServiceUnavailable(format!(
                "es delete_by_query status {}",
                resp.status()
            )));
        }
        Ok(())
    }

    /// 将单条 Wiki 词条写入 `kb_wiki_idx`。
    pub async fn upsert_wiki(&self, rec: &WikiIndexRecord) -> Result<(), GatewayError> {
        if !self.config.enabled {
            return Ok(());
        }
        let url = format!(
            "{}/{}/_doc/{}?refresh=wait_for",
            self.config.base_url.trim_end_matches('/'),
            self.config.wiki_index,
            rec.wiki_id
        );
        let resp = self
            .apply_auth(
                self.http
                    .put(&url)
                    .timeout(Duration::from_secs(10))
                    .json(&json!({
                        "wiki_id": rec.wiki_id,
                        "tenant_id": rec.tenant_id,
                        "kb_id": rec.kb_id,
                        "title": rec.title,
                        "summary": rec.summary,
                        "approval_status": rec.approval_status,
                        "perm_bucket_hash": rec.perm_bucket_hash
                    })),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("es wiki upsert failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "es wiki upsert status {}",
                resp.status()
            )));
        }
        Ok(())
    }

    /// 在 `kb_chunk_idx` 上执行带租户/空间/状态前置过滤的 BM25 检索。
    pub async fn search_chunks(
        &self,
        tenant_id: i64,
        kb_ids: &[i64],
        query: &str,
        top_k: usize,
        timeout_ms: u64,
    ) -> Result<Vec<EngineHit>, GatewayError> {
        if !self.config.enabled || kb_ids.is_empty() || query.trim().is_empty() {
            return Ok(Vec::new());
        }
        let url = format!(
            "{}/{}/_search",
            self.config.base_url.trim_end_matches('/'),
            self.config.chunk_index
        );
        let body = json!({
            "size": top_k.clamp(1, 100),
            "query": {
                "bool": {
                    "must": [
                        {
                            "multi_match": {
                                "query": query,
                                "fields": ["content^2", "window_content", "section_path^1.5", "tags"]
                            }
                        }
                    ],
                    "filter": [
                        { "term": { "tenant_id": tenant_id } },
                        { "terms": { "kb_id": kb_ids } },
                        { "term": { "doc_status": "ACTIVE" } }
                    ]
                }
            }
        });

        let resp = self
            .apply_auth(
                self.http
                    .post(&url)
                    .timeout(Duration::from_millis(timeout_ms.max(500)))
                    .json(&body),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("es search failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "es search status {}",
                resp.status()
            )));
        }

        let val: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::Internal(format!("es parse failed: {}", e)))?;

        let hits = val
            .get("hits")
            .and_then(|h| h.get("hits"))
            .and_then(|a| a.as_array())
            .cloned()
            .unwrap_or_default();

        let mut out = Vec::with_capacity(hits.len());
        for h in hits {
            let score = h.get("_score").and_then(|s| s.as_f64()).unwrap_or(0.0);
            let Some(src) = h.get("_source") else {
                continue;
            };
            let chunk_id = src
                .get("chunk_id")
                .and_then(|v| v.as_i64())
                .or_else(|| h.get("_id").and_then(|v| v.as_str()).and_then(|s| s.parse().ok()))
                .unwrap_or(0);
            let doc_id = src.get("doc_id").and_then(|v| v.as_i64()).unwrap_or(0);
            let kb_id = src.get("kb_id").and_then(|v| v.as_i64()).unwrap_or(0);
            let content = src
                .get("content")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string();
            if chunk_id > 0 {
                out.push(EngineHit {
                    chunk_id,
                    doc_id,
                    kb_id,
                    content,
                    score,
                    source: "BM25".to_string(),
                });
            }
        }
        Ok(out)
    }

    /// 语义层独立索引 `sem_meta_idx` 批量写入。
    pub async fn upsert_semantic(
        &self,
        tenant_id: i64,
        docs: &[SemanticDocRecord],
    ) -> Result<usize, GatewayError> {
        if !self.config.enabled || docs.is_empty() {
            return Ok(0);
        }
        let mut ndjson = String::new();
        for d in docs {
            let meta = json!({
                "index": {
                    "_index": self.config.semantic_index,
                    "_id": d.doc_id
                }
            });
            let payload = json!({
                "tenant_id": tenant_id,
                "doc_id": d.doc_id,
                "doc_type": d.doc_type,
                "code": d.code,
                "model_id": d.model_id,
                "name": d.name,
                "text": d.text.as_deref().unwrap_or(""),
                "synonyms": d.synonyms.clone().unwrap_or_default(),
                "enum_values": d.enum_values.clone().unwrap_or_default(),
                "formula_desc": d.formula_desc.as_deref().unwrap_or(""),
                "status": d.status.as_deref().unwrap_or("ACTIVE")
            });
            ndjson.push_str(&meta.to_string());
            ndjson.push('\n');
            ndjson.push_str(&payload.to_string());
            ndjson.push('\n');
        }

        let url = format!("{}/_bulk?refresh=wait_for", self.config.base_url.trim_end_matches('/'));
        let resp = self
            .apply_auth(
                self.http
                    .post(&url)
                    .timeout(Duration::from_secs(10))
                    .header("Content-Type", "application/x-ndjson")
                    .body(ndjson),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("es semantic bulk failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "es semantic bulk status {}",
                resp.status()
            )));
        }
        Ok(docs.len())
    }

    /// 语义层独立索引 `sem_meta_idx` 批量删除。
    pub async fn delete_semantic(&self, doc_ids: &[String]) -> Result<usize, GatewayError> {
        if !self.config.enabled || doc_ids.is_empty() {
            return Ok(0);
        }
        let mut ndjson = String::new();
        for id in doc_ids {
            let meta = json!({
                "delete": {
                    "_index": self.config.semantic_index,
                    "_id": id
                }
            });
            ndjson.push_str(&meta.to_string());
            ndjson.push('\n');
        }
        let url = format!("{}/_bulk?refresh=wait_for", self.config.base_url.trim_end_matches('/'));
        let resp = self
            .apply_auth(
                self.http
                    .post(&url)
                    .timeout(Duration::from_secs(10))
                    .header("Content-Type", "application/x-ndjson")
                    .body(ndjson),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("es semantic delete failed: {}", e)))?;
        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "es semantic delete status {}",
                resp.status()
            )));
        }
        Ok(doc_ids.len())
    }

    /// 语义层独立索引 `sem_meta_idx` BM25 检索。
    pub async fn search_semantic(
        &self,
        tenant_id: i64,
        query: &str,
        doc_types: &[String],
        top_k: usize,
    ) -> Result<Vec<SemanticHitRecord>, GatewayError> {
        if !self.config.enabled || query.trim().is_empty() {
            return Ok(Vec::new());
        }
        let mut filters = vec![json!({ "term": { "tenant_id": tenant_id } })];
        if !doc_types.is_empty() {
            filters.push(json!({ "terms": { "doc_type": doc_types } }));
        }
        let body = json!({
            "size": top_k.clamp(1, 50),
            "query": {
                "bool": {
                    "must": [{
                        "multi_match": {
                            "query": query,
                            "fields": ["name^3", "code^2", "synonyms^2", "text", "formula_desc"]
                        }
                    }],
                    "filter": filters
                }
            }
        });
        let url = format!(
            "{}/{}/_search",
            self.config.base_url.trim_end_matches('/'),
            self.config.semantic_index
        );
        let resp = self
            .apply_auth(
                self.http
                    .post(&url)
                    .timeout(Duration::from_secs(3))
                    .json(&body),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("es semantic search failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "es semantic search status {}",
                resp.status()
            )));
        }
        let val: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::Internal(format!("es semantic parse failed: {}", e)))?;

        let hits = val
            .get("hits")
            .and_then(|h| h.get("hits"))
            .and_then(|a| a.as_array())
            .cloned()
            .unwrap_or_default();

        let mut out = Vec::with_capacity(hits.len());
        for h in hits {
            let score = h.get("_score").and_then(|s| s.as_f64()).unwrap_or(0.0);
            let Some(src) = h.get("_source") else {
                continue;
            };
            out.push(SemanticHitRecord {
                doc_id: src.get("doc_id").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                doc_type: src.get("doc_type").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                code: src.get("code").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                model_id: src.get("model_id").and_then(|v| v.as_i64()),
                name: src.get("name").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                score,
                source: "ES".to_string(),
            });
        }
        Ok(out)
    }

    /// 聚合高频关键词分布（供 `/api/kb/insights/keyword-distribution` 优先使用 ES 聚合）。
    pub async fn aggregate_top_keywords(
        &self,
        tenant_id: i64,
        kb_id: Option<i64>,
        top_n: usize,
    ) -> Result<Vec<(String, i64)>, GatewayError> {
        if !self.config.enabled {
            return Ok(Vec::new());
        }
        let mut filters = vec![json!({ "term": { "tenant_id": tenant_id } })];
        if let Some(kid) = kb_id.filter(|&v| v > 0) {
            filters.push(json!({ "term": { "kb_id": kid } }));
        }
        let body = json!({
            "size": 0,
            "query": { "bool": { "filter": filters } },
            "aggs": {
                "top_keywords": {
                    "terms": {
                        "field": "content",
                        "size": top_n.clamp(1, 100)
                    }
                }
            }
        });
        let url = format!(
            "{}/{}/_search",
            self.config.base_url.trim_end_matches('/'),
            self.config.chunk_index
        );
        let resp = self
            .apply_auth(
                self.http
                    .post(&url)
                    .timeout(Duration::from_secs(4))
                    .json(&body),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("es keyword agg failed: {}", e)))?;

        if !resp.status().is_success() {
            return Ok(Vec::new());
        }
        let val: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::Internal(format!("es keyword agg parse failed: {}", e)))?;
        let buckets = val
            .get("aggregations")
            .and_then(|a| a.get("top_keywords"))
            .and_then(|t| t.get("buckets"))
            .and_then(|b| b.as_array())
            .cloned()
            .unwrap_or_default();

        let mut out = Vec::with_capacity(buckets.len());
        for b in buckets {
            if let (Some(key), Some(cnt)) = (
                b.get("key").and_then(|v| v.as_str()),
                b.get("doc_count").and_then(|v| v.as_i64()),
            ) {
                let k = key.trim();
                if k.chars().count() >= 2 && k.chars().count() <= 24 {
                    out.push((k.to_string(), cnt));
                }
            }
        }
        Ok(out)
    }
}

/// Milvus REST v2 客户端（切片向量写入/清理/召回 + 语义层向量读写）。
#[derive(Clone)]
pub struct MilvusClient {
    pub config: MilvusClientConfig,
    http: reqwest::Client,
    active_collection: Arc<RwLock<String>>,
}

impl MilvusClient {
    pub fn new(config: MilvusClientConfig, http: reqwest::Client) -> Self {
        let active_collection = Arc::new(RwLock::new(config.collection.clone()));
        Self {
            config,
            http,
            active_collection,
        }
    }

    /// 获取当前生效的在线向量集合名（支持蓝绿热切换）。
    pub async fn active_collection_name(&self) -> String {
        self.active_collection.read().await.clone()
    }

    /// 热切换当前在线向量集合名（无需重启进程）。
    pub async fn set_active_collection(&self, collection: impl Into<String>) {
        let next = collection.into();
        if !next.trim().is_empty() {
            let mut guard = self.active_collection.write().await;
            *guard = next.trim().to_string();
        }
    }

    fn apply_auth(&self, req: reqwest::RequestBuilder) -> reqwest::RequestBuilder {
        if !self.config.token.is_empty() {
            req.bearer_auth(&self.config.token)
        } else {
            req
        }
    }

    /// 批量写入知识切片向量至 `kb_chunk_vec`。
    pub async fn upsert_chunks(
        &self,
        chunks: &[ChunkIndexRecord],
        vectors: &[Vec<f32>],
    ) -> Result<usize, GatewayError> {
        if !self.config.enabled || chunks.is_empty() || chunks.len() != vectors.len() {
            return Ok(0);
        }
        let rows: Vec<Value> = chunks
            .iter()
            .zip(vectors.iter())
            .map(|(c, v)| {
                json!({
                    "chunk_id": c.chunk_id,
                    "tenant_id": c.tenant_id,
                    "kb_id": c.kb_id,
                    "doc_id": c.doc_id,
                    "doc_status": c.doc_status,
                    "content": c.content,
                    "vector": v
                })
            })
            .collect();

        let collection = self.active_collection_name().await;
        let url = format!(
            "{}/v2/vectordb/entities/upsert",
            self.config.uri.trim_end_matches('/')
        );
        let resp = self
            .apply_auth(
                self.http
                    .post(&url)
                    .timeout(Duration::from_secs(15))
                    .json(&json!({
                        "collectionName": collection,
                        "data": rows
                    })),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("milvus chunk upsert failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "milvus chunk upsert status {}",
                resp.status()
            )));
        }
        Ok(chunks.len())
    }

    /// 按 `tenant_id` 与 `doc_id` 删除 `kb_chunk_vec` 中的旧切片向量。
    pub async fn delete_chunks_by_doc(
        &self,
        tenant_id: i64,
        doc_id: i64,
    ) -> Result<(), GatewayError> {
        if !self.config.enabled {
            return Ok(());
        }
        let collection = self.active_collection_name().await;
        let filter = format!("tenant_id == {} && doc_id == {}", tenant_id, doc_id);
        let url = format!(
            "{}/v2/vectordb/entities/delete",
            self.config.uri.trim_end_matches('/')
        );
        let resp = self
            .apply_auth(
                self.http
                    .post(&url)
                    .timeout(Duration::from_secs(10))
                    .json(&json!({
                        "collectionName": collection,
                        "filter": filter
                    })),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("milvus delete failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "milvus delete status {}",
                resp.status()
            )));
        }
        Ok(())
    }

    /// 在 `kb_chunk_vec` 上执行标量前置过滤向量检索。
    pub async fn search_chunks(
        &self,
        tenant_id: i64,
        kb_ids: &[i64],
        vector: &[f32],
        top_k: usize,
        timeout_ms: u64,
    ) -> Result<Vec<EngineHit>, GatewayError> {
        if !self.config.enabled || kb_ids.is_empty() || vector.is_empty() {
            return Ok(Vec::new());
        }
        let kb_csv = kb_ids
            .iter()
            .map(i64::to_string)
            .collect::<Vec<_>>()
            .join(",");
        let filter = format!(
            "tenant_id == {} && kb_id in [{}] && doc_status == \"ACTIVE\"",
            tenant_id, kb_csv
        );
        let collection = self.active_collection_name().await;
        let url = format!(
            "{}/v2/vectordb/entities/search",
            self.config.uri.trim_end_matches('/')
        );
        let body = json!({
            "collectionName": collection,
            "data": [vector],
            "limit": top_k.clamp(1, 100),
            "filter": filter,
            "outputFields": ["chunk_id", "doc_id", "kb_id", "content"]
        });

        let resp = self
            .apply_auth(
                self.http
                    .post(&url)
                    .timeout(Duration::from_millis(timeout_ms.max(500)))
                    .json(&body),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("milvus search failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "milvus search status {}",
                resp.status()
            )));
        }

        let val: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::Internal(format!("milvus parse failed: {}", e)))?;

        let arr = val
            .get("data")
            .and_then(|d| d.as_array())
            .cloned()
            .unwrap_or_default();

        let mut out = Vec::with_capacity(arr.len());
        for item in arr {
            let chunk_id = item
                .get("chunk_id")
                .or_else(|| item.get("id"))
                .and_then(|v| v.as_i64())
                .unwrap_or(0);
            let doc_id = item.get("doc_id").and_then(|v| v.as_i64()).unwrap_or(0);
            let kb_id = item.get("kb_id").and_then(|v| v.as_i64()).unwrap_or(0);
            let content = item
                .get("content")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string();
            let score = item
                .get("distance")
                .or_else(|| item.get("score"))
                .and_then(|v| v.as_f64())
                .unwrap_or(0.0);
            if chunk_id > 0 {
                out.push(EngineHit {
                    chunk_id,
                    doc_id,
                    kb_id,
                    content,
                    score,
                    source: "VECTOR".to_string(),
                });
            }
        }
        Ok(out)
    }

    /// 语义层独立 Collection `sem_meta_vec` 批量写入。
    pub async fn upsert_semantic(
        &self,
        tenant_id: i64,
        docs: &[SemanticDocRecord],
        vectors: &[Vec<f32>],
    ) -> Result<usize, GatewayError> {
        if !self.config.enabled || docs.is_empty() || docs.len() != vectors.len() {
            return Ok(0);
        }
        let rows: Vec<Value> = docs
            .iter()
            .zip(vectors.iter())
            .map(|(d, v)| {
                json!({
                    "doc_id": d.doc_id,
                    "tenant_id": tenant_id,
                    "doc_type": d.doc_type,
                    "code": d.code,
                    "model_id": d.model_id.unwrap_or(0),
                    "name": d.name,
                    "vector": v
                })
            })
            .collect();

        let url = format!(
            "{}/v2/vectordb/entities/upsert",
            self.config.uri.trim_end_matches('/')
        );
        let resp = self
            .apply_auth(
                self.http
                    .post(&url)
                    .timeout(Duration::from_secs(10))
                    .json(&json!({
                        "collectionName": self.config.semantic_collection,
                        "data": rows
                    })),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("milvus semantic upsert failed: {}", e)))?;

        if !resp.status().is_success() {
            warn!(status = %resp.status(), "milvus semantic upsert returned non-200");
            return Err(GatewayError::ServiceUnavailable(format!(
                "milvus semantic upsert status {}",
                resp.status()
            )));
        }
        Ok(docs.len())
    }

    /// 语义层独立 Collection `sem_meta_vec` 批量删除。
    pub async fn delete_semantic(&self, doc_ids: &[String]) -> Result<usize, GatewayError> {
        if !self.config.enabled || doc_ids.is_empty() {
            return Ok(0);
        }
        let quoted: Vec<String> = doc_ids
            .iter()
            .map(|id| format!("\"{}\"", id.replace('"', "")))
            .collect();
        let filter = format!("doc_id in [{}]", quoted.join(","));
        let url = format!(
            "{}/v2/vectordb/entities/delete",
            self.config.uri.trim_end_matches('/')
        );
        let resp = self
            .apply_auth(
                self.http
                    .post(&url)
                    .timeout(Duration::from_secs(10))
                    .json(&json!({
                        "collectionName": self.config.semantic_collection,
                        "filter": filter
                    })),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("milvus semantic delete failed: {}", e)))?;
        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "milvus semantic delete status {}",
                resp.status()
            )));
        }
        Ok(doc_ids.len())
    }

    /// 语义层独立 Collection `sem_meta_vec` 向量检索。
    pub async fn search_semantic(
        &self,
        tenant_id: i64,
        vector: &[f32],
        doc_types: &[String],
        top_k: usize,
    ) -> Result<Vec<SemanticHitRecord>, GatewayError> {
        if !self.config.enabled || vector.is_empty() {
            return Ok(Vec::new());
        }
        let mut filter = format!("tenant_id == {}", tenant_id);
        if !doc_types.is_empty() {
            let quoted: Vec<String> = doc_types
                .iter()
                .map(|t| format!("\"{}\"", t.replace('"', "")))
                .collect();
            filter.push_str(&format!(" && doc_type in [{}]", quoted.join(",")));
        }
        let url = format!(
            "{}/v2/vectordb/entities/search",
            self.config.uri.trim_end_matches('/')
        );
        let resp = self
            .apply_auth(
                self.http
                    .post(&url)
                    .timeout(Duration::from_secs(3))
                    .json(&json!({
                        "collectionName": self.config.semantic_collection,
                        "data": [vector],
                        "limit": top_k.clamp(1, 50),
                        "filter": filter,
                        "outputFields": ["doc_id", "doc_type", "code", "model_id", "name"]
                    })),
            )
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("milvus semantic search failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "milvus semantic search status {}",
                resp.status()
            )));
        }
        let val: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::Internal(format!("milvus semantic parse failed: {}", e)))?;

        let arr = val
            .get("data")
            .and_then(|d| d.as_array())
            .cloned()
            .unwrap_or_default();

        let mut out = Vec::with_capacity(arr.len());
        for item in arr {
            out.push(SemanticHitRecord {
                doc_id: item.get("doc_id").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                doc_type: item.get("doc_type").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                code: item.get("code").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                model_id: item.get("model_id").and_then(|v| v.as_i64()).filter(|&v| v > 0),
                name: item.get("name").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                score: item
                    .get("distance")
                    .or_else(|| item.get("score"))
                    .and_then(|v| v.as_f64())
                    .unwrap_or(0.0),
                source: "MILVUS".to_string(),
            });
        }
        Ok(out)
    }
}
