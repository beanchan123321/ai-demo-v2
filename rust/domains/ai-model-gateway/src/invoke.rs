//! 内部 AI 统一调用服务：同时服务 `/internal/ai/v1/*` HTTP 接口与 `ai-core` 进程内直调。

use crate::audit::{AiCallAuditService, UsageAuditEvent};
use crate::guardrail::GuardrailService;
use crate::model_config::DynamicModelFactory;
use crate::models::{
    ChatCompletionRequest, ChatCompletionResponse, EmbeddingRequest, EmbeddingResponse, RerankItem,
    RerankRequest, RerankResponse,
};
use crate::quota::TenantQuotaService;
use axum::response::sse::Event;
use futures_util::{Stream, StreamExt};
use gateway_kernel::GatewayError;
use reqwest::Client;
use serde_json::{json, Value};
use std::cmp::Ordering;
use std::convert::Infallible;
use std::pin::Pin;
use std::sync::Arc;
use std::time::Instant;
use tokio::sync::mpsc;
use tracing::{info, warn};

pub type SseEventStream = Pin<Box<dyn Stream<Item = Result<Event, Infallible>> + Send>>;

pub struct AiInvokeService {
    factory: Arc<DynamicModelFactory>,
    audit: Arc<AiCallAuditService>,
    guardrail: Arc<GuardrailService>,
    quota: Arc<TenantQuotaService>,
    http: Client,
}

impl AiInvokeService {
    pub fn new(
        factory: Arc<DynamicModelFactory>,
        audit: Arc<AiCallAuditService>,
        guardrail: Arc<GuardrailService>,
        quota: Arc<TenantQuotaService>,
        http: Client,
    ) -> Self {
        Self {
            factory,
            audit,
            guardrail,
            quota,
            http,
        }
    }

    /// Embedding 调用（含配额检查、Token 统计与异步审计）。
    pub async fn embed(
        &self,
        tenant_id: i64,
        trace_id: &str,
        caller_service: &str,
        biz_scene: &str,
        req: EmbeddingRequest,
    ) -> Result<EmbeddingResponse, GatewayError> {
        if req.logic_code.trim().is_empty() {
            return Err(GatewayError::BadRequest("logicCode 不能为空".to_string()));
        }
        if req.texts.is_empty() {
            return Err(GatewayError::BadRequest("texts 不能为空".to_string()));
        }
        let start = Instant::now();
        let mut actual_model: Option<String> = None;

        let res: Result<EmbeddingResponse, GatewayError> = async {
            self.quota.check_quota_before_call(tenant_id).await?;
            let target = self
                .factory
                .get_target(tenant_id, &req.logic_code, "EMBEDDING")
                .await?;
            actual_model = Some(target.config.actual_model_name.clone());

            let mut body = json!({
                "model": target.config.actual_model_name,
                "input": req.texts,
            });
            if let Some(dim) = req.dimensions.filter(|&d| d > 0) {
                body["dimensions"] = json!(dim);
            }

            let url = format!("{}/embeddings", target.base_url);
            let mut http_req = self.http.post(url).timeout(target.timeout).json(&body);
            if !target.api_key.is_empty() {
                http_req = http_req.bearer_auth(&target.api_key);
            }
            let resp = http_req
                .send()
                .await
                .map_err(|e| GatewayError::BadGateway(format!("Embedding 上游请求失败: {}", e)))?;
            let status = resp.status();
            let raw: Value = resp
                .json()
                .await
                .map_err(|e| GatewayError::BadGateway(format!("Embedding 响应解析失败: {}", e)))?;
            if !status.is_success() {
                return Err(GatewayError::BadGateway(format!(
                    "Embedding 上游返回异常状态 {}: {}",
                    status.as_u16(),
                    extract_error_msg(&raw)
                )));
            }

            let mut indexed: Vec<(usize, Vec<f32>)> = Vec::new();
            if let Some(arr) = raw.get("data").and_then(Value::as_array) {
                for (pos, item) in arr.iter().enumerate() {
                    let idx = item
                        .get("index")
                        .and_then(Value::as_u64)
                        .map(|u| u as usize)
                        .unwrap_or(pos);
                    let vec_f32: Vec<f32> = item
                        .get("embedding")
                        .and_then(Value::as_array)
                        .map(|v| {
                            v.iter()
                                .filter_map(Value::as_f64)
                                .map(|f| f as f32)
                                .collect()
                        })
                        .unwrap_or_default();
                    indexed.push((idx, vec_f32));
                }
            }
            indexed.sort_by_key(|(idx, _)| *idx);
            let vectors: Vec<Vec<f32>> = indexed.into_iter().map(|(_, v)| v).collect();
            let total_tokens = raw
                .pointer("/usage/total_tokens")
                .or_else(|| raw.pointer("/usage/prompt_tokens"))
                .and_then(Value::as_i64)
                .unwrap_or(0) as i32;

            self.quota
                .record_token_usage(tenant_id, i64::from(total_tokens))
                .await;
            let latency_ms = start.elapsed().as_millis() as i64;
            self.audit.record_async(UsageAuditEvent {
                tenant_id,
                user_id: None,
                trace_id: Some(trace_id.to_string()),
                caller_service: caller_service.to_string(),
                biz_scene: biz_scene.to_string(),
                logic_code: req.logic_code.clone(),
                actual_model_name: actual_model.clone(),
                input_tokens: total_tokens,
                output_tokens: 0,
                latency_ms,
                status: "SUCCESS".to_string(),
                error_msg: None,
            });
            info!(
                tenant_id,
                trace_id,
                logic_code = %req.logic_code,
                tokens = total_tokens,
                latency_ms,
                "AI Embedding 调用完成"
            );
            Ok(EmbeddingResponse {
                model: target.config.actual_model_name.clone(),
                vectors,
                total_tokens,
            })
        }
        .await;

        if let Err(ref err) = res {
            warn!(tenant_id, trace_id, logic_code = %req.logic_code, err = %err, "AI Embedding 调用失败");
            self.audit.record_async(UsageAuditEvent {
                tenant_id,
                user_id: None,
                trace_id: Some(trace_id.to_string()),
                caller_service: caller_service.to_string(),
                biz_scene: biz_scene.to_string(),
                logic_code: req.logic_code,
                actual_model_name: actual_model,
                input_tokens: 0,
                output_tokens: 0,
                latency_ms: start.elapsed().as_millis() as i64,
                status: "FAILED".to_string(),
                error_msg: Some(err.to_string()),
            });
        }
        res
    }

    /// 同步 Chat 调用（含配额、输入护栏、输出脱敏与异步审计）。
    pub async fn chat(
        &self,
        tenant_id: i64,
        trace_id: &str,
        caller_service: &str,
        biz_scene: &str,
        req: ChatCompletionRequest,
    ) -> Result<ChatCompletionResponse, GatewayError> {
        validate_chat_req(&req)?;
        let start = Instant::now();
        let mut actual_model: Option<String> = None;

        if let Err(err) = self.quota.check_quota_before_call(tenant_id).await {
            self.record_failure(
                tenant_id,
                trace_id,
                caller_service,
                biz_scene,
                &req.logic_code,
                None,
                start,
                &err.to_string(),
            );
            return Err(err);
        }
        if let Err(blocked) = self.guardrail.check_input(&req.user_prompt) {
            self.audit.record_async(UsageAuditEvent {
                tenant_id,
                user_id: None,
                trace_id: Some(trace_id.to_string()),
                caller_service: caller_service.to_string(),
                biz_scene: biz_scene.to_string(),
                logic_code: req.logic_code.clone(),
                actual_model_name: None,
                input_tokens: 0,
                output_tokens: 0,
                latency_ms: start.elapsed().as_millis() as i64,
                status: "BLOCKED".to_string(),
                error_msg: Some(blocked.to_string()),
            });
            return Err(blocked);
        }

        let res: Result<ChatCompletionResponse, GatewayError> = async {
            let target = self
                .factory
                .get_target(tenant_id, &req.logic_code, "CHAT")
                .await?;
            actual_model = Some(target.config.actual_model_name.clone());

            let body = build_chat_payload(&target.config.actual_model_name, &req, false);
            let url = format!("{}/chat/completions", target.base_url);
            let mut http_req = self.http.post(url).timeout(target.timeout).json(&body);
            if !target.api_key.is_empty() {
                http_req = http_req.bearer_auth(&target.api_key);
            }
            let resp = http_req
                .send()
                .await
                .map_err(|e| GatewayError::BadGateway(format!("Chat 上游请求失败: {}", e)))?;
            let status = resp.status();
            let raw: Value = resp
                .json()
                .await
                .map_err(|e| GatewayError::BadGateway(format!("Chat 响应解析失败: {}", e)))?;
            if !status.is_success() {
                return Err(GatewayError::BadGateway(format!(
                    "Chat 上游返回异常状态 {}: {}",
                    status.as_u16(),
                    extract_error_msg(&raw)
                )));
            }

            let raw_content = raw
                .pointer("/choices/0/message/content")
                .and_then(Value::as_str)
                .unwrap_or("");
            let safe_content = self.guardrail.sanitize_output(raw_content);
            let input_tokens = raw
                .pointer("/usage/prompt_tokens")
                .and_then(Value::as_i64)
                .unwrap_or(0) as i32;
            let output_tokens = raw
                .pointer("/usage/completion_tokens")
                .and_then(Value::as_i64)
                .unwrap_or(0) as i32;

            self.quota
                .record_token_usage(tenant_id, i64::from(input_tokens) + i64::from(output_tokens))
                .await;
            let latency_ms = start.elapsed().as_millis() as i64;
            self.audit.record_async(UsageAuditEvent {
                tenant_id,
                user_id: None,
                trace_id: Some(trace_id.to_string()),
                caller_service: caller_service.to_string(),
                biz_scene: biz_scene.to_string(),
                logic_code: req.logic_code.clone(),
                actual_model_name: actual_model.clone(),
                input_tokens,
                output_tokens,
                latency_ms,
                status: "SUCCESS".to_string(),
                error_msg: None,
            });
            info!(
                tenant_id,
                trace_id,
                logic_code = %req.logic_code,
                input_tokens,
                output_tokens,
                latency_ms,
                "AI Chat 调用完成"
            );
            Ok(ChatCompletionResponse {
                model: target.config.actual_model_name.clone(),
                content: safe_content,
                input_tokens,
                output_tokens,
            })
        }
        .await;

        if let Err(ref err) = res {
            self.record_failure(
                tenant_id,
                trace_id,
                caller_service,
                biz_scene,
                &req.logic_code,
                actual_model,
                start,
                &err.to_string(),
            );
        }
        res
    }

    /// 流式 Chat 调用（SSE），逐块脱敏并在流结束或异常时落库审计。
    pub async fn stream(
        &self,
        tenant_id: i64,
        trace_id: String,
        caller_service: String,
        biz_scene: String,
        req: ChatCompletionRequest,
    ) -> Result<SseEventStream, GatewayError> {
        validate_chat_req(&req)?;
        let start = Instant::now();
        self.quota.check_quota_before_call(tenant_id).await?;
        if let Err(blocked) = self.guardrail.check_input(&req.user_prompt) {
            self.audit.record_async(UsageAuditEvent {
                tenant_id,
                user_id: None,
                trace_id: Some(trace_id),
                caller_service,
                biz_scene,
                logic_code: req.logic_code,
                actual_model_name: None,
                input_tokens: 0,
                output_tokens: 0,
                latency_ms: start.elapsed().as_millis() as i64,
                status: "BLOCKED".to_string(),
                error_msg: Some(blocked.to_string()),
            });
            return Err(blocked);
        }

        let target = self
            .factory
            .get_target(tenant_id, &req.logic_code, "CHAT")
            .await?;
        let actual_model = target.config.actual_model_name.clone();
        let body = build_chat_payload(&actual_model, &req, true);
        let url = format!("{}/chat/completions", target.base_url);

        let mut http_req = self.http.post(url).timeout(target.timeout).json(&body);
        if !target.api_key.is_empty() {
            http_req = http_req.bearer_auth(&target.api_key);
        }
        let resp = http_req
            .send()
            .await
            .map_err(|e| GatewayError::BadGateway(format!("Chat Stream 上游连接失败: {}", e)))?;
        if !resp.status().is_success() {
            let status = resp.status().as_u16();
            let err_text = resp.text().await.unwrap_or_default();
            self.record_failure(
                tenant_id,
                &trace_id,
                &caller_service,
                &biz_scene,
                &req.logic_code,
                Some(actual_model),
                start,
                &format!("HTTP {}: {}", status, err_text),
            );
            return Err(GatewayError::BadGateway(format!(
                "Chat Stream 上游返回异常状态 {}",
                status
            )));
        }

        let (tx, rx) = mpsc::channel::<Result<Event, Infallible>>(128);
        let guardrail = self.guardrail.clone();
        let quota = self.quota.clone();
        let audit = self.audit.clone();
        let logic_code = req.logic_code.clone();

        tokio::spawn(async move {
            let mut byte_stream = resp.bytes_stream();
            let mut pending: Vec<u8> = Vec::new();
            let mut buf = String::new();
            let mut input_tokens: i32 = 0;
            let mut output_tokens: i32 = 0;
            let mut stream_err: Option<String> = None;

            'stream: while let Some(chunk_res) = byte_stream.next().await {
                match chunk_res {
                    Ok(bytes) => {
                        pending.extend_from_slice(&bytes);
                        decode_utf8_chunks(&mut pending, &mut buf);
                        while let Some(nl_idx) = buf.find('\n') {
                            let line = buf[..nl_idx].trim().to_string();
                            buf.drain(..=nl_idx);
                            if let Some(data) = line.strip_prefix("data:") {
                                let payload = data.trim();
                                if payload.is_empty() || payload == "[DONE]" {
                                    continue;
                                }
                                if let Ok(v) = serde_json::from_str::<Value>(payload) {
                                    if let Some(pt) = v.pointer("/usage/prompt_tokens").and_then(Value::as_i64) {
                                        if pt > 0 {
                                            input_tokens = pt as i32;
                                        }
                                    }
                                    if let Some(ct) = v.pointer("/usage/completion_tokens").and_then(Value::as_i64) {
                                        if ct > 0 {
                                            output_tokens = ct as i32;
                                        }
                                    }
                                    if let Some(delta) = v.pointer("/choices/0/delta/content").and_then(Value::as_str) {
                                        let safe = guardrail.sanitize_output(delta);
                                        let event = Event::default().event("delta").data(safe);
                                        if tx.send(Ok(event)).await.is_err() {
                                            stream_err = Some("client disconnected".to_string());
                                            break 'stream;
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Err(e) => {
                        stream_err = Some(e.to_string());
                        break;
                    }
                }
            }

            if stream_err.is_none() && !pending.is_empty() {
                buf.push_str(&String::from_utf8_lossy(&pending));
                pending.clear();
            }

            let latency_ms = start.elapsed().as_millis() as i64;
            if let Some(err_msg) = stream_err {
                audit.record_async(UsageAuditEvent {
                    tenant_id,
                    user_id: None,
                    trace_id: Some(trace_id),
                    caller_service,
                    biz_scene,
                    logic_code,
                    actual_model_name: Some(actual_model),
                    input_tokens: 0,
                    output_tokens: 0,
                    latency_ms,
                    status: "FAILED".to_string(),
                    error_msg: Some(err_msg),
                });
            } else {
                let total_used = i64::from(input_tokens) + i64::from(output_tokens);
                quota.record_token_usage(tenant_id, total_used).await;
                audit.record_async(UsageAuditEvent {
                    tenant_id,
                    user_id: None,
                    trace_id: Some(trace_id),
                    caller_service,
                    biz_scene,
                    logic_code,
                    actual_model_name: Some(actual_model),
                    input_tokens,
                    output_tokens,
                    latency_ms,
                    status: "SUCCESS".to_string(),
                    error_msg: None,
                });
            }
        });

        let stream = futures_util::stream::unfold(rx, |mut rx| async move {
            rx.recv().await.map(|item| (item, rx))
        });
        Ok(Box::pin(stream))
    }

    /// 精排调用（直连 Rerank HTTP 端点，按相关性得分倒序截断 topN）。
    pub async fn rerank(
        &self,
        tenant_id: i64,
        trace_id: &str,
        caller_service: &str,
        biz_scene: &str,
        req: RerankRequest,
    ) -> Result<RerankResponse, GatewayError> {
        if req.logic_code.trim().is_empty() {
            return Err(GatewayError::BadRequest("logicCode 不能为空".to_string()));
        }
        if req.query.trim().is_empty() {
            return Err(GatewayError::BadRequest("query 不能为空".to_string()));
        }
        if req.documents.is_empty() {
            return Err(GatewayError::BadRequest("documents 不能为空".to_string()));
        }
        let start = Instant::now();
        let mut actual_model: Option<String> = None;

        let res: Result<RerankResponse, GatewayError> = async {
            self.quota.check_quota_before_call(tenant_id).await?;
            let target = self
                .factory
                .get_target(tenant_id, &req.logic_code, "RERANK")
                .await?;
            actual_model = Some(target.config.actual_model_name.clone());

            let top_n = match req.top_n {
                Some(n) if n > 0 => n.min(req.documents.len()),
                _ => req.documents.len(),
            };
            let url = if target.base_url.ends_with("/rerank") {
                target.base_url.clone()
            } else {
                format!("{}/rerank", target.base_url)
            };
            let body = json!({
                "model": target.config.actual_model_name,
                "query": req.query,
                "documents": req.documents,
                "top_n": top_n,
            });

            let mut http_req = self.http.post(url).timeout(target.timeout).json(&body);
            if !target.api_key.is_empty() {
                http_req = http_req.bearer_auth(&target.api_key);
            }
            let resp = http_req
                .send()
                .await
                .map_err(|e| GatewayError::BadGateway(format!("精排模型请求失败: {}", e)))?;
            let status = resp.status();
            let raw: Value = resp
                .json()
                .await
                .map_err(|e| GatewayError::BadGateway(format!("精排模型响应解析失败: {}", e)))?;
            if !status.is_success() {
                return Err(GatewayError::BadGateway(format!(
                    "精排模型返回异常状态 {}: {}",
                    status.as_u16(),
                    extract_error_msg(&raw)
                )));
            }

            let mut items: Vec<RerankItem> = raw
                .get("results")
                .and_then(Value::as_array)
                .map(|arr| {
                    arr.iter()
                        .filter_map(|item| {
                            let index = item.get("index").and_then(Value::as_u64)? as usize;
                            let score = item
                                .get("relevance_score")
                                .or_else(|| item.get("score"))
                                .and_then(Value::as_f64)
                                .unwrap_or(0.0);
                            Some(RerankItem { index, score })
                        })
                        .collect()
                })
                .unwrap_or_default();
            items.sort_by(|a, b| b.score.partial_cmp(&a.score).unwrap_or(Ordering::Equal));
            items.truncate(top_n);

            self.audit.record_async(UsageAuditEvent {
                tenant_id,
                user_id: None,
                trace_id: Some(trace_id.to_string()),
                caller_service: caller_service.to_string(),
                biz_scene: biz_scene.to_string(),
                logic_code: req.logic_code.clone(),
                actual_model_name: actual_model.clone(),
                input_tokens: 0,
                output_tokens: 0,
                latency_ms: start.elapsed().as_millis() as i64,
                status: "SUCCESS".to_string(),
                error_msg: None,
            });
            Ok(RerankResponse {
                model: target.config.actual_model_name.clone(),
                results: items,
            })
        }
        .await;

        if let Err(ref err) = res {
            self.record_failure(
                tenant_id,
                trace_id,
                caller_service,
                biz_scene,
                &req.logic_code,
                actual_model,
                start,
                &err.to_string(),
            );
        }
        res
    }

    #[allow(clippy::too_many_arguments)]
    fn record_failure(
        &self,
        tenant_id: i64,
        trace_id: &str,
        caller_service: &str,
        biz_scene: &str,
        logic_code: &str,
        actual_model: Option<String>,
        start: Instant,
        error_msg: &str,
    ) {
        self.audit.record_async(UsageAuditEvent {
            tenant_id,
            user_id: None,
            trace_id: Some(trace_id.to_string()),
            caller_service: caller_service.to_string(),
            biz_scene: biz_scene.to_string(),
            logic_code: logic_code.to_string(),
            actual_model_name: actual_model,
            input_tokens: 0,
            output_tokens: 0,
            latency_ms: start.elapsed().as_millis() as i64,
            status: "FAILED".to_string(),
            error_msg: Some(error_msg.to_string()),
        });
    }
}

fn validate_chat_req(req: &ChatCompletionRequest) -> Result<(), GatewayError> {
    if req.logic_code.trim().is_empty() {
        return Err(GatewayError::BadRequest("logicCode 不能为空".to_string()));
    }
    if req.user_prompt.trim().is_empty() {
        return Err(GatewayError::BadRequest("userPrompt 不能为空".to_string()));
    }
    Ok(())
}

fn build_chat_payload(actual_model: &str, req: &ChatCompletionRequest, stream: bool) -> Value {
    let mut messages = Vec::new();
    let mut sys_prompt = req
        .system_prompt
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(ToString::to_string);

    if let Some(schema) = req.json_schema.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
        let hint = format!(
            "\n请严格只输出符合以下 JSON Schema 的纯 JSON 对象，禁止输出 ```json 代码块或任何额外解释：\n{}",
            schema
        );
        sys_prompt = match sys_prompt {
            Some(existing) => Some(format!("{}{}", existing, hint)),
            None => Some(hint.trim().to_string()),
        };
    }

    if let Some(sys) = sys_prompt {
        messages.push(json!({"role": "system", "content": sys}));
    }
    messages.push(json!({"role": "user", "content": req.user_prompt}));

    let mut body = json!({
        "model": actual_model,
        "messages": messages,
        "stream": stream,
    });
    if stream {
        body["stream_options"] = json!({"include_usage": true});
    }
    if let Some(temp) = req.temperature {
        body["temperature"] = json!(temp);
    }
    if let Some(schema) = req.json_schema.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
        if let Ok(schema_val) = serde_json::from_str::<Value>(schema) {
            body["response_format"] = json!({
                "type": "json_schema",
                "json_schema": {
                    "name": "structured_output",
                    "schema": schema_val
                }
            });
        }
    }
    body
}

fn extract_error_msg(raw: &Value) -> String {
    raw.pointer("/error/message")
        .or_else(|| raw.get("message"))
        .and_then(Value::as_str)
        .unwrap_or("unknown upstream error")
        .to_string()
}

/// Decodes complete UTF-8 sequences from `pending` into `out`, retaining any trailing
/// incomplete multi-byte sequence for the next TCP chunk.
fn decode_utf8_chunks(pending: &mut Vec<u8>, out: &mut String) {
    loop {
        match std::str::from_utf8(pending) {
            Ok(s) => {
                out.push_str(s);
                pending.clear();
                break;
            }
            Err(e) => {
                let valid_up_to = e.valid_up_to();
                if valid_up_to > 0 {
                    if let Ok(s) = std::str::from_utf8(&pending[..valid_up_to]) {
                        out.push_str(s);
                    }
                }
                if let Some(err_len) = e.error_len() {
                    out.push('\u{FFFD}');
                    pending.drain(..valid_up_to + err_len);
                } else {
                    if valid_up_to > 0 {
                        pending.drain(..valid_up_to);
                    }
                    break;
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::decode_utf8_chunks;

    #[test]
    fn decode_utf8_chunks_preserves_split_multibyte_chars() {
        let text = "data: {\"content\":\"你好世界🚀\"}\n";
        let bytes = text.as_bytes();
        let mut pending = Vec::new();
        let mut out = String::new();

        // Split right in the middle of Chinese characters and 4-byte emoji
        for chunk in bytes.chunks(2) {
            pending.extend_from_slice(chunk);
            decode_utf8_chunks(&mut pending, &mut out);
        }

        assert!(pending.is_empty());
        assert_eq!(out, text);
    }

    #[test]
    fn decode_utf8_chunks_replaces_invalid_bytes_and_continues() {
        let mut pending = vec![b'a', 0xFF, b'b', 0xE4, 0xB8];
        let mut out = String::new();
        decode_utf8_chunks(&mut pending, &mut out);
        assert_eq!(out, "a\u{FFFD}b");
        assert_eq!(pending, vec![0xE4, 0xB8]);

        pending.push(0xAD); // completes '中'
        decode_utf8_chunks(&mut pending, &mut out);
        assert_eq!(out, "a\u{FFFD}b中");
        assert!(pending.is_empty());
    }
}
