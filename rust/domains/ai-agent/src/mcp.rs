//! MCP 服务器配置管理、AES-256-GCM 凭证加密、JSON-RPC `tools/list` 同步与 `tools/call` 调用
//! （完整对齐 Java `McpSyncService`）。

use crate::models::{AiMcpServer, AiToolRegistry, McpQueryReq, McpServerSaveReq, McpServerVO};
use admin_infra::next_snowflake_id;
use base64::engine::general_purpose::STANDARD as B64;
use base64::Engine;
use gateway_kernel::GatewayError;
use ontology_hub::auth::TenantCtx;
use reqwest::Client;
use ring::aead::{Aad, LessSafeKey, Nonce, UnboundKey, AES_256_GCM};
use ring::rand::{SecureRandom, SystemRandom};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use sqlx::MySqlPool;
use std::collections::HashMap;
use std::time::Duration;

#[derive(Clone)]
pub struct McpSyncService {
    db: MySqlPool,
    http: Client,
    secret_key: [u8; 32],
}

impl McpSyncService {
    pub fn new(db: MySqlPool, internal_token: &str, timeout_secs: u64) -> Result<Self, GatewayError> {
        let http = Client::builder()
            .connect_timeout(Duration::from_secs(5))
            .timeout(Duration::from_secs(timeout_secs.max(5)))
            .build()
            .map_err(|e| GatewayError::Internal(format!("MCP HTTP 客户端初始化失败: {}", e)))?;
        let mut hasher = Sha256::new();
        hasher.update(internal_token.as_bytes());
        let digest = hasher.finalize();
        let mut secret_key = [0u8; 32];
        secret_key.copy_from_slice(&digest);
        Ok(Self {
            db,
            http,
            secret_key,
        })
    }

    pub fn encrypt_auth_config(&self, plaintext: &str) -> Result<String, GatewayError> {
        encrypt_aes256_gcm(&self.secret_key, plaintext)
    }

    pub fn decrypt_auth_config(&self, ciphertext: &str) -> Result<String, GatewayError> {
        decrypt_aes256_gcm(&self.secret_key, ciphertext)
    }

    pub async fn list_servers(
        &self,
        ctx: &TenantCtx,
        req: McpQueryReq,
    ) -> Result<Vec<McpServerVO>, GatewayError> {
        let rows: Vec<AiMcpServer> = sqlx::query_as(
            "SELECT id, tenant_id, code, name, endpoint_url, transport, auth_config_enc, enabled, \
             last_synced_at, created_at, updated_at \
             FROM ai_mcp_server WHERE tenant_id = ? ORDER BY id DESC",
        )
        .bind(ctx.tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询 MCP 服务器列表失败: {}", e)))?;
        let kw = req
            .keyword
            .as_deref()
            .map(|s| s.trim().to_ascii_lowercase())
            .filter(|s| !s.is_empty());
        Ok(rows
            .into_iter()
            .filter(|r| match &kw {
                Some(k) => {
                    r.code.to_ascii_lowercase().contains(k)
                        || r.name.to_ascii_lowercase().contains(k)
                        || r.endpoint_url.to_ascii_lowercase().contains(k)
                }
                None => true,
            })
            .map(McpServerVO::from)
            .collect())
    }

    pub async fn save_server(
        &self,
        ctx: &TenantCtx,
        req: McpServerSaveReq,
    ) -> Result<McpServerVO, GatewayError> {
        let code = req.code.trim();
        let name = req.name.trim();
        let endpoint_url = req.endpoint_url.trim();
        if code.is_empty() || name.is_empty() || endpoint_url.is_empty() {
            return Err(GatewayError::BadRequest(
                "MCP 服务器的 code、name、endpointUrl 均不能为空".to_string(),
            ));
        }
        if !endpoint_url.starts_with("http://") && !endpoint_url.starts_with("https://") {
            return Err(GatewayError::BadRequest(
                "endpointUrl 必须以 http:// 或 https:// 开头".to_string(),
            ));
        }
        let transport = req
            .transport
            .as_deref()
            .map(|s| s.trim().to_ascii_uppercase())
            .filter(|s| s == "SSE" || s == "STREAMABLE_HTTP")
            .unwrap_or_else(|| "STREAMABLE_HTTP".to_string());
        let enabled: i8 = if req.enabled.unwrap_or(true) { 1 } else { 0 };

        let encrypted_auth = match req.auth_header_json.as_deref().map(str::trim) {
            Some(raw) if !raw.is_empty() => {
                let parsed: Value = serde_json::from_str(raw).map_err(|_| {
                    GatewayError::BadRequest("authHeaderJson 必须是合法 JSON 对象".to_string())
                })?;
                if !parsed.is_object() {
                    return Err(GatewayError::BadRequest(
                        "authHeaderJson 必须是 JSON 对象".to_string(),
                    ));
                }
                Some(self.encrypt_auth_config(raw)?)
            }
            _ => None,
        };

        let id = if let Some(existing_id) = req.id {
            if let Some(ref enc) = encrypted_auth {
                sqlx::query(
                    "UPDATE ai_mcp_server SET code = ?, name = ?, endpoint_url = ?, transport = ?, \
                     auth_config_enc = ?, enabled = ?, updated_at = NOW() \
                     WHERE id = ? AND tenant_id = ?",
                )
                .bind(code)
                .bind(name)
                .bind(endpoint_url)
                .bind(&transport)
                .bind(enc)
                .bind(enabled)
                .bind(existing_id)
                .bind(ctx.tenant_id)
                .execute(&self.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("更新 MCP 服务器失败: {}", e)))?;
            } else {
                sqlx::query(
                    "UPDATE ai_mcp_server SET code = ?, name = ?, endpoint_url = ?, transport = ?, \
                     enabled = ?, updated_at = NOW() WHERE id = ? AND tenant_id = ?",
                )
                .bind(code)
                .bind(name)
                .bind(endpoint_url)
                .bind(&transport)
                .bind(enabled)
                .bind(existing_id)
                .bind(ctx.tenant_id)
                .execute(&self.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("更新 MCP 服务器失败: {}", e)))?;
            }
            existing_id
        } else {
            let new_id = next_snowflake_id();
            sqlx::query(
                "INSERT INTO ai_mcp_server \
                 (id, tenant_id, code, name, endpoint_url, transport, auth_config_enc, enabled, created_at, updated_at) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())",
            )
            .bind(new_id)
            .bind(ctx.tenant_id)
            .bind(code)
            .bind(name)
            .bind(endpoint_url)
            .bind(&transport)
            .bind(encrypted_auth)
            .bind(enabled)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("创建 MCP 服务器失败: {}", e)))?;
            new_id
        };

        let saved: AiMcpServer = sqlx::query_as(
            "SELECT id, tenant_id, code, name, endpoint_url, transport, auth_config_enc, enabled, \
             last_synced_at, created_at, updated_at FROM ai_mcp_server WHERE id = ? AND tenant_id = ?",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询 MCP 服务器失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("MCP 服务器不存在: {}", id)))?;

        Ok(McpServerVO::from(saved))
    }

    pub async fn delete_server(&self, ctx: &TenantCtx, id: i64) -> Result<(), GatewayError> {
        let res = sqlx::query("DELETE FROM ai_mcp_server WHERE id = ? AND tenant_id = ?")
            .bind(id)
            .bind(ctx.tenant_id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("删除 MCP 服务器失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound(format!("MCP 服务器不存在: {}", id)));
        }
        Ok(())
    }

    /// 调用远程 MCP Server 的 JSON-RPC `tools/list`，并将工具批量 upsert 到 `ai_tool_registry`（默认禁用 + WRITE 风险）。
    pub async fn sync_tools(&self, ctx: &TenantCtx, server_id: i64) -> Result<Vec<AiToolRegistry>, GatewayError> {
        let server: AiMcpServer = sqlx::query_as(
            "SELECT id, tenant_id, code, name, endpoint_url, transport, auth_config_enc, enabled, \
             last_synced_at, created_at, updated_at FROM ai_mcp_server WHERE id = ? AND tenant_id = ?",
        )
        .bind(server_id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询 MCP 服务器失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("MCP 服务器不存在: {}", server_id)))?;

        let rpc_body = json!({
            "jsonrpc": "2.0",
            "id": format!("sync-{}", next_snowflake_id()),
            "method": "tools/list",
            "params": {}
        });
        let raw = self.send_jsonrpc(&server, &rpc_body).await?;
        let tools = raw
            .pointer("/result/tools")
            .and_then(Value::as_array)
            .cloned()
            .unwrap_or_default();

        let mut synced_codes = Vec::new();
        for t in tools {
            let Some(tool_name) = t.get("name").and_then(Value::as_str).map(str::trim) else {
                continue;
            };
            if tool_name.is_empty() {
                continue;
            }
            let code = build_mcp_tool_code(&server.code, tool_name);
            let desc = t
                .get("description")
                .and_then(Value::as_str)
                .unwrap_or(tool_name);
            let schema_json = t
                .get("inputSchema")
                .map(|v| serde_json::to_string(v).unwrap_or_else(|_| "{}".to_string()))
                .unwrap_or_else(|| "{}".to_string());

            let existing: Option<(i64,)> =
                sqlx::query_as("SELECT id FROM ai_tool_registry WHERE code = ?")
                    .bind(&code)
                    .fetch_optional(&self.db)
                    .await
                    .map_err(|e| GatewayError::Internal(format!("查询工具注册表失败: {}", e)))?;

            if let Some((tid,)) = existing {
                sqlx::query(
                    "UPDATE ai_tool_registry SET name = ?, description = ?, input_schema_json = ?, \
                     endpoint_path = ?, source_type = 'MCP', mcp_server_id = ?, updated_at = NOW() WHERE id = ?",
                )
                .bind(tool_name)
                .bind(desc)
                .bind(&schema_json)
                .bind(tool_name)
                .bind(server.id)
                .bind(tid)
                .execute(&self.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("更新 MCP 工具失败: {}", e)))?;
            } else {
                let new_id = next_snowflake_id();
                sqlx::query(
                    "INSERT INTO ai_tool_registry \
                     (id, code, name, description, target_service, http_method, endpoint_path, \
                      input_schema_json, risk_level, source_type, mcp_server_id, enabled, created_at, updated_at) \
                     VALUES (?, ?, ?, ?, ?, 'POST', ?, ?, 'WRITE', 'MCP', ?, 0, NOW(), NOW())",
                )
                .bind(new_id)
                .bind(&code)
                .bind(tool_name)
                .bind(desc)
                .bind(&server.code)
                .bind(tool_name)
                .bind(&schema_json)
                .bind(server.id)
                .execute(&self.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("写入 MCP 工具失败: {}", e)))?;
            }
            synced_codes.push(code);
        }

        sqlx::query("UPDATE ai_mcp_server SET last_synced_at = NOW(), updated_at = NOW() WHERE id = ?")
            .bind(server.id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("更新 MCP 同步时间失败: {}", e)))?;

        let _ = synced_codes;
        sqlx::query_as(
            "SELECT id, code, name, description, target_service, http_method, endpoint_path, \
             input_schema_json, request_body_template, risk_level, required_perm, ontology_class_code, \
             source_type, mcp_server_id, enabled, created_at, updated_at \
             FROM ai_tool_registry WHERE source_type = 'MCP' AND mcp_server_id = ? ORDER BY id ASC",
        )
        .bind(server.id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("回读已同步 MCP 工具失败: {}", e)))
    }

    /// 执行远程 MCP 工具调用（JSON-RPC `tools/call`）。
    pub async fn call_mcp_tool(
        &self,
        server_id: i64,
        tool_name: &str,
        arguments: &Value,
    ) -> Result<Value, GatewayError> {
        let server: AiMcpServer = sqlx::query_as(
            "SELECT id, tenant_id, code, name, endpoint_url, transport, auth_config_enc, enabled, \
             last_synced_at, created_at, updated_at FROM ai_mcp_server WHERE id = ? AND enabled = 1",
        )
        .bind(server_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询 MCP 服务器失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("MCP 服务器不可用或不存在: {}", server_id)))?;

        let rpc_body = json!({
            "jsonrpc": "2.0",
            "id": format!("call-{}", next_snowflake_id()),
            "method": "tools/call",
            "params": {
                "name": tool_name,
                "arguments": arguments
            }
        });
        let raw = self.send_jsonrpc(&server, &rpc_body).await?;
        if let Some(err) = raw.get("error") {
            return Err(GatewayError::BadGateway(format!("MCP 工具调用异常: {}", err)));
        }
        Ok(raw.get("result").cloned().unwrap_or(raw))
    }

    async fn send_jsonrpc(&self, server: &AiMcpServer, body: &Value) -> Result<Value, GatewayError> {
        let mut req = self.http.post(&server.endpoint_url).json(body);
        if let Some(ref enc) = server.auth_config_enc {
            if !enc.trim().is_empty() {
                if let Ok(plain) = self.decrypt_auth_config(enc) {
                    if let Ok(headers_map) = serde_json::from_str::<HashMap<String, String>>(&plain) {
                        for (k, v) in headers_map {
                            req = req.header(k, v);
                        }
                    }
                }
            }
        }
        let resp = req
            .send()
            .await
            .map_err(|e| GatewayError::BadGateway(format!("请求 MCP Server 失败: {}", e)))?;
        let status = resp.status();
        let val: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::BadGateway(format!("解析 MCP 响应 JSON 失败: {}", e)))?;
        if !status.is_success() {
            return Err(GatewayError::BadGateway(format!(
                "MCP Server 返回异常状态 {}: {}",
                status.as_u16(),
                val
            )));
        }
        Ok(val)
    }
}

pub fn build_mcp_tool_code(server_code: &str, tool_name: &str) -> String {
    let raw = format!("mcp_{}_{}", server_code.trim(), tool_name.trim());
    let sanitized: String = raw
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || c == '_' || c == '-' {
                c.to_ascii_lowercase()
            } else {
                '_'
            }
        })
        .collect();
    if sanitized.len() <= 64 {
        sanitized
    } else {
        sanitized[..64].to_string()
    }
}

pub fn encrypt_aes256_gcm(key_bytes: &[u8; 32], plaintext: &str) -> Result<String, GatewayError> {
    let unbound = UnboundKey::new(&AES_256_GCM, key_bytes)
        .map_err(|_| GatewayError::Internal("AES-256-GCM 密钥初始化失败".to_string()))?;
    let key = LessSafeKey::new(unbound);
    let mut nonce_bytes = [0u8; 12];
    SystemRandom::new()
        .fill(&mut nonce_bytes)
        .map_err(|_| GatewayError::Internal("生成随机 Nonce 失败".to_string()))?;
    let nonce = Nonce::assume_unique_for_key(nonce_bytes);
    let mut in_out = plaintext.as_bytes().to_vec();
    key.seal_in_place_append_tag(nonce, Aad::empty(), &mut in_out)
        .map_err(|_| GatewayError::Internal("AES-256-GCM 加密失败".to_string()))?;
    let mut combined = Vec::with_capacity(12 + in_out.len());
    combined.extend_from_slice(&nonce_bytes);
    combined.extend_from_slice(&in_out);
    Ok(B64.encode(combined))
}

pub fn decrypt_aes256_gcm(key_bytes: &[u8; 32], ciphertext_b64: &str) -> Result<String, GatewayError> {
    let data = B64
        .decode(ciphertext_b64.trim())
        .map_err(|_| GatewayError::Internal("密文 Base64 解码失败".to_string()))?;
    if data.len() <= 12 {
        return Err(GatewayError::Internal("密文长度不合法".to_string()));
    }
    let (nonce_slice, cipher_slice) = data.split_at(12);
    let mut nonce_bytes = [0u8; 12];
    nonce_bytes.copy_from_slice(nonce_slice);
    let unbound = UnboundKey::new(&AES_256_GCM, key_bytes)
        .map_err(|_| GatewayError::Internal("AES-256-GCM 密钥初始化失败".to_string()))?;
    let key = LessSafeKey::new(unbound);
    let mut buf = cipher_slice.to_vec();
    let plain = key
        .open_in_place(Nonce::assume_unique_for_key(nonce_bytes), Aad::empty(), &mut buf)
        .map_err(|_| GatewayError::Internal("AES-256-GCM 解密失败".to_string()))?;
    String::from_utf8(plain.to_vec())
        .map_err(|_| GatewayError::Internal("解密结果非合法 UTF-8".to_string()))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn aes_256_gcm_roundtrip_and_code_format() {
        let key = [7u8; 32];
        let src = r#"{"Authorization":"Bearer secret-token"}"#;
        let enc = encrypt_aes256_gcm(&key, src).unwrap();
        assert_ne!(enc, src);
        let dec = decrypt_aes256_gcm(&key, &enc).unwrap();
        assert_eq!(dec, src);

        let code = build_mcp_tool_code("GitHub", "create/issue.v1");
        assert_eq!(code, "mcp_github_create_issue_v1");
        let long_code = build_mcp_tool_code("srv", &"a".repeat(80));
        assert_eq!(long_code.len(), 64);
    }
}
