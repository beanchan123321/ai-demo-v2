use async_trait::async_trait;
use chrono::Utc;
use crate::{AuditLogSink, GatewayAuditEvent};

/// HTTP sink forwarding gateway audit events directly to `admin-core` `/api/internal/log/ingest`.
pub struct HttpAuditLogSink {
    client: reqwest::Client,
    ingest_url: String,
    internal_token: String,
}

impl HttpAuditLogSink {
    pub fn new(
        client: reqwest::Client,
        ingest_url: impl Into<String>,
        internal_token: impl Into<String>,
    ) -> Self {
        Self {
            client,
            ingest_url: ingest_url.into(),
            internal_token: internal_token.into(),
        }
    }
}

#[async_trait]
impl AuditLogSink for HttpAuditLogSink {
    async fn publish(&self, topic: &str, event: &GatewayAuditEvent) -> Result<(), String> {
        let lower_topic = topic.trim().to_ascii_lowercase();
        let kind = if lower_topic.contains("operation") {
            "operation"
        } else if lower_topic.contains("security") || lower_topic.contains("alert") {
            "security"
        } else {
            "access"
        };
        let body = serde_json::json!({
            "events": [
                {
                    "kind": kind,
                    "topic": topic,
                    "payload": {
                        "messageId": event.message_id,
                        "userId": event.user_id,
                        "username": event.username,
                        "accessUri": event.access_uri,
                        "httpMethod": event.http_method,
                        "requiredPerm": event.required_perm,
                        "ip": event.ip,
                        "userAgent": event.user_agent,
                        "statusCode": event.status_code,
                        "executionTime": event.execution_time,
                        "success": event.success,
                        "logType": event.log_type,
                        "serviceName": event.service_name,
                        "requestId": event.request_id,
                        "queryString": event.query_string,
                        "errorMessage": event.error_message,
                        "createTime": Utc::now().to_rfc3339(),
                    }
                }
            ]
        });

        let mut req = self
            .client
            .post(&self.ingest_url)
            .header("X-Gateway-Verified", "1")
            .json(&body);

        if !self.internal_token.is_empty() {
            req = req.header("X-Internal-Token", &self.internal_token);
        }

        let resp = req
            .send()
            .await
            .map_err(|e| format!("http audit ingest request failed: {}", e))?;

        if !resp.status().is_success() {
            return Err(format!("http audit ingest returned status {}", resp.status()));
        }
        Ok(())
    }
}
