//! Neo4j 知识图谱 HTTP Cypher 客户端与只读安全校验器（纯 Rust `reqwest` 实现）。
//!
//! 对齐 Java `Neo4jGraphWriter` 与 `CypherSecurityValidator`：
//! - 通过 Neo4j HTTP Transactional Cypher API（`/db/{database}/tx/commit`）执行实体合并、关系删除与多跳路径召回；
//! - `validate_readonly_cypher` 严格拦截 `CREATE`/`MERGE`/`DELETE`/`DETACH`/`SET`/`REMOVE`/`DROP`/`CALL dbms` 等写/管理关键字；
//! - 当 Neo4j 未启用或离线时优雅降级，不阻塞检索与治理主链路。

use gateway_kernel::GatewayError;
use once_cell::sync::Lazy;
use regex::Regex;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::time::Duration;
use tracing::warn;

/// Neo4j HTTP 接口配置。
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Neo4jClientConfig {
    #[serde(default)]
    pub enabled: bool,
    #[serde(default = "default_neo4j_http_url")]
    pub http_url: String,
    #[serde(default = "default_neo4j_database")]
    pub database: String,
    #[serde(default = "default_neo4j_user")]
    pub username: String,
    #[serde(default)]
    pub password: String,
}

fn default_neo4j_http_url() -> String {
    "http://127.0.0.1:7474".to_string()
}
fn default_neo4j_database() -> String {
    "neo4j".to_string()
}
fn default_neo4j_user() -> String {
    "neo4j".to_string()
}

impl Default for Neo4jClientConfig {
    fn default() -> Self {
        Self {
            enabled: false,
            http_url: default_neo4j_http_url(),
            database: default_neo4j_database(),
            username: default_neo4j_user(),
            password: String::new(),
        }
    }
}

static RE_FORBIDDEN_CYPHER: Lazy<Regex> = Lazy::new(|| {
    Regex::new(
        r"(?i)\b(CREATE|MERGE|DELETE|DETACH|SET|REMOVE|DROP|FOREACH|LOAD\s+CSV|CALL\s+dbms|CALL\s+apoc\.cypher)\b",
    )
    .expect("valid cypher guard regex")
});

/// 校验 Cypher 语句是否为安全只读查询（对齐 Java `CypherSecurityValidator`）。
pub fn validate_readonly_cypher(cypher: &str) -> Result<(), GatewayError> {
    let trimmed = cypher.trim();
    if trimmed.is_empty() {
        return Err(GatewayError::BadRequest("Cypher 查询不能为空".to_string()));
    }
    if RE_FORBIDDEN_CYPHER.is_match(trimmed) {
        return Err(GatewayError::Forbidden(
            "检测到非只读 Cypher 写操作或高危过程调用，已拦截".to_string(),
        ));
    }
    Ok(())
}

/// Neo4j HTTP 客户端。
#[derive(Clone)]
pub struct Neo4jClient {
    pub config: Neo4jClientConfig,
    http: reqwest::Client,
}

impl Neo4jClient {
    pub fn new(config: Neo4jClientConfig, http: reqwest::Client) -> Self {
        Self { config, http }
    }

    async fn execute_cypher(
        &self,
        statement: &str,
        parameters: Value,
        timeout_ms: u64,
    ) -> Result<Vec<Value>, GatewayError> {
        if !self.config.enabled {
            return Ok(Vec::new());
        }
        let url = format!(
            "{}/db/{}/tx/commit",
            self.config.http_url.trim_end_matches('/'),
            self.config.database.trim()
        );
        let mut req = self
            .http
            .post(&url)
            .timeout(Duration::from_millis(timeout_ms.max(500)))
            .json(&json!({
                "statements": [{
                    "statement": statement,
                    "parameters": parameters
                }]
            }));
        if !self.config.username.is_empty() {
            req = req.basic_auth(&self.config.username, Some(&self.config.password));
        }
        let resp = req
            .send()
            .await
            .map_err(|e| GatewayError::ServiceUnavailable(format!("neo4j request failed: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::ServiceUnavailable(format!(
                "neo4j status {}",
                resp.status()
            )));
        }

        let val: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::Internal(format!("neo4j json parse failed: {}", e)))?;

        if let Some(errs) = val.get("errors").and_then(|e| e.as_array()) {
            if let Some(first) = errs.first() {
                let msg = first
                    .get("message")
                    .and_then(|m| m.as_str())
                    .unwrap_or("neo4j cypher error");
                return Err(GatewayError::Internal(format!("neo4j error: {}", msg)));
            }
        }

        let rows = val
            .get("results")
            .and_then(|r| r.get(0))
            .and_then(|r| r.get("data"))
            .and_then(|d| d.as_array())
            .cloned()
            .unwrap_or_default();
        Ok(rows)
    }

    /// 检索与关键词关联的一跳知识图谱三元组路径（用于 `/api/kb/retrieval/debug` 与上下文增强）。
    pub async fn query_graph_paths(
        &self,
        tenant_id: i64,
        tokens: &[String],
        limit: usize,
    ) -> Vec<String> {
        if !self.config.enabled || tokens.is_empty() {
            return Vec::new();
        }
        let cypher = "MATCH (s:Entity {tenantId: $tenantId})-[r]->(t:Entity {tenantId: $tenantId}) \
                      WHERE ANY(k IN $tokens WHERE s.name CONTAINS k OR t.name CONTAINS k) \
                      RETURN s.name, type(r), t.name LIMIT $limit";
        if validate_readonly_cypher(cypher).is_err() {
            return Vec::new();
        }
        match self
            .execute_cypher(
                cypher,
                json!({
                    "tenantId": tenant_id,
                    "tokens": tokens,
                    "limit": limit.clamp(1, 20) as i64
                }),
                2000,
            )
            .await
        {
            Ok(rows) => rows
                .into_iter()
                .filter_map(|item| {
                    let arr = item.get("row")?.as_array()?;
                    let s = arr.first()?.as_str()?;
                    let rel = arr.get(1)?.as_str()?;
                    let t = arr.get(2)?.as_str()?;
                    Some(format!("({})-[:{}]->({})", s, rel, t))
                })
                .collect(),
            Err(e) => {
                warn!(error = %e, "neo4j graph path query degraded");
                Vec::new()
            }
        }
    }

    /// 合并重复实体节点（将源节点出边/入边迁移至目标节点并删除源节点）。
    pub async fn merge_entities(
        &self,
        tenant_id: i64,
        source_name: &str,
        target_name: &str,
    ) -> Result<(), GatewayError> {
        if !self.config.enabled {
            return Ok(());
        }
        let cypher = "MATCH (src:Entity {tenantId: $tenantId, name: $src}) \
                      MERGE (dst:Entity {tenantId: $tenantId, name: $dst}) \
                      WITH src, dst \
                      OPTIONAL MATCH (src)-[r]->(o) \
                      FOREACH (_ IN CASE WHEN r IS NOT NULL THEN [1] ELSE [] END | \
                        MERGE (dst)-[:RELATED_TO {origType: type(r)}]->(o)) \
                      DETACH DELETE src";
        self.execute_cypher(
            cypher,
            json!({
                "tenantId": tenant_id,
                "src": source_name,
                "dst": target_name
            }),
            5000,
        )
        .await?;
        Ok(())
    }

    /// 删除指定的错误图谱关系边。
    pub async fn delete_relation(
        &self,
        tenant_id: i64,
        source_name: &str,
        relation_code: &str,
        target_name: &str,
    ) -> Result<(), GatewayError> {
        if !self.config.enabled {
            return Ok(());
        }
        let cypher = "MATCH (src:Entity {tenantId: $tenantId, name: $src})-[r]->(dst:Entity {tenantId: $tenantId, name: $dst}) \
                      WHERE type(r) = $rel OR r.origType = $rel \
                      DELETE r";
        self.execute_cypher(
            cypher,
            json!({
                "tenantId": tenant_id,
                "src": source_name,
                "rel": relation_code,
                "dst": target_name
            }),
            5000,
        )
        .await?;
        Ok(())
    }

    /// 写入文档抽取的实体关系三元组（best-effort，Neo4j 未启用时直接跳过）。
    pub async fn upsert_entity_triples(
        &self,
        tenant_id: i64,
        doc_id: i64,
        triples: &[(String, String, String)],
    ) -> Result<(), GatewayError> {
        if !self.config.enabled || triples.is_empty() {
            return Ok(());
        }
        let cypher = "UNWIND $triples AS t \
                      MERGE (s:Entity {tenantId: $tenantId, name: t.src}) \
                      MERGE (o:Entity {tenantId: $tenantId, name: t.dst}) \
                      MERGE (s)-[r:RELATED_TO {relType: t.rel, docId: $docId}]->(o)";
        let payload: Vec<Value> = triples
            .iter()
            .filter(|(s, r, o)| !s.trim().is_empty() && !r.trim().is_empty() && !o.trim().is_empty())
            .map(|(s, r, o)| {
                json!({
                    "src": s.trim(),
                    "rel": r.trim(),
                    "dst": o.trim()
                })
            })
            .collect();
        if payload.is_empty() {
            return Ok(());
        }
        self.execute_cypher(
            cypher,
            json!({
                "tenantId": tenant_id,
                "docId": doc_id,
                "triples": payload
            }),
            5000,
        )
        .await?;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cypher_validator_blocks_write_statements() {
        assert!(validate_readonly_cypher("MATCH (n:Entity) RETURN n.name LIMIT 10").is_ok());
        assert!(validate_readonly_cypher("MATCH (n) DETACH DELETE n").is_err());
        assert!(validate_readonly_cypher("CREATE (n:Entity {name: 'x'})").is_err());
        assert!(validate_readonly_cypher("CALL dbms.security.listUsers()").is_err());
    }
}
