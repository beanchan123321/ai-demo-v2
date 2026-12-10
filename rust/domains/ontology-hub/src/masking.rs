//! 本体对象预览与动作回包脱敏器（等价于 Java `OntologyDownstreamClient.maskRow` + `SensitiveTextMasker`）。
//! 复用 `ai_model_gateway::guardrail` 中的手机号、GB 11643 身份证号、API 密钥脱敏，
//! 并补齐邮箱、密钥字段名及可配置段数的 IPv4/IPv6 脱敏。

use crate::config::IpMaskingConfig;
use ai_model_gateway::guardrail::{mask_api_keys, mask_phone, mask_resident_id_cards};
use once_cell::sync::Lazy;
use regex::Regex;
use serde_json::{Map, Value};
use std::collections::HashSet;
use std::net::{Ipv4Addr, Ipv6Addr};

static EMAIL_PATTERN: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"([a-zA-Z0-9._%+-]{1,2})[a-zA-Z0-9._%+-]*(@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,})").unwrap());

static IPV4_PATTERN: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r"\b((?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)(?:\.(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)){3})\b")
        .unwrap()
});

static IPV6_CANDIDATE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"(?i)\b([0-9a-f]{0,4}:){2,7}[0-9a-f]{0,4}\b").unwrap());

const SECRET_FIELD_KEYWORDS: [&str; 9] = [
    "password",
    "passwd",
    "pwd",
    "secret",
    "token",
    "api_key",
    "apikey",
    "private_key",
    "credential",
];

const IP_FIELD_KEYWORDS: [&str; 7] = [
    "ip",
    "ip_addr",
    "ip_address",
    "client_ip",
    "remote_ip",
    "host_ip",
    "src_ip",
];

fn is_secret_field(field_name: &str) -> bool {
    let lower = field_name.trim().to_ascii_lowercase();
    SECRET_FIELD_KEYWORDS.iter().any(|k| lower.contains(k))
}

fn is_ip_field(field_name: &str) -> bool {
    let lower = field_name.trim().to_ascii_lowercase();
    IP_FIELD_KEYWORDS
        .iter()
        .any(|k| lower == *k || lower.ends_with(&format!("_{}", k)) || lower.ends_with("ip"))
}

pub fn mask_email(text: &str) -> String {
    if text.is_empty() {
        return String::new();
    }
    EMAIL_PATTERN.replace_all(text, "${1}***${2}").into_owned()
}

pub fn mask_ipv4_addr(ip: &str, keep_segments: usize) -> String {
    let parts: Vec<&str> = ip.split('.').collect();
    if parts.len() != 4 {
        return ip.to_string();
    }
    let keep = keep_segments.min(4);
    let mut out = Vec::with_capacity(4);
    for (idx, part) in parts.into_iter().enumerate() {
        if idx < keep {
            out.push(part);
        } else {
            out.push("*");
        }
    }
    out.join(".")
}

pub fn mask_ipv6_addr(ip: &str, keep_segments: usize) -> String {
    let Ok(parsed) = ip.parse::<Ipv6Addr>() else {
        return ip.to_string();
    };
    let segs = parsed.segments();
    let keep = keep_segments.min(8);
    let mut out = Vec::with_capacity(8);
    for (idx, seg) in segs.iter().enumerate() {
        if idx < keep {
            out.push(format!("{:x}", seg));
        } else {
            out.push("****".to_string());
        }
    }
    out.join(":")
}

pub fn mask_ip_text(text: &str, cfg: &IpMaskingConfig) -> String {
    if !cfg.enabled || text.is_empty() {
        return text.to_string();
    }
    let v4_masked = IPV4_PATTERN.replace_all(text, |caps: &regex::Captures| {
        let candidate = &caps[1];
        if candidate.parse::<Ipv4Addr>().is_ok() {
            mask_ipv4_addr(candidate, cfg.keep_segments_v4)
        } else {
            candidate.to_string()
        }
    });
    IPV6_CANDIDATE
        .replace_all(&v4_masked, |caps: &regex::Captures| {
            let candidate = &caps[0];
            if candidate.contains(':') && candidate.parse::<Ipv6Addr>().is_ok() {
                mask_ipv6_addr(candidate, cfg.keep_segments_v6)
            } else {
                candidate.to_string()
            }
        })
        .into_owned()
}

pub fn mask_string_value(
    field_name: Option<&str>,
    text: &str,
    rules: &HashSet<String>,
    ip_cfg: &IpMaskingConfig,
) -> String {
    if let Some(fname) = field_name {
        if is_secret_field(fname) {
            return "[MASKED_SECRET]".to_string();
        }
    }
    let mut s = mask_api_keys(text);
    let apply_all = rules.is_empty() || rules.contains("ALL") || rules.contains("DEFAULT");
    if apply_all || rules.contains("PHONE") || rules.contains("MOBILE") {
        s = mask_phone(&s);
    }
    if apply_all || rules.contains("ID_CARD") || rules.contains("IDCARD") {
        s = mask_resident_id_cards(&s);
    }
    if apply_all || rules.contains("EMAIL") {
        s = mask_email(&s);
    }
    let should_mask_ip =
        rules.contains("IP") || field_name.map(is_ip_field).unwrap_or(false);
    if should_mask_ip {
        s = mask_ip_text(&s, ip_cfg);
    }
    s
}

pub fn mask_json_value(
    field_name: Option<&str>,
    val: Value,
    rules: &HashSet<String>,
    ip_cfg: &IpMaskingConfig,
) -> Value {
    match val {
        Value::String(s) => Value::String(mask_string_value(field_name, &s, rules, ip_cfg)),
        Value::Array(arr) => Value::Array(
            arr.into_iter()
                .map(|item| mask_json_value(field_name, item, rules, ip_cfg))
                .collect(),
        ),
        Value::Object(map) => Value::Object(mask_row(map, rules, ip_cfg)),
        other => {
            if let Some(fname) = field_name {
                if is_secret_field(fname) && !other.is_null() {
                    return Value::String("[MASKED_SECRET]".to_string());
                }
            }
            other
        }
    }
}

pub fn mask_row(
    row: Map<String, Value>,
    rules: &HashSet<String>,
    ip_cfg: &IpMaskingConfig,
) -> Map<String, Value> {
    let mut out = Map::with_capacity(row.len());
    for (k, v) in row {
        let masked = mask_json_value(Some(&k), v, rules, ip_cfg);
        out.insert(k, masked);
    }
    out
}

pub fn normalize_rule_codes(raw_json: Option<&str>) -> HashSet<String> {
    let Some(s) = raw_json.map(str::trim).filter(|s| !s.is_empty()) else {
        return HashSet::new();
    };
    serde_json::from_str::<Vec<String>>(s)
        .unwrap_or_default()
        .into_iter()
        .map(|r| r.trim().to_ascii_uppercase())
        .filter(|r| !r.is_empty())
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn mask_row_handles_phone_email_secret_and_ip() {
        let rules: HashSet<String> = ["PHONE", "EMAIL", "ID_CARD", "IP"]
            .into_iter()
            .map(String::from)
            .collect();
        let ip_cfg = IpMaskingConfig {
            enabled: true,
            keep_segments_v4: 2,
            keep_segments_v6: 2,
        };
        let row: Map<String, Value> = serde_json::from_value(json!({
            "phone": "13812345678",
            "email": "alice.wang@example.com",
            "api_key": "raw-value",
            "client_ip": "192.168.10.25",
            "ipv6": "2001:0db8:85a3:0000:0000:8a2e:0370:7334",
            "id_card": "11010519491231002X",
            "snowflake_id": "191234567890123456"
        }))
        .unwrap();

        let masked = mask_row(row, &rules, &ip_cfg);
        assert_eq!(masked["phone"], "138****5678");
        assert_eq!(masked["email"], "al***@example.com");
        assert_eq!(masked["api_key"], "[MASKED_SECRET]");
        assert_eq!(masked["client_ip"], "192.168.*.*");
        assert_eq!(masked["ipv6"], "2001:db8:****:****:****:****:****:****");
        assert_eq!(masked["id_card"], "110105********002X");
        assert_eq!(masked["snowflake_id"], "191234567890123456");
    }
}
