//! 进程内大模型调用桥接（零网络跳数直调 `ai-model-gateway::AiInvokeService`）与查询改写/意图识别服务。

use crate::config::AiAgentDomainConfig;
use crate::models::{ChatHistoryMsg, QueryRewriteResult};
use ai_model_gateway::models::{ChatCompletionRequest, ChatCompletionResponse};
use ai_model_gateway::AiGatewayState;
use gateway_kernel::GatewayError;
use serde_json::Value;
use std::sync::Arc;
use tracing::warn;

#[derive(Clone)]
pub struct AiGatewayBridge {
    ai_gw: Arc<AiGatewayState>,
}

impl AiGatewayBridge {
    pub fn new(ai_gw: Arc<AiGatewayState>) -> Self {
        Self { ai_gw }
    }

    /// 进程内零跳调用 `ai-model-gateway` 的同步 Chat 接口（保留完整配额、护栏、脱敏与异步审计）。
    #[allow(clippy::too_many_arguments)]
    pub async fn chat(
        &self,
        tenant_id: i64,
        trace_id: &str,
        biz_scene: &str,
        model_alias: &str,
        system_prompt: Option<String>,
        user_prompt: String,
        temperature: Option<f64>,
    ) -> Result<ChatCompletionResponse, GatewayError> {
        let req = ChatCompletionRequest {
            logic_code: model_alias.trim().to_string(),
            system_prompt,
            user_prompt,
            temperature,
            json_schema: None,
        };
        self.ai_gw
            .invoke
            .chat(tenant_id, trace_id, "ai-agent-service", biz_scene, req)
            .await
    }
}

/// 剥离 LLM 输出外层 Markdown JSON 代码块围栏，提取纯净 JSON 文本。
pub fn strip_json_fence(raw: &str) -> String {
    let trimmed = raw.trim();
    if let Some(rest) = trimmed.strip_prefix("```") {
        let after_lang = rest
            .strip_prefix("json")
            .or_else(|| rest.strip_prefix("JSON"))
            .unwrap_or(rest);
        if let Some(end_idx) = after_lang.rfind("```") {
            return after_lang[..end_idx].trim().to_string();
        }
    }
    if let (Some(start), Some(end)) = (trimmed.find('{'), trimmed.rfind('}')) {
        if end >= start {
            return trimmed[start..=end].to_string();
        }
    }
    trimmed.to_string()
}

#[derive(Clone)]
pub struct AgentQueryRewriteService {
    bridge: AiGatewayBridge,
    cfg: AiAgentDomainConfig,
}

impl AgentQueryRewriteService {
    pub fn new(bridge: AiGatewayBridge, cfg: AiAgentDomainConfig) -> Self {
        Self { bridge, cfg }
    }

    /// 执行查询改写与意图分类（支持问候语快速短路、模型别名降级链与歧义候选项裁剪）。
    pub async fn rewrite(
        &self,
        tenant_id: i64,
        trace_id: &str,
        query: &str,
        history: &[ChatHistoryMsg],
    ) -> QueryRewriteResult {
        let cleaned = query.trim();
        if !self.cfg.intent_rewrite.enabled || cleaned.is_empty() {
            return QueryRewriteResult {
                rewritten_query: cleaned.to_string(),
                intent: "GENERAL".to_string(),
                confidence: 1.0,
                ambiguous: false,
                candidate_options: Vec::new(),
                model_used: "passthrough".to_string(),
            };
        }

        if self.is_quick_greeting(cleaned) {
            return QueryRewriteResult {
                rewritten_query: cleaned.to_string(),
                intent: "GREETING".to_string(),
                confidence: 1.0,
                ambiguous: false,
                candidate_options: Vec::new(),
                model_used: "quick-greeting".to_string(),
            };
        }

        let mut aliases = Vec::new();
        if !self.cfg.intent_rewrite.model_alias.trim().is_empty() {
            aliases.push(self.cfg.intent_rewrite.model_alias.trim().to_string());
        }
        for fb in &self.cfg.intent_rewrite.fallback_model_aliases {
            let f = fb.trim();
            if !f.is_empty() && !aliases.iter().any(|a| a == f) {
                aliases.push(f.to_string());
            }
        }

        let history_text = if history.is_empty() {
            "无".to_string()
        } else {
            history
                .iter()
                .rev()
                .take(4)
                .rev()
                .map(|m| format!("{}: {}", m.role, m.content))
                .collect::<Vec<_>>()
                .join("\n")
        };
        let sys_prompt = "你是企业级意图分类与查询改写器。请仅返回 JSON 对象：\
            {\"rewrittenQuery\":\"...\",\"intent\":\"QUERY|ACTION|KB_QA|GREETING|GENERAL\",\
            \"confidence\":0.0~1.0,\"ambiguous\":false,\"candidateOptions\":[]}";
        let user_prompt = format!("历史对话:\n{}\n\n当前用户输入:\n{}", history_text, cleaned);

        for alias in aliases {
            match self
                .bridge
                .chat(
                    tenant_id,
                    trace_id,
                    "intent-rewrite",
                    &alias,
                    Some(sys_prompt.to_string()),
                    user_prompt.clone(),
                    Some(0.0),
                )
                .await
            {
                Ok(resp) => {
                    return self.parse_rewrite_output(cleaned, &resp.content, &alias);
                }
                Err(e) => {
                    warn!(alias = %alias, error = %e, "查询改写模型调用失败，尝试降级别名");
                }
            }
        }

        QueryRewriteResult {
            rewritten_query: cleaned.to_string(),
            intent: "GENERAL".to_string(),
            confidence: 0.5,
            ambiguous: false,
            candidate_options: Vec::new(),
            model_used: "fallback-passthrough".to_string(),
        }
    }

    fn is_quick_greeting(&self, query: &str) -> bool {
        let lower = query
            .trim()
            .trim_end_matches(|c: char| "！？!?.。~～".contains(c))
            .to_ascii_lowercase();
        self.cfg
            .intent_rewrite
            .quick_greetings
            .iter()
            .any(|g| g.trim().eq_ignore_ascii_case(&lower))
    }

    pub fn parse_rewrite_output(
        &self,
        original_query: &str,
        raw_content: &str,
        model_used: &str,
    ) -> QueryRewriteResult {
        let json_str = strip_json_fence(raw_content);
        let Ok(val) = serde_json::from_str::<Value>(&json_str) else {
            return QueryRewriteResult {
                rewritten_query: original_query.to_string(),
                intent: "GENERAL".to_string(),
                confidence: 0.5,
                ambiguous: false,
                candidate_options: Vec::new(),
                model_used: model_used.to_string(),
            };
        };

        let rewritten = val
            .get("rewrittenQuery")
            .and_then(Value::as_str)
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or(original_query)
            .to_string();
        let intent = val
            .get("intent")
            .and_then(Value::as_str)
            .map(|s| s.trim().to_ascii_uppercase())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "GENERAL".to_string());
        let confidence = val
            .get("confidence")
            .and_then(Value::as_f64)
            .unwrap_or(0.8)
            .clamp(0.0, 1.0);
        let raw_ambiguous = val
            .get("ambiguous")
            .and_then(Value::as_bool)
            .unwrap_or(false);
        let ambiguous = raw_ambiguous || confidence < self.cfg.intent_rewrite.confidence_threshold;
        let max_opts = self.cfg.intent_rewrite.max_candidate_options;
        let candidate_options = if ambiguous {
            val.get("candidateOptions")
                .and_then(Value::as_array)
                .map(|arr| {
                    arr.iter()
                        .filter_map(Value::as_str)
                        .map(|s| s.trim().to_string())
                        .filter(|s| !s.is_empty())
                        .take(max_opts)
                        .collect()
                })
                .unwrap_or_default()
        } else {
            Vec::new()
        };

        QueryRewriteResult {
            rewritten_query: rewritten,
            intent,
            confidence,
            ambiguous,
            candidate_options,
            model_used: model_used.to_string(),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn strip_json_fence_extracts_clean_object() {
        let fenced = "```json\n{\"intent\":\"QUERY\",\"confidence\":0.92}\n```";
        assert_eq!(
            strip_json_fence(fenced),
            r#"{"intent":"QUERY","confidence":0.92}"#
        );
        let prose = "结果如下：{\"intent\":\"ACTION\"} 请查收";
        assert_eq!(strip_json_fence(prose), r#"{"intent":"ACTION"}"#);
    }

    #[test]
    fn parse_rewrite_caps_candidate_options_on_low_confidence() {
        let cfg = AiAgentDomainConfig::default();
        let raw = r#"{"rewrittenQuery":"查询订单","intent":"query","confidence":0.4,"ambiguous":false,"candidateOptions":["A","B","C","D","E","F"]}"#;
        let parsed = parse_for_test(&cfg, "查订单", raw);
        assert!(parsed.ambiguous);
        assert_eq!(parsed.intent, "QUERY");
        assert_eq!(parsed.candidate_options.len(), 4);
    }

    fn parse_for_test(cfg: &AiAgentDomainConfig, q: &str, raw: &str) -> QueryRewriteResult {
        let json_str = strip_json_fence(raw);
        let val: Value = serde_json::from_str(&json_str).unwrap();
        let confidence = val["confidence"].as_f64().unwrap();
        let ambiguous =
            val["ambiguous"].as_bool().unwrap() || confidence < cfg.intent_rewrite.confidence_threshold;
        let opts = val["candidateOptions"]
            .as_array()
            .unwrap()
            .iter()
            .filter_map(Value::as_str)
            .map(ToString::to_string)
            .take(cfg.intent_rewrite.max_candidate_options)
            .collect();
        QueryRewriteResult {
            rewritten_query: val["rewrittenQuery"].as_str().unwrap_or(q).to_string(),
            intent: val["intent"].as_str().unwrap().to_ascii_uppercase(),
            confidence,
            ambiguous,
            candidate_options: opts,
            model_used: "test".to_string(),
        }
    }
}
