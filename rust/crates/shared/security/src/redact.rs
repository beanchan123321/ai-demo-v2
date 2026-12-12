//! 统一敏感信息脱敏工具（SSOT，供 `ai-model-gateway`、`ontology-hub`、`data-warehouse` 等域复用）。

use chrono::{Local, NaiveDate};
use once_cell::sync::Lazy;
use regex::Regex;
use std::collections::HashSet;

static API_KEY_PATTERN: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r"(?i)(sk-[a-zA-Z0-9_-]{8,}|AKIA[0-9a-zA-Z]{16}|LTAI[a-zA-Z0-9]{12,}|Bearer\s+[a-zA-Z0-9._-]{16,})")
        .unwrap()
});

static PHONE_CANDIDATE: Lazy<Regex> = Lazy::new(|| Regex::new(r"1[3-9]\d{9}").unwrap());

static ID_CARD_CANDIDATE: Lazy<Regex> = Lazy::new(|| Regex::new(r"\d{17}[0-9Xx]").unwrap());

static PROVINCE_CODES: Lazy<HashSet<&'static str>> = Lazy::new(|| {
    [
        "11", "12", "13", "14", "15", "21", "22", "23", "31", "32", "33", "34", "35", "36", "37",
        "41", "42", "43", "44", "45", "46", "50", "51", "52", "53", "54", "61", "62", "63", "64",
        "65", "71", "81", "82", "91",
    ]
    .into_iter()
    .collect()
});

const ID_CARD_WEIGHTS: [u32; 17] = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2];
const ID_CARD_CHECK_CODES: [char; 11] = ['1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'];

fn has_digit_boundary(text: &str, start: usize, end: usize) -> bool {
    let bytes = text.as_bytes();
    let prev_is_digit = start > 0 && bytes[start - 1].is_ascii_digit();
    let next_is_digit = end < bytes.len() && bytes[end].is_ascii_digit();
    !prev_is_digit && !next_is_digit
}

/// 手机号脱敏：保留前 3 位与后 4 位（严格排除长数字串内部子串）。
pub fn mask_phone(text: &str) -> String {
    if text.is_empty() {
        return String::new();
    }
    let mut out = String::with_capacity(text.len());
    let mut last = 0;
    for m in PHONE_CANDIDATE.find_iter(text) {
        if has_digit_boundary(text, m.start(), m.end()) {
            out.push_str(&text[last..m.start()]);
            let s = m.as_str();
            out.push_str(&s[..3]);
            out.push_str("****");
            out.push_str(&s[7..]);
            last = m.end();
        }
    }
    out.push_str(&text[last..]);
    out
}

/// 密钥脱敏：匹配 `sk-`/`AKIA`/`LTAI`/`Bearer` 并替换为 `[MASKED_SECRET]`。
pub fn mask_api_keys(text: &str) -> String {
    if text.is_empty() {
        return String::new();
    }
    API_KEY_PATTERN
        .replace_all(text, "[MASKED_SECRET]")
        .into_owned()
}

/// 通用短/长密钥脱敏：保留前后少量字符用于识别，中间以 `****` 遮蔽。
pub fn mask_secret(raw: &str) -> String {
    let chars: Vec<char> = raw.trim().chars().collect();
    match chars.len() {
        0 => String::new(),
        1..=4 => "****".to_string(),
        5..=8 => format!("{}****{}", chars[0], chars[chars.len() - 1]),
        _ => {
            let head: String = chars[..4].iter().collect();
            let tail: String = chars[chars.len() - 4..].iter().collect();
            format!("{}****{}", head, tail)
        }
    }
}

/// 居民身份证校验：合法省级区划 + 17 位数字 + 合法出生日期 + GB 11643 校验位（避免误伤 18 位雪花 ID）。
pub fn is_resident_id_card(candidate: &str) -> bool {
    let bytes = candidate.as_bytes();
    if bytes.len() != 18 {
        return false;
    }
    if !PROVINCE_CODES.contains(&candidate[..2]) {
        return false;
    }
    if !bytes[..17].iter().all(u8::is_ascii_digit) {
        return false;
    }
    let check_char = (bytes[17] as char).to_ascii_uppercase();
    if !check_char.is_ascii_digit() && check_char != 'X' {
        return false;
    }
    let Ok(birth) = NaiveDate::parse_from_str(&candidate[6..14], "%Y%m%d") else {
        return false;
    };
    let today = Local::now().date_naive();
    if birth < NaiveDate::from_ymd_opt(1900, 1, 1).unwrap() || birth > today {
        return false;
    }
    let sum: u32 = bytes[..17]
        .iter()
        .enumerate()
        .map(|(i, b)| ((b - b'0') as u32) * ID_CARD_WEIGHTS[i])
        .sum();
    ID_CARD_CHECK_CODES[(sum % 11) as usize] == check_char
}

/// 居民身份证脱敏：保留前 6 位与后 4 位，仅对通过 GB 11643 校验的串生效。
pub fn mask_resident_id_cards(text: &str) -> String {
    if text.is_empty() {
        return String::new();
    }
    let mut out = String::with_capacity(text.len());
    let mut last = 0;
    for m in ID_CARD_CANDIDATE.find_iter(text) {
        if has_digit_boundary(text, m.start(), m.end()) && is_resident_id_card(m.as_str()) {
            out.push_str(&text[last..m.start()]);
            let s = m.as_str();
            out.push_str(&s[..6]);
            out.push_str("********");
            out.push_str(&s[14..]);
            last = m.end();
        }
    }
    out.push_str(&text[last..]);
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn masks_phone_secret_and_id_card() {
        assert_eq!(mask_phone("联系 13812345678 确认"), "联系 138****5678 确认");
        assert_eq!(mask_api_keys("key=sk-abc123456789"), "key=[MASKED_SECRET]");
        assert_eq!(mask_secret("abcdefgh1234"), "abcd****1234");
        assert_eq!(mask_secret("1234"), "****");
        assert!(is_resident_id_card("11010519491231002X"));
        assert!(!is_resident_id_card("180000000000000001"));
    }
}
