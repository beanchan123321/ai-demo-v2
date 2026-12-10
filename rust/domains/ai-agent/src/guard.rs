//! 工具调用入参守卫、结果 4KB 裁剪器与动态 Prompt 组装器
//! （等价于 Java `ToolInvocationGuard` + `ToolResultTrimmer` + `AgentPromptComposer`）。

use crate::config::AiAgentDomainConfig;
use crate::models::AiToolRegistry;
use serde_json::{Map, Value};
use std::collections::HashSet;

const NOISY_KEYS: &[&str] = &[
    "embedding",
    "embeddings",
    "vector",
    "vectors",
    "rawbytes",
    "raw_bytes",
    "stacktrace",
    "stack_trace",
    "debugtrace",
];

const MAX_ARRAY_ITEMS: usize = 12;

// ======================== ToolInvocationGuard ========================

pub struct ToolInvocationGuard;

impl ToolInvocationGuard {
    /// 按工具 `input_schema_json` 的 `properties` 白名单清洗参数，剔除内部控制字段 `toolCode`。
    pub fn sanitize_args(args: &Value, input_schema_json: Option<&str>) -> Map<String, Value> {
        let mut out = Map::new();
        let Some(obj) = args.as_object() else {
            return out;
        };

        let allowed_props: Option<HashSet<String>> = input_schema_json
            .and_then(|s| serde_json::from_str::<Value>(s).ok())
            .and_then(|v| {
                v.get("properties")
                    .and_then(Value::as_object)
                    .map(|p| p.keys().cloned().collect())
            });

        for (k, v) in obj {
            if k.eq_ignore_ascii_case("toolCode") || k.eq_ignore_ascii_case("tool_code") {
                continue;
            }
            if let Some(ref allowed) = allowed_props {
                if !allowed.is_empty() && !allowed.contains(k) {
                    continue;
                }
            }
            out.insert(k.clone(), v.clone());
        }
        out
    }

    /// 校验 `input_schema_json` 中声明的 `required` 必填字段，返回缺失字段列表。
    pub fn check_required_args(
        sanitized: &Map<String, Value>,
        input_schema_json: Option<&str>,
    ) -> Vec<String> {
        let required: Vec<String> = input_schema_json
            .and_then(|s| serde_json::from_str::<Value>(s).ok())
            .and_then(|v| {
                v.get("required").and_then(Value::as_array).map(|arr| {
                    arr.iter()
                        .filter_map(Value::as_str)
                        .map(ToString::to_string)
                        .collect()
                })
            })
            .unwrap_or_default();

        required
            .into_iter()
            .filter(|req_key| match sanitized.get(req_key) {
                None | Some(Value::Null) => true,
                Some(Value::String(s)) => s.trim().is_empty(),
                _ => false,
            })
            .collect()
    }

    /// 判断工具执行返回体是否属于失败/降级状态（防止 LLM 误以为调用成功）。
    pub fn is_failure_payload(val: &Value) -> bool {
        let Some(obj) = val.as_object() else {
            return false;
        };
        if let Some(status) = obj.get("status").and_then(Value::as_str) {
            let up = status.trim().to_ascii_uppercase();
            if matches!(
                up.as_str(),
                "FAILED" | "FAILURE" | "ERROR" | "UNAVAILABLE" | "INVALID_ARGUMENT" | "DEGRADED"
            ) {
                return true;
            }
        }
        if let Some(err) = obj.get("error") {
            match err {
                Value::Null | Value::Bool(false) => {}
                Value::String(s) if s.trim().is_empty() => {}
                _ => return true,
            }
        }
        if obj.get("success").and_then(Value::as_bool) == Some(false) {
            return true;
        }
        if obj.get("degraded").and_then(Value::as_bool) == Some(true) {
            return true;
        }
        if let Some(code) = obj.get("code").and_then(Value::as_i64) {
            if code != 200 && code != 0 {
                return true;
            }
        }
        false
    }
}

// ======================== ToolResultTrimmer ========================

pub struct ToolResultTrimmer;

impl ToolResultTrimmer {
    /// 递归剔除噪声字段（向量/堆栈/原始字节）、截断超长数组，并按 UTF-8 安全截断至 `max_bytes`（默认 4KB）。
    pub fn trim_value(value: &Value, max_bytes: usize) -> String {
        let pruned = Self::prune_recursive(value, 0);
        let serialized = serde_json::to_string(&pruned).unwrap_or_else(|_| "{}".to_string());
        Self::truncate_utf8(&serialized, max_bytes)
    }

    fn prune_recursive(val: &Value, depth: usize) -> Value {
        if depth > 8 {
            return Value::String("[truncated_depth]".to_string());
        }
        match val {
            Value::Object(map) => {
                let mut next = Map::new();
                for (k, v) in map {
                    let low = k.to_ascii_lowercase();
                    if NOISY_KEYS.iter().any(|n| low == *n) {
                        continue;
                    }
                    next.insert(k.clone(), Self::prune_recursive(v, depth + 1));
                }
                Value::Object(next)
            }
            Value::Array(arr) => {
                let total = arr.len();
                let mut next: Vec<Value> = arr
                    .iter()
                    .take(MAX_ARRAY_ITEMS)
                    .map(|item| Self::prune_recursive(item, depth + 1))
                    .collect();
                if total > MAX_ARRAY_ITEMS {
                    next.push(Value::String(format!(
                        "...({} more items omitted)",
                        total - MAX_ARRAY_ITEMS
                    )));
                }
                Value::Array(next)
            }
            Value::String(s) if s.len() > 1200 => {
                Value::String(Self::truncate_utf8(s, 1200))
            }
            other => other.clone(),
        }
    }

    pub fn truncate_utf8(s: &str, max_bytes: usize) -> String {
        if s.len() <= max_bytes {
            return s.to_string();
        }
        let suffix = "...[truncated]";
        let budget = max_bytes.saturating_sub(suffix.len());
        let mut end = budget.min(s.len());
        while end > 0 && !s.is_char_boundary(end) {
            end -= 1;
        }
        format!("{}{}", &s[..end], suffix)
    }
}

// ======================== AgentPromptComposer ========================

pub struct AgentPromptComposer;

impl AgentPromptComposer {
    /// 根据当前 Agent 绑定的工具集动态注入提示词片段与 ReAct 协议约束。
    pub fn compose_system_prompt(
        base_prompt: &str,
        tools: &[AiToolRegistry],
        skill_summaries: &[(String, String)],
        cfg: &AiAgentDomainConfig,
    ) -> String {
        let mut parts: Vec<String> = Vec::new();
        parts.push(base_prompt.trim().to_string());

        let tool_codes: HashSet<&str> = tools.iter().map(|t| t.code.as_str()).collect();
        let mut fragments = Vec::new();
        for (k, frag) in &cfg.prompt_fragments {
            if tool_codes.contains(k.as_str()) && !frag.trim().is_empty() {
                fragments.push(format!("- {}", frag.trim()));
            }
        }
        if !fragments.is_empty() {
            parts.push(format!("### 领域工具使用规范\n{}", fragments.join("\n")));
        }

        if !skill_summaries.is_empty() {
            let lines: Vec<String> = skill_summaries
                .iter()
                .map(|(code, desc)| format!("- `{}`: {}", code, desc))
                .collect();
            parts.push(format!(
                "### 可加载技能（需要时通过 load_skill 加载详细 SOP）\n{}",
                lines.join("\n")
            ));
        }

        if !tools.is_empty() {
            let lines: Vec<String> = tools
                .iter()
                .map(|t| {
                    format!(
                        "- `{}` [{}]: {} | schema={}",
                        t.code,
                        t.risk_level,
                        t.description,
                        t.input_schema_json.as_deref().unwrap_or("{}")
                    )
                })
                .collect();
            parts.push(format!("### 可用工具列表\n{}", lines.join("\n")));
        }

        parts.push(
            "### 严格输出协议\n请仅输出合法 JSON 对象，字段如下：\n\
             - `action`: `\"LOAD_SKILL\"` | `\"CALL_TOOL\"` | `\"DELEGATE\"` | `\"FINAL_ANSWER\"` | `\"ASK_USER\"`\n\
             - `thought`: 简短思考过程\n\
             - `skillCode`: 当 action=LOAD_SKILL 时必填\n\
             - `toolCode`: 当 action=CALL_TOOL 时必填\n\
             - `toolArgs`: 当 action=CALL_TOOL 时的参数对象\n\
             - `delegateAgentCode`: 当 action=DELEGATE 时的目标专家智能体编码\n\
             - `delegateTask`: 当 action=DELEGATE 时委派给专家智能体的子任务描述\n\
             - `answer`: 当 action=FINAL_ANSWER 或 ASK_USER 时的回复内容"
                .to_string(),
        );

        parts.join("\n\n")
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn guard_sanitizes_and_checks_required() {
        let schema = r#"{"type":"object","properties":{"query":{"type":"string"},"limit":{"type":"integer"}},"required":["query"]}"#;
        let args = json!({"query": "orders", "toolCode": "bad", "extra": 123});
        let sanitized = ToolInvocationGuard::sanitize_args(&args, Some(schema));
        assert_eq!(sanitized.len(), 1);
        assert_eq!(sanitized.get("query").and_then(Value::as_str), Some("orders"));
        assert!(ToolInvocationGuard::check_required_args(&sanitized, Some(schema)).is_empty());

        let missing = ToolInvocationGuard::check_required_args(&Map::new(), Some(schema));
        assert_eq!(missing, vec!["query".to_string()]);
    }

    #[test]
    fn guard_detects_failure_payloads() {
        assert!(ToolInvocationGuard::is_failure_payload(&json!({"status": "UNAVAILABLE"})));
        assert!(ToolInvocationGuard::is_failure_payload(&json!({"success": false})));
        assert!(ToolInvocationGuard::is_failure_payload(&json!({"code": 500})));
        assert!(ToolInvocationGuard::is_failure_payload(&json!({"error": "timeout"})));
        assert!(!ToolInvocationGuard::is_failure_payload(&json!({"code": 200, "data": []})));
    }

    #[test]
    fn trimmer_prunes_noisy_fields_and_caps_utf8_bytes() {
        let payload = json!({
            "embedding": [0.1, 0.2, 0.3],
            "stackTrace": "long trace",
            "items": (0..20).collect::<Vec<i32>>(),
            "text": "中文测试".repeat(400)
        });
        let trimmed = ToolResultTrimmer::trim_value(&payload, 512);
        assert!(trimmed.len() <= 512);
        assert!(!trimmed.contains("embedding"));
        assert!(!trimmed.contains("stackTrace"));
        assert!(trimmed.contains("more items omitted"));
    }
}
