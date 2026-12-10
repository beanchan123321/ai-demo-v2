pub mod auth_handlers;
pub mod import_export;
pub mod internal_org;
pub mod messages;
pub mod rbac;
pub mod settings;
pub mod tasks;
pub mod totp;

use admin_auth::AuthService;
use admin_infra::{InternalAuthConfig, RedisHelper};
use admin_log::LogSender;
use axum::Router;
use messages::MessageSender;
use serde::{Deserialize, Serialize};
use sqlx::PgPool;
use std::sync::Arc;

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SystemDomainConfig {
    #[serde(default = "default_captcha_ttl_secs")]
    pub captcha_ttl_secs: u64,
    #[serde(default = "default_max_login_failures")]
    pub max_login_failures: i32,
    #[serde(default = "default_lock_minutes")]
    pub lock_minutes: i64,
    #[serde(default = "default_password_history_limit")]
    pub password_history_limit: i64,
    #[serde(default = "default_totp_issuer")]
    pub totp_issuer: String,
    #[serde(default = "default_dormant_scan_enabled")]
    pub dormant_scan_enabled: bool,
    #[serde(default = "default_dormant_days")]
    pub dormant_days: i64,
    #[serde(default = "default_msg_channel_cap")]
    pub message_channel_capacity: usize,
    #[serde(default = "default_msg_batch_size")]
    pub message_batch_size: usize,
}

fn default_captcha_ttl_secs() -> u64 {
    300
}
fn default_max_login_failures() -> i32 {
    5
}
fn default_lock_minutes() -> i64 {
    15
}
fn default_password_history_limit() -> i64 {
    5
}
fn default_totp_issuer() -> String {
    "ai-demo-v2".to_string()
}
fn default_dormant_scan_enabled() -> bool {
    true
}
fn default_dormant_days() -> i64 {
    90
}
fn default_msg_channel_cap() -> usize {
    10_000
}
fn default_msg_batch_size() -> usize {
    200
}

impl Default for SystemDomainConfig {
    fn default() -> Self {
        Self {
            captcha_ttl_secs: default_captcha_ttl_secs(),
            max_login_failures: default_max_login_failures(),
            lock_minutes: default_lock_minutes(),
            password_history_limit: default_password_history_limit(),
            totp_issuer: default_totp_issuer(),
            dormant_scan_enabled: default_dormant_scan_enabled(),
            dormant_days: default_dormant_days(),
            message_channel_capacity: default_msg_channel_cap(),
            message_batch_size: default_msg_batch_size(),
        }
    }
}

#[derive(Clone)]
pub struct SystemState {
    pub config: SystemDomainConfig,
    pub internal_auth: InternalAuthConfig,
    pub pg: PgPool,
    pub redis: RedisHelper,
    pub auth: Arc<AuthService>,
    pub log_sender: LogSender,
    pub message_sender: MessageSender,
}

/// Builds complete Axum router for `/api/admin/**` and `/internal/org/**`.
pub fn admin_system_router(state: Arc<SystemState>) -> Router {
    Router::new()
        .merge(auth_handlers::routes(state.clone()))
        .merge(rbac::routes(state.clone()))
        .merge(totp::routes(state.clone()))
        .merge(settings::routes(state.clone()))
        .merge(messages::routes(state.clone()))
        .merge(import_export::routes(state.clone()))
        .merge(internal_org::routes(state))
}
