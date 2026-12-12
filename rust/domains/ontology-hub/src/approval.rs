//! 高危动作审批单服务（等价于 Java `ApprovalTicketService`）。
//! 使用 Redis `ont:action:approval:{ticketId}` 存储（默认 15 分钟 TTL，Redis 不可用时降级本地内存表），
//! 绑定规范化排序 JSON 的 SHA-256 摘要，审批通过后一次性消费并立即删除。

use admin_infra::RedisHelper;
use chrono::Utc;
use gateway_kernel::{bytes_to_lower_hex, constant_time_eq, GatewayError};
use redis::AsyncCommands;
use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};
use sha2::{Digest, Sha256};
use std::collections::{BTreeMap, HashMap};
use std::sync::RwLock;
use tracing::warn;
use uuid::Uuid;

const KEY_PREFIX: &str = "ont:action:approval:";

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ApprovalTicket {
    pub ticket_id: String,
    pub tenant_id: i64,
    pub action_code: String,
    pub requester_id: i64,
    pub params_hash: String,
    pub status: String,
    pub reason: Option<String>,
    pub approver_id: Option<i64>,
    pub approve_comment: Option<String>,
    pub created_at_ms: i64,
    pub expires_at_ms: i64,
}

pub struct ApprovalTicketService {
    redis: Option<RedisHelper>,
    ttl_seconds: u64,
    local_fallback: RwLock<HashMap<String, ApprovalTicket>>,
}

impl ApprovalTicketService {
    pub fn new(redis: Option<RedisHelper>, ttl_seconds: u64) -> Self {
        Self {
            redis,
            ttl_seconds: ttl_seconds.max(60),
            local_fallback: RwLock::new(HashMap::new()),
        }
    }

    /// 创建待审批工单并持久化到 Redis（或本地兜底表）。
    pub async fn create_ticket(
        &self,
        tenant_id: i64,
        action_code: &str,
        requester_id: i64,
        mapped_params: &Map<String, Value>,
        reason: Option<String>,
    ) -> Result<ApprovalTicket, GatewayError> {
        let now_ms = Utc::now().timestamp_millis();
        let ticket = ApprovalTicket {
            ticket_id: Uuid::new_v4().simple().to_string(),
            tenant_id,
            action_code: action_code.to_string(),
            requester_id,
            params_hash: hash_canonical_params(mapped_params),
            status: "PENDING".to_string(),
            reason,
            approver_id: None,
            approve_comment: None,
            created_at_ms: now_ms,
            expires_at_ms: now_ms + (self.ttl_seconds as i64) * 1000,
        };
        self.save_ticket(&ticket).await?;
        Ok(ticket)
    }

    /// 审批通过指定工单（校验租户一致与未过期）。
    pub async fn approve_ticket(
        &self,
        tenant_id: i64,
        ticket_id: &str,
        approver_id: i64,
        comment: Option<String>,
    ) -> Result<ApprovalTicket, GatewayError> {
        let mut ticket = self
            .load_ticket(ticket_id)
            .await?
            .ok_or_else(|| GatewayError::NotFound(format!("审批单不存在或已过期: {}", ticket_id)))?;
        if ticket.tenant_id != tenant_id {
            return Err(GatewayError::Forbidden("无权审批其他租户的工单".to_string()));
        }
        if Utc::now().timestamp_millis() > ticket.expires_at_ms {
            let _ = self.delete_ticket(ticket_id).await;
            return Err(GatewayError::BadRequest("审批单已过期".to_string()));
        }
        if ticket.status != "PENDING" {
            return Err(GatewayError::Conflict(format!(
                "审批单状态为 {}，禁止重复审批",
                ticket.status
            )));
        }
        ticket.status = "APPROVED".to_string();
        ticket.approver_id = Some(approver_id);
        ticket.approve_comment = comment;
        self.save_ticket(&ticket).await?;
        Ok(ticket)
    }

    /// 校验并一次性消费审批单：核对租户、动作编码、发起人、已审批状态与参数 SHA-256 摘要，通过后立即删除。
    pub async fn verify_and_consume(
        &self,
        tenant_id: i64,
        action_code: &str,
        requester_id: i64,
        ticket_id: &str,
        mapped_params: &Map<String, Value>,
    ) -> Result<bool, GatewayError> {
        let Some(ticket) = self.load_ticket(ticket_id).await? else {
            return Ok(false);
        };
        let now_ms = Utc::now().timestamp_millis();
        if now_ms > ticket.expires_at_ms {
            let _ = self.delete_ticket(ticket_id).await;
            return Ok(false);
        }
        let expected_hash = hash_canonical_params(mapped_params);
        let valid = ticket.tenant_id == tenant_id
            && ticket.action_code == action_code
            && ticket.requester_id == requester_id
            && ticket.status == "APPROVED"
            && constant_time_eq(ticket.params_hash.as_bytes(), expected_hash.as_bytes());
        if !valid {
            return Ok(false);
        }
        let _ = self.delete_ticket(ticket_id).await;
        Ok(true)
    }

    async fn save_ticket(&self, ticket: &ApprovalTicket) -> Result<(), GatewayError> {
        let json = serde_json::to_string(ticket)
            .map_err(|e| GatewayError::Internal(format!("serialize ticket failed: {}", e)))?;
        if let Some(r) = &self.redis {
            let key = format!("{}{}", KEY_PREFIX, ticket.ticket_id);
            let mut conn = r.manager.clone();
            let res: Result<(), _> = conn.set_ex(&key, &json, self.ttl_seconds).await;
            if res.is_ok() {
                return Ok(());
            }
            warn!(ticket_id = %ticket.ticket_id, "Redis 写入审批单失败，降级写入本地内存表");
        }
        if let Ok(mut map) = self.local_fallback.write() {
            map.insert(ticket.ticket_id.clone(), ticket.clone());
        }
        Ok(())
    }

    async fn load_ticket(&self, ticket_id: &str) -> Result<Option<ApprovalTicket>, GatewayError> {
        if let Some(r) = &self.redis {
            let key = format!("{}{}", KEY_PREFIX, ticket_id);
            let mut conn = r.manager.clone();
            match conn.get::<_, Option<String>>(&key).await {
                Ok(Some(raw)) => {
                    if let Ok(t) = serde_json::from_str::<ApprovalTicket>(&raw) {
                        return Ok(Some(t));
                    }
                }
                Ok(None) => {}
                Err(e) => {
                    warn!(ticket_id, error = %e, "Redis 读取审批单失败，尝试本地兜底表");
                }
            }
        }
        if let Ok(map) = self.local_fallback.read() {
            return Ok(map.get(ticket_id).cloned());
        }
        Ok(None)
    }

    async fn delete_ticket(&self, ticket_id: &str) -> Result<(), GatewayError> {
        if let Some(r) = &self.redis {
            let key = format!("{}{}", KEY_PREFIX, ticket_id);
            let mut conn = r.manager.clone();
            let _: Result<(), _> = conn.del(&key).await;
        }
        if let Ok(mut map) = self.local_fallback.write() {
            map.remove(ticket_id);
        }
        Ok(())
    }
}

/// 递归按键排序规范化 JSON，确保相同语义的参数映射产出完全一致的 SHA-256 摘要。
pub fn canonicalize_value(val: &Value) -> Value {
    match val {
        Value::Object(map) => {
            let sorted: BTreeMap<String, Value> = map
                .iter()
                .map(|(k, v)| (k.clone(), canonicalize_value(v)))
                .collect();
            let mut out = Map::new();
            for (k, v) in sorted {
                out.insert(k, v);
            }
            Value::Object(out)
        }
        Value::Array(arr) => Value::Array(arr.iter().map(canonicalize_value).collect()),
        other => other.clone(),
    }
}

pub fn hash_canonical_params(mapped_params: &Map<String, Value>) -> String {
    let canonical = canonicalize_value(&Value::Object(mapped_params.clone()));
    let bytes = serde_json::to_vec(&canonical).unwrap_or_default();
    let digest = Sha256::digest(&bytes);
    bytes_to_lower_hex(&digest)
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn canonical_hash_is_order_independent() {
        let m1: Map<String, Value> =
            serde_json::from_value(json!({"b": 2, "a": {"y": 1, "x": 0}})).unwrap();
        let m2: Map<String, Value> =
            serde_json::from_value(json!({"a": {"x": 0, "y": 1}, "b": 2})).unwrap();
        assert_eq!(hash_canonical_params(&m1), hash_canonical_params(&m2));
    }

    #[tokio::test]
    async fn approval_ticket_one_time_consume_lifecycle() {
        let svc = ApprovalTicketService::new(None, 900);
        let params: Map<String, Value> =
            serde_json::from_value(json!({"nodeId": "n-1", "reason": "oom"})).unwrap();

        let ticket = svc
            .create_ticket(1, "restart_node", 42, &params, Some("urgent".into()))
            .await
            .unwrap();
        assert_eq!(ticket.status, "PENDING");

        // 未审批时不可消费
        assert!(!svc
            .verify_and_consume(1, "restart_node", 42, &ticket.ticket_id, &params)
            .await
            .unwrap());

        // 审批通过
        let approved = svc
            .approve_ticket(1, &ticket.ticket_id, 99, Some("ok".into()))
            .await
            .unwrap();
        assert_eq!(approved.status, "APPROVED");

        // 重复审批已处理的工单应被拒绝（Conflict）
        let dup_err = svc
            .approve_ticket(1, &ticket.ticket_id, 99, Some("dup".into()))
            .await
            .unwrap_err();
        assert!(matches!(dup_err, GatewayError::Conflict(_)));

        // 参数被篡改时拒绝
        let tampered: Map<String, Value> =
            serde_json::from_value(json!({"nodeId": "n-2", "reason": "oom"})).unwrap();
        assert!(!svc
            .verify_and_consume(1, "restart_node", 42, &ticket.ticket_id, &tampered)
            .await
            .unwrap());

        // 原参数一次消费成功
        assert!(svc
            .verify_and_consume(1, "restart_node", 42, &ticket.ticket_id, &params)
            .await
            .unwrap());

        // 二次复用被拒绝
        assert!(!svc
            .verify_and_consume(1, "restart_node", 42, &ticket.ticket_id, &params)
            .await
            .unwrap());
    }
}
