//! `data-warehouse` 领域配置（完整对齐 Java `application.yaml` 的 `warehouse.*` 配置项，
//! 并扩展 Debezium + Redpanda + Doris Routine Load / Stream Load 与实体对齐引擎配置）。

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DataWarehouseDomainConfig {
    /// SM4/CBC 数据源凭据加密密钥（32 位 hex / 16 字节 Base64 / 16 字符原文）
    #[serde(default)]
    pub secret_key: String,
    /// JWT 验签密钥（用于校验 BI_DATASET_CONTEXT 上下文令牌，缺省时回退读取 JWT_SECRET 环境变量）
    #[serde(default)]
    pub jwt_secret: String,
    #[serde(default = "default_bi_url")]
    pub bi_base_url: String,
    #[serde(default = "default_monitor_url")]
    pub monitor_base_url: String,
    #[serde(default = "default_admin_url")]
    pub admin_base_url: String,
    #[serde(default = "default_ai_gateway_url")]
    pub ai_gateway_base_url: String,
    #[serde(default = "default_ontology_url")]
    pub ontology_base_url: String,
    #[serde(default = "default_true")]
    pub cdc_control_enabled: bool,
    #[serde(default = "default_true")]
    pub materialized_refresh_enabled: bool,
    #[serde(default)]
    pub doris: DorisConfig,
    #[serde(default)]
    pub seatunnel: SeaTunnelConfig,
    #[serde(default)]
    pub cdc_engine: CdcEngineConfig,
    #[serde(default)]
    pub entity: EntityGraphConfig,
    #[serde(default = "default_chart_result_count")]
    pub chart_default_result_count: i32,
    #[serde(default = "default_chart_max_result_count")]
    pub chart_max_result_count: i32,
    #[serde(default = "default_api_timeout_secs")]
    pub api_timeout_seconds: u64,
    #[serde(default = "default_query_timeout_secs")]
    pub query_timeout_seconds: u64,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EntityGraphConfig {
    /// 单字段内联 CASE 别名上限（默认 2000，超过跳过改写并在响应 warnings 中标明）
    #[serde(default = "default_max_inline_aliases")]
    pub max_inline_aliases: usize,
    /// 数据集映射快照本地缓存 TTL（秒，默认 60）
    #[serde(default = "default_entity_cache_ttl_secs")]
    pub cache_ttl_seconds: u64,
    /// 扫描单字段最多拉取原始值条数（默认 5000）
    #[serde(default = "default_entity_scan_limit")]
    pub scan_limit: i32,
}

impl Default for EntityGraphConfig {
    fn default() -> Self {
        Self {
            max_inline_aliases: default_max_inline_aliases(),
            cache_ttl_seconds: default_entity_cache_ttl_secs(),
            scan_limit: default_entity_scan_limit(),
        }
    }
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DorisConfig {
    #[serde(default)]
    pub url: String,
    #[serde(default = "default_doris_fe_http")]
    pub fe_http_url: String,
    #[serde(default = "default_doris_user")]
    pub username: String,
    #[serde(default)]
    pub password: String,
    #[serde(default = "default_doris_db")]
    pub database: String,
    #[serde(default = "default_doris_max_pool")]
    pub max_pool_size: u32,
    #[serde(default = "default_query_timeout_secs")]
    pub query_timeout_seconds: u64,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SeaTunnelConfig {
    #[serde(default = "default_seatunnel_url")]
    pub rest_url: String,
    #[serde(default = "default_api_timeout_secs")]
    pub timeout_seconds: u64,
}

/// Debezium + Redpanda + Doris Routine Load (CDC) 与直连 Stream Load (Full/Incremental) 配置
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CdcEngineConfig {
    /// Debezium Connect REST API 地址
    #[serde(default = "default_debezium_url")]
    pub debezium_connect_url: String,
    /// Redpanda / Kafka Broker 地址（供 Debezium 与 Doris Routine Load 共用）
    #[serde(default = "default_kafka_brokers")]
    pub kafka_bootstrap_servers: String,
    /// Debezium Topic 前缀
    #[serde(default = "default_topic_prefix")]
    pub topic_prefix: String,
    /// 后台状态巡检间隔（秒）
    #[serde(default = "default_poll_interval_secs")]
    pub poll_interval_seconds: u64,
    /// Stream Load 单批写入行数
    #[serde(default = "default_batch_chunk_size")]
    pub batch_chunk_size: usize,
    /// 是否开启后台巡检与定时批同步调度
    #[serde(default = "default_true")]
    pub scheduler_enabled: bool,
}

impl Default for DorisConfig {
    fn default() -> Self {
        Self {
            url: String::new(),
            fe_http_url: default_doris_fe_http(),
            username: default_doris_user(),
            password: String::new(),
            database: default_doris_db(),
            max_pool_size: default_doris_max_pool(),
            query_timeout_seconds: default_query_timeout_secs(),
        }
    }
}

impl Default for SeaTunnelConfig {
    fn default() -> Self {
        Self {
            rest_url: default_seatunnel_url(),
            timeout_seconds: default_api_timeout_secs(),
        }
    }
}

impl Default for CdcEngineConfig {
    fn default() -> Self {
        Self {
            debezium_connect_url: default_debezium_url(),
            kafka_bootstrap_servers: default_kafka_brokers(),
            topic_prefix: default_topic_prefix(),
            poll_interval_seconds: default_poll_interval_secs(),
            batch_chunk_size: default_batch_chunk_size(),
            scheduler_enabled: true,
        }
    }
}

impl Default for DataWarehouseDomainConfig {
    fn default() -> Self {
        Self {
            secret_key: String::new(),
            jwt_secret: String::new(),
            bi_base_url: default_bi_url(),
            monitor_base_url: default_monitor_url(),
            admin_base_url: default_admin_url(),
            ai_gateway_base_url: default_ai_gateway_url(),
            ontology_base_url: default_ontology_url(),
            cdc_control_enabled: true,
            materialized_refresh_enabled: true,
            doris: DorisConfig::default(),
            seatunnel: SeaTunnelConfig::default(),
            cdc_engine: CdcEngineConfig::default(),
            entity: EntityGraphConfig::default(),
            chart_default_result_count: default_chart_result_count(),
            chart_max_result_count: default_chart_max_result_count(),
            api_timeout_seconds: default_api_timeout_secs(),
            query_timeout_seconds: default_query_timeout_secs(),
        }
    }
}

fn default_true() -> bool {
    true
}
fn default_bi_url() -> String {
    "http://127.0.0.1:9086".to_string()
}
fn default_monitor_url() -> String {
    "http://127.0.0.1:8091".to_string()
}
fn default_admin_url() -> String {
    "http://127.0.0.1:8081".to_string()
}
fn default_ai_gateway_url() -> String {
    "http://127.0.0.1:8084".to_string()
}
fn default_ontology_url() -> String {
    "http://127.0.0.1:8084".to_string()
}
fn default_doris_fe_http() -> String {
    "http://127.0.0.1:8030".to_string()
}
fn default_doris_user() -> String {
    "root".to_string()
}
fn default_doris_db() -> String {
    "datahub".to_string()
}
fn default_doris_max_pool() -> u32 {
    20
}
fn default_seatunnel_url() -> String {
    "http://127.0.0.1:5801".to_string()
}
fn default_debezium_url() -> String {
    "http://127.0.0.1:8083".to_string()
}
fn default_kafka_brokers() -> String {
    "127.0.0.1:9092".to_string()
}
fn default_topic_prefix() -> String {
    "dw_cdc".to_string()
}
fn default_poll_interval_secs() -> u64 {
    30
}
fn default_batch_chunk_size() -> usize {
    2000
}
fn default_chart_result_count() -> i32 {
    1000
}
fn default_chart_max_result_count() -> i32 {
    10_000
}
fn default_api_timeout_secs() -> u64 {
    30
}
fn default_query_timeout_secs() -> u64 {
    30
}
fn default_max_inline_aliases() -> usize {
    2000
}
fn default_entity_cache_ttl_secs() -> u64 {
    60
}
fn default_entity_scan_limit() -> i32 {
    5000
}
