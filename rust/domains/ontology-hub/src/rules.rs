//! 动作漂移规则与槽位解析器（等价于 Java `ActionDriftRules` + `ActionSlotResolver`）。

use crate::models::{parse_string_list_json, OntAction};
use once_cell::sync::Lazy;
use regex::Regex;
use serde_json::{Map, Value};
use std::collections::{HashMap, HashSet};

static PATH_PLACEHOLDER: Lazy<Regex> = Lazy::new(|| Regex::new(r"\{([a-zA-Z0-9_.-]+)\}").unwrap());

const VALID_HTTP_METHODS: [&str; 5] = ["GET", "POST", "PUT", "PATCH", "DELETE"];

/// 动作漂移校验结果（`status = "OK" | "DRIFTED"`）。
#[derive(Debug, Clone)]
pub struct ActionDriftResult {
    pub drifted: bool,
    pub reasons: Vec<String>,
}

/// 静态校验动作配置的完整性与合法性（等价于 Java `ActionDriftRules.evaluate`）。
pub fn evaluate_action_drift(action: &OntAction, service_resolvable: bool) -> ActionDriftResult {
    let mut reasons = Vec::new();
    let target_type = action.target_type.trim().to_ascii_uppercase();
    if target_type != "TOOL" && target_type != "SKILL" {
        reasons.push(format!(
            "不支持的 targetType: {}（仅支持 TOOL / SKILL）",
            action.target_type
        ));
    }

    let mut mapped_keys = HashSet::new();
    if let Some(raw_map) = action.param_mapping_json.as_deref().map(str::trim) {
        if !raw_map.is_empty() {
            match serde_json::from_str::<HashMap<String, Value>>(raw_map) {
                Ok(m) => {
                    for (k, v) in m {
                        mapped_keys.insert(k.trim().to_string());
                        if let Some(s) = v.as_str() {
                            mapped_keys.insert(s.trim().to_string());
                        }
                    }
                }
                Err(_) => {
                    reasons.push("paramMappingJson 不是合法 JSON 对象".to_string());
                }
            }
        }
    }

    let mut slot_set = HashSet::new();
    if let Some(raw_slots) = action.required_slots.as_deref().map(str::trim) {
        if !raw_slots.is_empty() {
            match serde_json::from_str::<Vec<String>>(raw_slots) {
                Ok(list) => {
                    for s in list {
                        let t = s.trim();
                        if !t.is_empty() {
                            slot_set.insert(t.to_string());
                        }
                    }
                }
                Err(_) => {
                    reasons.push("requiredSlots 不是合法 JSON 字符串数组".to_string());
                }
            }
        }
    }

    let target_service = action.target_service.as_deref().map(str::trim).unwrap_or("");
    let endpoint_path = action.endpoint_path.as_deref().map(str::trim).unwrap_or("");
    let is_direct_rest = target_type == "TOOL" && (!target_service.is_empty() || !endpoint_path.is_empty());

    if is_direct_rest {
        if target_service.is_empty() {
            reasons.push("直连 REST 动作缺少 targetService".to_string());
        } else if !service_resolvable {
            reasons.push(format!("无法解析下游服务地址: {}", target_service));
        }

        if endpoint_path.is_empty() || !endpoint_path.starts_with('/') {
            reasons.push(format!(
                "直连 REST 动作 endpointPath 必须以 '/' 开头: {}",
                endpoint_path
            ));
        } else {
            for caps in PATH_PLACEHOLDER.captures_iter(endpoint_path) {
                let placeholder = &caps[1];
                if !mapped_keys.contains(placeholder) && !slot_set.contains(placeholder) {
                    reasons.push(format!(
                        "路径占位符 {{{}}} 未在 paramMappingJson 或 requiredSlots 中声明",
                        placeholder
                    ));
                }
            }
        }

        let method = action
            .http_method
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or("POST")
            .to_ascii_uppercase();
        if !VALID_HTTP_METHODS.contains(&method.as_str()) {
            reasons.push(format!("不支持的 httpMethod: {}", method));
        }
    }

    ActionDriftResult {
        drifted: !reasons.is_empty(),
        reasons,
    }
}

/// 槽位解析输出。
#[derive(Debug, Clone)]
pub struct ResolvedSlots {
    pub mapped_params: Map<String, Value>,
    pub missing_slots: Vec<String>,
}

/// 解析动作参数映射、自动回填 `objectIds` 到主键目标字段并检查必填槽位（等价于 `ActionSlotResolver`）。
pub fn resolve_action_slots(
    action: &OntAction,
    raw_params: Option<&HashMap<String, Value>>,
    object_ids: Option<&[String]>,
    primary_key_fields: &HashSet<String>,
) -> ResolvedSlots {
    let input = raw_params.cloned().unwrap_or_default();
    let mut mapped = Map::new();

    // 1. 解析 paramMappingJson（inputKey -> targetKey）
    let mut mapping: HashMap<String, String> = HashMap::new();
    if let Some(raw_map) = action.param_mapping_json.as_deref().map(str::trim) {
        if !raw_map.is_empty() {
            if let Ok(obj) = serde_json::from_str::<HashMap<String, Value>>(raw_map) {
                for (k, v) in obj {
                    if let Some(target_key) = v.as_str().map(str::trim).filter(|s| !s.is_empty()) {
                        mapping.insert(k.trim().to_string(), target_key.to_string());
                    }
                }
            }
        }
    }

    // 2. 执行参数映射；未在映射表中的输入参数透传
    for (k, v) in &input {
        let target_key = mapping.get(k).cloned().unwrap_or_else(|| k.clone());
        mapped.insert(target_key, v.clone());
    }

    // 3. 仅当目标键命中对象主标识字段（primaryKeyField 或显式 objectIds/objectId/id）时回填 objectIds
    let clean_ids: Vec<String> = object_ids
        .unwrap_or(&[])
        .iter()
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .collect();
    if !clean_ids.is_empty() {
        let normalized_pks: HashSet<String> = primary_key_fields
            .iter()
            .map(|s| s.trim().to_ascii_lowercase())
            .filter(|s| !s.is_empty())
            .collect();

        // 查找映射到主标识的目标键
        let mut identity_targets: Vec<String> = Vec::new();
        for target_key in mapping.values() {
            let lower = target_key.to_ascii_lowercase();
            if normalized_pks.contains(&lower)
                || lower == "objectids"
                || lower == "object_ids"
                || lower == "objectid"
                || lower == "object_id"
                || lower == "ids"
            {
                identity_targets.push(target_key.clone());
            }
        }
        // 也检查 requiredSlots 中的主标识槽位
        let required_slots = parse_string_list_json(action.required_slots.as_deref());
        for slot in &required_slots {
            let lower = slot.to_ascii_lowercase();
            if (normalized_pks.contains(&lower)
                || lower == "objectids"
                || lower == "object_ids"
                || lower == "objectid"
                || lower == "object_id"
                || lower == "ids")
                && !identity_targets.contains(slot)
            {
                identity_targets.push(slot.clone());
            }
        }

        for target in identity_targets {
            if !mapped.contains_key(&target) || is_value_empty(mapped.get(&target)) {
                let lower = target.to_ascii_lowercase();
                if lower.ends_with('s') || clean_ids.len() > 1 {
                    mapped.insert(
                        target,
                        Value::Array(clean_ids.iter().cloned().map(Value::String).collect()),
                    );
                } else if let Some(first) = clean_ids.first() {
                    mapped.insert(target, Value::String(first.clone()));
                }
            }
        }
    }

    // 4. 校验必填槽位（空字符串 / 空数组 / 空对象 / null 均视为缺失）
    let required_slots = parse_string_list_json(action.required_slots.as_deref());
    let mut missing_slots = Vec::new();
    for slot in required_slots {
        let val = mapped.get(&slot);
        if is_value_empty(val) {
            missing_slots.push(slot);
        }
    }

    ResolvedSlots {
        mapped_params: mapped,
        missing_slots,
    }
}

pub fn is_value_empty(v: Option<&Value>) -> bool {
    match v {
        None | Some(Value::Null) => true,
        Some(Value::String(s)) => s.trim().is_empty(),
        Some(Value::Array(a)) => a.is_empty(),
        Some(Value::Object(m)) => m.is_empty(),
        _ => false,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn sample_action() -> OntAction {
        OntAction {
            id: 1,
            tenant_id: 1,
            class_id: 10,
            action_code: "restart_node".to_string(),
            action_name: "重启节点".to_string(),
            aliases_json: None,
            description: None,
            target_type: "TOOL".to_string(),
            target_code: "restart_node".to_string(),
            target_service: Some("monitor-service".to_string()),
            http_method: Some("POST".to_string()),
            endpoint_path: Some("/api/monitor/nodes/{nodeId}/restart".to_string()),
            param_mapping_json: Some(r#"{"node":"nodeId","why":"reason"}"#.to_string()),
            required_perm_code: Some("monitor:node:restart".to_string()),
            require_approval: Some(1),
            risk_level: Some("HIGH".to_string()),
            requires_confirmation: Some(1),
            confusable_with: None,
            required_slots: Some(r#"["nodeId","reason"]"#.to_string()),
            drift_status: None,
            enabled: Some(1),
            created_at: None,
            updated_at: None,
        }
    }

    #[test]
    fn drift_rule_validates_placeholders_and_method() {
        let act = sample_action();
        assert!(!evaluate_action_drift(&act, true).drifted);
        assert!(evaluate_action_drift(&act, false).drifted);

        let mut bad = act.clone();
        bad.endpoint_path = Some("/api/monitor/{unknown}/restart".to_string());
        let res = evaluate_action_drift(&bad, true);
        assert!(res.drifted);
        assert!(res.reasons.iter().any(|r| r.contains("unknown")));
    }

    #[test]
    fn slot_resolver_maps_and_fills_primary_key_only() {
        let act = sample_action();
        let pks: HashSet<String> = ["nodeId".to_string()].into_iter().collect();
        let mut params = HashMap::new();
        params.insert("why".to_string(), json!("  "));
        let res = resolve_action_slots(&act, Some(&params), Some(&["n-01".to_string()]), &pks);
        assert_eq!(res.mapped_params["nodeId"], "n-01");
        // 空白字符串应判定为缺失槽位
        assert_eq!(res.missing_slots, vec!["reason".to_string()]);
    }
}
