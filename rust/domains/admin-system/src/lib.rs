pub mod auth_handlers;
pub mod internal_org;
pub mod rbac;
pub mod totp;

use admin_auth::AuthService;
use admin_infra::{InternalAuthConfig, RedisHelper};
use admin_log::LogSender;
use axum::Router;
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

impl Default for SystemDomainConfig {
    fn default() -> Self {
        Self {
            captcha_ttl_secs: default_captcha_ttl_secs(),
            max_login_failures: default_max_login_failures(),
            lock_minutes: default_lock_minutes(),
            password_history_limit: default_password_history_limit(),
            totp_issuer: default_totp_issuer(),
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
}

/// Builds Axum router for `/api/admin/**` (RBAC core, auth, captcha, TOTP) and `/internal/org/**`.
pub fn admin_system_router(state: Arc<SystemState>) -> Router {
    Router::new()
        .merge(auth_handlers::routes(state.clone()))
        .merge(rbac::routes(state.clone()))
        .merge(totp::routes(state.clone()))
        .merge(internal_org::routes(state))
}
