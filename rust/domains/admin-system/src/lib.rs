//! `admin-system` 系统管理与 RBAC 业务域模块
//!
//! 合并原 Java `api/admin-api` 的 16 个控制器至 `admin-core` 进程内：
//! - `auth_handlers`：验证码、密码/TOTP 登录、登出、新人引导、个人中心与密码历史校验；
//! - `rbac`：用户、角色、角色组、菜单、权限、部门（`sys_dept`）全量 CRUD 与事务级关联维护；
//! - `totp`：RFC 6238 双因素认证绑定/启用/关闭，密钥经 SM4-CBC+HMAC-SM3 加密落库；
//! - `settings`：系统配置（含 Logo 上传）、微应用注册中心、用户皮肤偏好、首页总览；
//! - `messages`：站内消息查询管理与进程内异步批量落库通道；
//! - `import_export`：用户与部门 Excel 模板下载、批量导入与用户导出（均在阻塞线程池执行）；
//! - `internal_org`：内部组织行级可见部门范围（`/internal/org/user-scope`）；
//! - `tasks`：休眠账号定时巡检禁用任务（Redis 分布式互斥锁）。

pub mod auth_handlers;
pub mod import_export;
pub mod internal_org;
pub mod messages;
pub mod rbac;
pub mod settings;
pub mod tasks;
pub mod totp;

use admin_auth::AuthService;
use admin_infra::{InternalAuthConfig, RedisHelper, VerifiedCaller};
use admin_log::{new_message_id, LogSender, UserOperationRecord};
use axum::Router;
use chrono::Utc;
use gateway_kernel::GatewayError;
use messages::MessageSender;
use rand::Rng;
use serde::{Deserialize, Serialize};
use sqlx::MySqlPool;
use std::sync::Arc;

/// 系统管理域配置。
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SystemDomainConfig {
    #[serde(default = "default_true")]
    pub captcha_enabled: bool,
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
    #[serde(default = "default_sm4_key_hex")]
    pub sm4_key_hex: String,
    #[serde(default = "default_dormant_scan_enabled")]
    pub dormant_scan_enabled: bool,
    #[serde(default = "default_dormant_days")]
    pub dormant_days: i64,
    #[serde(default = "default_msg_channel_cap")]
    pub message_channel_capacity: usize,
    #[serde(default = "default_msg_batch_size")]
    pub message_batch_size: usize,
}

fn default_true() -> bool {
    true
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
fn default_sm4_key_hex() -> String {
    "0123456789abcdeffedcba9876543210".to_string()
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
            captcha_enabled: true,
            captcha_ttl_secs: default_captcha_ttl_secs(),
            max_login_failures: default_max_login_failures(),
            lock_minutes: default_lock_minutes(),
            password_history_limit: default_password_history_limit(),
            totp_issuer: default_totp_issuer(),
            sm4_key_hex: default_sm4_key_hex(),
            dormant_scan_enabled: default_dormant_scan_enabled(),
            dormant_days: default_dormant_days(),
            message_channel_capacity: default_msg_channel_cap(),
            message_batch_size: default_msg_batch_size(),
        }
    }
}

/// 系统管理域共享运行时状态。
#[derive(Clone)]
pub struct SystemState {
    pub config: SystemDomainConfig,
    pub internal_auth: InternalAuthConfig,
    pub db: MySqlPool,
    pub redis: RedisHelper,
    pub auth: Arc<AuthService>,
    pub log_sender: LogSender,
    pub message_sender: MessageSender,
}

impl SystemState {
    /// 统一发送操作审计日志（对齐 Java `@OperationLog` 切面），非阻塞写入进程内异步通道。
    #[allow(clippy::too_many_arguments)]
    pub fn record_operation(
        &self,
        caller: &VerifiedCaller,
        module: &str,
        operation: &str,
        description: &str,
        http_method: &str,
        request_uri: &str,
        resource_type: Option<&str>,
        resource_id: Option<String>,
        risk_level: &str,
    ) {
        self.log_sender.try_send_operation(UserOperationRecord {
            message_id: new_message_id(),
            module: module.to_string(),
            operation: operation.to_string(),
            description: Some(description.to_string()),
            http_method: Some(http_method.to_string()),
            request_uri: Some(request_uri.to_string()),
            request_params: None,
            execution_time: 0,
            status: true,
            error_msg: None,
            operator_id: caller.user_id.parse().ok(),
            operator_name: Some(caller.username.clone()),
            ip: None,
            request_id: None,
            is_audit: risk_level != "LOW",
            risk_level: risk_level.to_string(),
            resource_type: resource_type.map(str::to_string),
            resource_id,
            before_value: None,
            after_value: None,
            trace_id: None,
            create_time: Utc::now(),
        });
    }
}

/// 在 Tokio 阻塞线程池中执行 BCrypt 哈希，避免 CPU 密集运算阻塞异步工作线程。
pub async fn hash_password_async(raw_password: String) -> Result<String, GatewayError> {
    tokio::task::spawn_blocking(move || bcrypt::hash(&raw_password, 10))
        .await
        .map_err(|e| GatewayError::Internal(format!("bcrypt task join failed: {}", e)))?
        .map_err(|e| GatewayError::Internal(format!("password hash failed: {}", e)))
}

/// 在 Tokio 阻塞线程池中执行 BCrypt 校验，避免阻塞异步工作线程。
pub async fn verify_password_async(raw_password: String, hash: String) -> bool {
    tokio::task::spawn_blocking(move || bcrypt::verify(&raw_password, &hash).unwrap_or(false))
        .await
        .unwrap_or(false)
}

/// 生成满足等保复杂度要求的随机临时密码（含大写、小写、数字与特殊字符，长度至少 12 位）。
pub fn generate_random_password(len: usize) -> String {
    const UPPER: &[u8] = b"ABCDEFGHJKLMNPQRSTUVWXYZ";
    const LOWER: &[u8] = b"abcdefghjkmnpqrstuvwxyz";
    const DIGIT: &[u8] = b"23456789";
    const SPECIAL: &[u8] = b"@#$%&*!?";
    const ALL: &[u8] = b"ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789@#$%&*!?";

    let target_len = len.max(12);
    let mut rng = rand::thread_rng();
    let mut chars = Vec::with_capacity(target_len);
    chars.push(UPPER[rng.gen_range(0..UPPER.len())] as char);
    chars.push(LOWER[rng.gen_range(0..LOWER.len())] as char);
    chars.push(DIGIT[rng.gen_range(0..DIGIT.len())] as char);
    chars.push(SPECIAL[rng.gen_range(0..SPECIAL.len())] as char);
    while chars.len() < target_len {
        chars.push(ALL[rng.gen_range(0..ALL.len())] as char);
    }
    // Fisher-Yates 洗牌避免固定字符位置模式
    for i in (1..chars.len()).rev() {
        let j = rng.gen_range(0..=i);
        chars.swap(i, j);
    }
    chars.into_iter().collect()
}

/// 装配 `/api/admin/**`、`/api/overview` 与 `/internal/org/**` 全量路由。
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

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn random_password_meets_complexity_requirements() {
        let pwd = generate_random_password(12);
        assert_eq!(pwd.len(), 12);
        assert!(pwd.chars().any(|c| c.is_ascii_uppercase()));
        assert!(pwd.chars().any(|c| c.is_ascii_lowercase()));
        assert!(pwd.chars().any(|c| c.is_ascii_digit()));
        assert!(pwd.chars().any(|c| "@#$%&*!?".contains(c)));
        assert_ne!(pwd, generate_random_password(12));
    }

    #[tokio::test]
    async fn async_bcrypt_hash_and_verify_roundtrip() {
        let hash = hash_password_async("StrongP@ss2026".to_string())
            .await
            .expect("hash");
        assert!(verify_password_async("StrongP@ss2026".to_string(), hash.clone()).await);
        assert!(!verify_password_async("WrongP@ss".to_string(), hash).await);
    }
}
