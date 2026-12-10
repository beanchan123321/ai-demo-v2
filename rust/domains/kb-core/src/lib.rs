#![recursion_limit = "256"]

//! `kb-core` 企业知识库核心业务域模块（全量 13 组控制器 + 双通道异步入库 Worker + 安全清洗与多格式解析）。
//!
//! 严格对齐 Java `api/kb-service`（`main` 分支 V1–V19 表结构）：
//! - `acl`：网关注入的 HMAC 身份验签、双层组织/角色可见性过滤与权限桶哈希（`perm_bucket_hash`）；
//! - `cleaning`：6 步文档清洗与安全防护链（魔数校验、去噪、PII 脱敏、Prompt 注入过滤、密度与质量筛选）；
//! - `parser`：多格式文档解析路由（Markdown/TXT、`calamine` 电子表格、`zip+quick-xml` DOCX/PPTX、外部/兜底 PDF）；
//! - `clients`：AI Gateway（Embedding / Rerank / Chat）、Elasticsearch 与 Milvus REST 客户端（读写与优雅降级）；
//! - `worker`：快慢双通道后台异步 Worker（`FAST_INDEX` 索引双写 + `SLOW_SEMANTIC` Wiki 自动合成与锁定草稿保护）；
//! - `base_handlers` / `document_handlers` / `retrieval` / `retrieval_advanced` / `chat_handlers` / `internal_handlers`；
//! - `wiki_handlers` / `eval_handlers` / `insights_handlers` / `governance_handlers`。

pub mod acl;
pub mod base_handlers;
pub mod chat_handlers;
pub mod cleaning;
pub mod clients;
pub mod document_handlers;
pub mod eval_handlers;
pub mod governance_handlers;
pub mod graph;
pub mod insights_handlers;
pub mod internal_handlers;
pub mod parser;
pub mod retrieval;
pub mod retrieval_advanced;
pub mod wiki_handlers;
pub mod worker;

use admin_infra::{InternalAuthConfig, RedisHelper};
use axum::Router;
use clients::{AiGatewayClient, EsClient, MilvusClient};
use graph::{Neo4jClient, Neo4jClientConfig};
use moka::future::Cache;
use serde::{Deserialize, Serialize};
use sqlx::MySqlPool;
use std::sync::Arc;
use std::time::Duration;

/// AI 网关调用配置（逻辑模型别名与超时）。
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AiGatewayClientConfig {
    #[serde(default = "default_ai_gateway_url")]
    pub base_url: String,
    #[serde(default = "default_embed_logic_code")]
    pub embed_logic_code: String,
    #[serde(default = "default_rerank_logic_code")]
    pub rerank_logic_code: String,
    #[serde(default = "default_chat_fast_logic_code")]
    pub chat_fast_logic_code: String,
    #[serde(default = "default_chat_strong_logic_code")]
    pub chat_strong_logic_code: String,
    #[serde(default = "default_intent_fast_logic_code")]
    pub intent_fast_logic_code: String,
    #[serde(default = "default_ai_timeout_secs")]
    pub timeout_secs: u64,
}

fn default_ai_gateway_url() -> String {
    "http://127.0.0.1:8093".to_string()
}
fn default_embed_logic_code() -> String {
    "embed-default".to_string()
}
fn default_rerank_logic_code() -> String {
    "rerank-default".to_string()
}
fn default_chat_fast_logic_code() -> String {
    "chat-fast".to_string()
}
fn default_chat_strong_logic_code() -> String {
    "chat-strong".to_string()
}
fn default_intent_fast_logic_code() -> String {
    "intent-fast".to_string()
}
fn default_ai_timeout_secs() -> u64 {
    60
}

impl Default for AiGatewayClientConfig {
    fn default() -> Self {
        Self {
            base_url: default_ai_gateway_url(),
            embed_logic_code: default_embed_logic_code(),
            rerank_logic_code: default_rerank_logic_code(),
            chat_fast_logic_code: default_chat_fast_logic_code(),
            chat_strong_logic_code: default_chat_strong_logic_code(),
            intent_fast_logic_code: default_intent_fast_logic_code(),
            timeout_secs: default_ai_timeout_secs(),
        }
    }
}

/// Elasticsearch 全文检索引擎配置。
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EsClientConfig {
    #[serde(default = "default_true")]
    pub enabled: bool,
    #[serde(default = "default_es_url")]
    pub base_url: String,
    #[serde(default)]
    pub username: String,
    #[serde(default)]
    pub password: String,
    #[serde(default = "default_es_chunk_index")]
    pub chunk_index: String,
    #[serde(default = "default_es_wiki_index")]
    pub wiki_index: String,
    #[serde(default = "default_es_semantic_index")]
    pub semantic_index: String,
}

fn default_true() -> bool {
    true
}
fn default_es_url() -> String {
    "http://127.0.0.1:9200".to_string()
}
fn default_es_chunk_index() -> String {
    "kb_chunk_idx".to_string()
}
fn default_es_wiki_index() -> String {
    "kb_wiki_idx".to_string()
}
fn default_es_semantic_index() -> String {
    "sem_meta_idx".to_string()
}

impl Default for EsClientConfig {
    fn default() -> Self {
        Self {
            enabled: true,
            base_url: default_es_url(),
            username: String::new(),
            password: String::new(),
            chunk_index: default_es_chunk_index(),
            wiki_index: default_es_wiki_index(),
            semantic_index: default_es_semantic_index(),
        }
    }
}

/// Milvus 向量检索引擎配置（REST v2 API）。
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MilvusClientConfig {
    #[serde(default = "default_true")]
    pub enabled: bool,
    #[serde(default = "default_milvus_uri")]
    pub uri: String,
    #[serde(default)]
    pub token: String,
    #[serde(default = "default_milvus_collection")]
    pub collection: String,
    #[serde(default = "default_milvus_semantic_collection")]
    pub semantic_collection: String,
    #[serde(default = "default_embed_dim")]
    pub dimension: usize,
}

fn default_milvus_uri() -> String {
    "http://127.0.0.1:19530".to_string()
}
fn default_milvus_collection() -> String {
    "kb_chunk_vec".to_string()
}
fn default_milvus_semantic_collection() -> String {
    "sem_meta_vec".to_string()
}
fn default_embed_dim() -> usize {
    1024
}

impl Default for MilvusClientConfig {
    fn default() -> Self {
        Self {
            enabled: true,
            uri: default_milvus_uri(),
            token: String::new(),
            collection: default_milvus_collection(),
            semantic_collection: default_milvus_semantic_collection(),
            dimension: default_embed_dim(),
        }
    }
}

/// RAG 检索与切片策略配置。
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RetrievalConfig {
    #[serde(default = "default_rrf_k")]
    pub rrf_k: f64,
    #[serde(default = "default_top_k")]
    pub vector_top_k: usize,
    #[serde(default = "default_top_k")]
    pub bm25_top_k: usize,
    #[serde(default = "default_final_top_k")]
    pub final_top_k: usize,
    #[serde(default = "default_chunk_size")]
    pub chunk_size: usize,
    #[serde(default = "default_chunk_overlap")]
    pub chunk_overlap: usize,
    #[serde(default = "default_window_expand_size")]
    pub window_expand_size: usize,
    #[serde(default = "default_tier_timeout_ms")]
    pub tier_timeout_ms: u64,
    #[serde(default = "default_rerank_timeout_ms")]
    pub rerank_timeout_ms: u64,
}

fn default_rrf_k() -> f64 {
    60.0
}
fn default_top_k() -> usize {
    10
}
fn default_final_top_k() -> usize {
    5
}
fn default_chunk_size() -> usize {
    300
}
fn default_chunk_overlap() -> usize {
    40
}
fn default_window_expand_size() -> usize {
    300
}
fn default_tier_timeout_ms() -> u64 {
    3000
}
fn default_rerank_timeout_ms() -> u64 {
    5000
}

impl Default for RetrievalConfig {
    fn default() -> Self {
        Self {
            rrf_k: default_rrf_k(),
            vector_top_k: default_top_k(),
            bm25_top_k: default_top_k(),
            final_top_k: default_final_top_k(),
            chunk_size: default_chunk_size(),
            chunk_overlap: default_chunk_overlap(),
            window_expand_size: default_window_expand_size(),
            tier_timeout_ms: default_tier_timeout_ms(),
            rerank_timeout_ms: default_rerank_timeout_ms(),
        }
    }
}

/// 知识库域级配置。
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct KbDomainConfig {
    #[serde(default = "default_tenant_id")]
    pub default_tenant_id: i64,
    #[serde(default = "default_admin_core_url")]
    pub admin_core_url: String,
    #[serde(default = "default_upload_dir")]
    pub upload_dir: String,
    #[serde(default)]
    pub external_parser_url: Option<String>,
    #[serde(default = "default_true")]
    pub worker_enabled: bool,
    #[serde(default)]
    pub ai_gateway: AiGatewayClientConfig,
    #[serde(default)]
    pub es: EsClientConfig,
    #[serde(default)]
    pub milvus: MilvusClientConfig,
    #[serde(default)]
    pub neo4j: Neo4jClientConfig,
    #[serde(default)]
    pub retrieval: RetrievalConfig,
}

fn default_tenant_id() -> i64 {
    1
}
fn default_admin_core_url() -> String {
    "http://127.0.0.1:8082".to_string()
}
fn default_upload_dir() -> String {
    "/tmp/kb-uploads".to_string()
}

impl Default for KbDomainConfig {
    fn default() -> Self {
        Self {
            default_tenant_id: default_tenant_id(),
            admin_core_url: default_admin_core_url(),
            upload_dir: default_upload_dir(),
            external_parser_url: None,
            worker_enabled: true,
            ai_gateway: AiGatewayClientConfig::default(),
            es: EsClientConfig::default(),
            milvus: MilvusClientConfig::default(),
            neo4j: Neo4jClientConfig::default(),
            retrieval: RetrievalConfig::default(),
        }
    }
}

/// 知识库服务共享运行时状态。
/// 同义词缓存类型别名（Key: `(tenant_id, kb_id)`）。
pub type SynonymCache = Cache<(i64, i64), Arc<Vec<(String, Vec<String>)>>>;

#[derive(Clone)]
pub struct KbState {
    pub config: KbDomainConfig,
    pub internal_auth: InternalAuthConfig,
    pub db: MySqlPool,
    pub redis: RedisHelper,
    pub http: reqwest::Client,
    pub ai_gateway: AiGatewayClient,
    pub es: EsClient,
    pub milvus: MilvusClient,
    pub neo4j: Neo4jClient,
    pub synonym_cache: SynonymCache,
}

impl KbState {
    pub fn new(
        config: KbDomainConfig,
        internal_auth: InternalAuthConfig,
        db: MySqlPool,
        redis: RedisHelper,
    ) -> Self {
        let http = reqwest::Client::builder()
            .timeout(Duration::from_secs(config.ai_gateway.timeout_secs.max(10)))
            .build()
            .unwrap_or_else(|_| reqwest::Client::new());

        let ai_gateway = AiGatewayClient::new(
            config.ai_gateway.clone(),
            internal_auth.internal_token.clone(),
            http.clone(),
        );
        let es = EsClient::new(config.es.clone(), http.clone());
        let milvus = MilvusClient::new(config.milvus.clone(), http.clone());
        let neo4j = Neo4jClient::new(config.neo4j.clone(), http.clone());
        let synonym_cache = Cache::builder()
            .max_capacity(256)
            .time_to_live(Duration::from_secs(60))
            .build();

        Self {
            config,
            internal_auth,
            db,
            redis,
            http,
            ai_gateway,
            es,
            milvus,
            neo4j,
            synonym_cache,
        }
    }
}

/// 装配知识库全量路由（Phase 1 + Phase 2，覆盖全部 13 个 Java 控制器）。
pub fn kb_router(state: Arc<KbState>) -> Router {
    Router::new()
        .merge(base_handlers::routes(state.clone()))
        .merge(document_handlers::routes(state.clone()))
        .merge(retrieval::routes(state.clone()))
        .merge(chat_handlers::routes(state.clone()))
        .merge(internal_handlers::routes(state.clone()))
        .merge(wiki_handlers::routes(state.clone()))
        .merge(eval_handlers::routes(state.clone()))
        .merge(insights_handlers::routes(state.clone()))
        .merge(governance_handlers::routes(state))
}
