//! 自然语言问数解析器（1:1 迁移自 Java `DatasetQuestionParser`）。
//!
//! 负责从中文/英文自然语言问题中确定性地提取：
//! - 意图分类（计数/趋势/明细/按人分布/字段解释/通用）
//! - 时间范围（今天/昨天/前天/近N天/本周/上周/本月/上月/绝对日期 YYYY-MM-DD / M月D日）
//! - 过滤条件（`字段 = / != / > / >= / < / <= / 包含 值`）与枚举值映射
//! - 数据集 Schema Card 字段语义角色推断（时间列、用户列、结果状态列、模块列）。

use chrono::{Datelike, Duration, NaiveDate};
use once_cell::sync::Lazy;
use regex::Regex;
use serde::{Deserialize, Serialize};
use serde_json::{json, Map, Value};
use std::collections::BTreeMap;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Intent {
    Count,
    Trend,
    Breakdown,
    List,
    FieldExplain,
    General,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TimeScope {
    pub day: Option<NaiveDate>,
    pub recent_days: i64,
    pub by_day: bool,
    pub range_start: Option<NaiveDate>,
    pub range_end: Option<NaiveDate>,
}

impl TimeScope {
    pub fn none() -> Self {
        Self::default()
    }

    pub fn has_day(&self) -> bool {
        self.day.is_some()
    }

    pub fn has_recent(&self) -> bool {
        self.recent_days > 0
    }

    pub fn has_range(&self) -> bool {
        self.range_start.is_some() || self.range_end.is_some()
    }

    pub fn start_day(&self) -> Option<NaiveDate> {
        self.range_start.or(self.day)
    }

    pub fn end_day(&self) -> Option<NaiveDate> {
        self.range_end.or(self.day)
    }

    pub fn is_single_day(&self) -> bool {
        match (self.start_day(), self.end_day()) {
            (Some(s), Some(e)) => s == e,
            _ => false,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct QuestionShape {
    pub intent: Intent,
    pub scope: TimeScope,
    pub person_breakdown: bool,
}

impl QuestionShape {
    pub fn count_intent(&self) -> bool {
        matches!(self.intent, Intent::Count | Intent::Trend | Intent::Breakdown)
    }

    /// 判断是否具有明确的问数/指标统计特征。
    pub fn is_analytical(&self) -> bool {
        self.count_intent()
            || self.scope.has_day()
            || self.scope.has_recent()
            || self.scope.has_range()
            || self.person_breakdown
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Condition {
    pub subject: String,
    pub op: String,
    pub value: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ResolvedFilter {
    pub column: String,
    pub label: String,
    pub filter: Value,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FilterResolution {
    pub filters: Vec<ResolvedFilter>,
    pub unresolved: Vec<Condition>,
}

impl FilterResolution {
    pub fn fully_resolved(&self) -> bool {
        self.unresolved.is_empty()
    }

    pub fn describe(&self) -> String {
        self.filters
            .iter()
            .map(|f| format!("{}={}", f.label, f.filter))
            .collect::<Vec<_>>()
            .join(", ")
    }
}

static RE_ISO_DATE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"(\d{4})[-/年](\d{1,2})[-/月](\d{1,2})日?").unwrap());
static RE_MONTH_DAY: Lazy<Regex> = Lazy::new(|| Regex::new(r"(\d{1,2})月(\d{1,2})[日号]?").unwrap());
static RE_RECENT_DAYS: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"(?:最近|近|过去)\s*(\d{1,3})\s*(?:天|日)").unwrap());
static RE_CONDITION: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r"([\p{Han}A-Za-z0-9_]+)\s*(>=|<=|!=|<>|=|>|<|等于|不等于|大于等于|小于等于|大于|小于|包含|为|是)\s*([^\s，,。;；、]+)")
        .unwrap()
});

pub fn is_field_explanation_question(question: &str) -> bool {
    let q = question.trim();
    ["字段", "含义", "什么意思", "有哪些列", "表结构", "schema"]
        .iter()
        .any(|kw| q.to_ascii_lowercase().contains(kw))
}

pub fn analyze(question: &str, today: NaiveDate) -> QuestionShape {
    let q = question.trim();
    if is_field_explanation_question(q) {
        return QuestionShape {
            intent: Intent::FieldExplain,
            scope: TimeScope::none(),
            person_breakdown: false,
        };
    }
    let by_day = ["按天", "每日", "每天", "趋势", "日趋势", "逐日"]
        .iter()
        .any(|k| q.contains(k));
    let person_breakdown = ["按人", "每人", "各用户", "各员工", "按用户", "谁"]
        .iter()
        .any(|k| q.contains(k));
    let scope = resolve_time_scope(q, today, by_day);

    let intent = if by_day {
        Intent::Trend
    } else if person_breakdown
        || ["分布", "占比", "分组", "按部门", "按类型", "按状态", "排名", "排行", "top"]
            .iter()
            .any(|k| q.to_ascii_lowercase().contains(k))
    {
        Intent::Breakdown
    } else if [
        "多少", "总数", "总计", "合计", "统计", "汇总", "平均", "最大", "最小", "次数", "笔数",
        "金额", "销售额", "收入", "利润", "率", "count", "sum", "avg",
    ]
    .iter()
    .any(|k| q.to_ascii_lowercase().contains(k))
    {
        Intent::Count
    } else if ["明细", "列表", "查看", "查询", "列出", "展示", "记录"]
        .iter()
        .any(|k| q.contains(k))
    {
        Intent::List
    } else {
        Intent::General
    };

    QuestionShape {
        intent,
        scope,
        person_breakdown,
    }
}

pub fn resolve_time_scope(question: &str, today: NaiveDate, by_day: bool) -> TimeScope {
    let q = question.trim();
    if let Some(d) = parse_day(q, today) {
        return TimeScope {
            day: Some(d),
            recent_days: 0,
            by_day,
            range_start: Some(d),
            range_end: Some(d),
        };
    }

    let recent = parse_recent_days(q, 0);
    if recent > 0 {
        let start = today - Duration::days(recent.saturating_sub(1));
        return TimeScope {
            day: None,
            recent_days: recent,
            by_day,
            range_start: Some(start),
            range_end: Some(today),
        };
    }

    if q.contains("本周") || q.contains("这周") {
        let wd = i64::from(today.weekday().num_days_from_monday());
        let start = today - Duration::days(wd);
        return TimeScope {
            day: None,
            recent_days: 0,
            by_day,
            range_start: Some(start),
            range_end: Some(today),
        };
    }
    if q.contains("上周") {
        let wd = i64::from(today.weekday().num_days_from_monday());
        let this_mon = today - Duration::days(wd);
        return TimeScope {
            day: None,
            recent_days: 0,
            by_day,
            range_start: Some(this_mon - Duration::days(7)),
            range_end: Some(this_mon - Duration::days(1)),
        };
    }
    if q.contains("本月") || q.contains("这个月") {
        if let Some(start) = NaiveDate::from_ymd_opt(today.year(), today.month(), 1) {
            return TimeScope {
                day: None,
                recent_days: 0,
                by_day,
                range_start: Some(start),
                range_end: Some(today),
            };
        }
    }
    if q.contains("上月") || q.contains("上个月") {
        let (y, m) = if today.month() == 1 {
            (today.year() - 1, 12)
        } else {
            (today.year(), today.month() - 1)
        };
        if let (Some(start), Some(this_first)) = (
            NaiveDate::from_ymd_opt(y, m, 1),
            NaiveDate::from_ymd_opt(today.year(), today.month(), 1),
        ) {
            return TimeScope {
                day: None,
                recent_days: 0,
                by_day,
                range_start: Some(start),
                range_end: Some(this_first - Duration::days(1)),
            };
        }
    }

    TimeScope {
        day: None,
        recent_days: 0,
        by_day,
        range_start: None,
        range_end: None,
    }
}

pub fn parse_recent_days(question: &str, fallback: i64) -> i64 {
    if let Some(caps) = RE_RECENT_DAYS.captures(question) {
        if let Ok(n) = caps[1].parse::<i64>() {
            if n > 0 {
                return n.min(365);
            }
        }
    }
    if question.contains("近一周") || question.contains("最近一周") {
        return 7;
    }
    if question.contains("近一月") || question.contains("最近一个月") || question.contains("近30天") {
        return 30;
    }
    fallback
}

pub fn parse_day(question: &str, today: NaiveDate) -> Option<NaiveDate> {
    if question.contains("今天") || question.contains("今日") || question.contains("当天") {
        return Some(today);
    }
    if question.contains("昨天") || question.contains("昨日") {
        return Some(today - Duration::days(1));
    }
    if question.contains("前天") {
        return Some(today - Duration::days(2));
    }
    if let Some(caps) = RE_ISO_DATE.captures(question) {
        let y: i32 = caps[1].parse().ok()?;
        let m: u32 = caps[2].parse().ok()?;
        let d: u32 = caps[3].parse().ok()?;
        return NaiveDate::from_ymd_opt(y, m, d);
    }
    if let Some(caps) = RE_MONTH_DAY.captures(question) {
        let m: u32 = caps[1].parse().ok()?;
        let d: u32 = caps[2].parse().ok()?;
        return NaiveDate::from_ymd_opt(today.year(), m, d);
    }
    None
}

pub fn normalize_op(raw_op: &str) -> &'static str {
    match raw_op.trim() {
        "=" | "等于" | "为" | "是" => "EQ",
        "!=" | "<>" | "不等于" => "NE",
        ">" | "大于" => "GT",
        ">=" | "大于等于" => "GTE",
        "<" | "小于" => "LT",
        "<=" | "小于等于" => "LTE",
        "包含" => "LIKE",
        _ => "EQ",
    }
}

pub fn extract_conditions(question: &str) -> Vec<Condition> {
    let mut out = Vec::new();
    for caps in RE_CONDITION.captures_iter(question) {
        let subject = caps[1].trim().to_string();
        let op = normalize_op(&caps[2]).to_string();
        let value = caps[3]
            .trim()
            .trim_matches(|c| c == '"' || c == '\'' || c == '「' || c == '」')
            .to_string();
        if !subject.is_empty() && !value.is_empty() {
            out.push(Condition { subject, op, value });
        }
    }
    out
}

pub fn field_label(field: &Value) -> String {
    for k in ["label", "alias", "comment", "name", "originName", "columnName"] {
        if let Some(s) = field.get(k).and_then(Value::as_str).map(str::trim) {
            if !s.is_empty() {
                return s.to_string();
            }
        }
    }
    String::new()
}

pub fn field_column(field: &Value) -> String {
    for k in ["originName", "columnName", "name", "field"] {
        if let Some(s) = field.get(k).and_then(Value::as_str).map(str::trim) {
            if !s.is_empty() {
                return s.to_string();
            }
        }
    }
    String::new()
}

pub fn enum_dictionary(field: &Value) -> BTreeMap<String, String> {
    let mut dict = BTreeMap::new();
    if let Some(obj) = field
        .get("enumMap")
        .or_else(|| field.get("dictMapping"))
        .and_then(Value::as_object)
    {
        for (k, v) in obj {
            if let Some(lbl) = v.as_str() {
                dict.insert(k.trim().to_string(), lbl.trim().to_string());
            }
        }
    }
    dict
}

pub fn resolve_enum_value(field: &Value, raw_value: &str) -> String {
    let target = raw_value.trim();
    let dict = enum_dictionary(field);
    if dict.contains_key(target) {
        return target.to_string();
    }
    for (k, v) in &dict {
        if v.eq_ignore_ascii_case(target) {
            return k.clone();
        }
    }
    let target_low = target.to_ascii_lowercase();
    let mut best: Option<(&str, usize)> = None;
    for (k, v) in &dict {
        let v_low = v.to_ascii_lowercase();
        if !v_low.is_empty() && (target_low.starts_with(&v_low) || target_low.contains(&v_low)) {
            let len = v_low.len();
            if best.is_none_or(|(_, b_len)| len > b_len) {
                best = Some((k.as_str(), len));
            }
        }
    }
    if let Some((k, _)) = best {
        return k.to_string();
    }
    target.to_string()
}

pub fn match_field<'a>(card: &'a Value, subject: &str) -> Option<&'a Value> {
    let subj = subject.trim().to_ascii_lowercase();
    if subj.is_empty() {
        return None;
    }
    let fields = card.get("fields").and_then(Value::as_array)?;
    // 精确匹配列名/别名/注释
    for f in fields {
        for k in ["originName", "columnName", "name", "label", "alias", "comment"] {
            if let Some(s) = f.get(k).and_then(Value::as_str) {
                if s.trim().to_ascii_lowercase() == subj {
                    return Some(f);
                }
            }
        }
    }
    // 包含匹配
    for f in fields {
        for k in ["label", "alias", "comment", "originName", "name"] {
            if let Some(s) = f.get(k).and_then(Value::as_str) {
                let low = s.trim().to_ascii_lowercase();
                if !low.is_empty() && (low.contains(&subj) || subj.contains(&low)) {
                    return Some(f);
                }
            }
        }
    }
    None
}

pub fn resolve_filters(card: &Value, question: &str) -> FilterResolution {
    let conds = extract_conditions(question);
    let mut filters = Vec::new();
    let mut unresolved = Vec::new();
    for c in conds {
        if let Some(field) = match_field(card, &c.subject) {
            let col = field_column(field);
            let resolved_val = resolve_enum_value(field, &c.value);
            let mut m = Map::new();
            m.insert("field".to_string(), json!(col));
            m.insert("op".to_string(), json!(c.op));
            m.insert("value".to_string(), json!(resolved_val));
            filters.push(ResolvedFilter {
                column: col,
                label: field_label(field),
                filter: Value::Object(m),
            });
        } else {
            unresolved.push(c);
        }
    }
    FilterResolution { filters, unresolved }
}

pub fn infer_time_field(card: &Value) -> Option<String> {
    let fields = card.get("fields").and_then(Value::as_array)?;
    for f in fields {
        if f.get("semanticRole")
            .and_then(Value::as_str)
            .is_some_and(|r| r.eq_ignore_ascii_case("TIME"))
        {
            let col = field_column(f);
            if !col.is_empty() {
                return Some(col);
            }
        }
    }
    for kw in ["create_time", "created_at", "event_time", "order_time", "dt", "date", "time"] {
        for f in fields {
            let col = field_column(f);
            if col.to_ascii_lowercase().contains(kw) {
                return Some(col);
            }
        }
    }
    None
}

pub fn find_user_field(card: &Value) -> Option<String> {
    let fields = card.get("fields").and_then(Value::as_array)?;
    for kw in ["username", "user_name", "operator", "user_id", "create_by"] {
        for f in fields {
            let col = field_column(f);
            if col.to_ascii_lowercase().contains(kw) {
                return Some(col);
            }
        }
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_chinese_time_scopes_and_intents() {
        let today = NaiveDate::from_ymd_opt(2026, 12, 11).unwrap();
        let s1 = analyze("统计近7天按天订单总额趋势", today);
        assert_eq!(s1.intent, Intent::Trend);
        assert_eq!(s1.scope.recent_days, 7);
        assert_eq!(
            s1.scope.start_day(),
            Some(NaiveDate::from_ymd_opt(2026, 12, 5).unwrap())
        );

        let s2 = analyze("昨天各用户登录次数分布", today);
        assert_eq!(s2.intent, Intent::Breakdown);
        assert!(s2.person_breakdown);
        assert_eq!(
            s2.scope.day,
            Some(NaiveDate::from_ymd_opt(2026, 12, 10).unwrap())
        );
    }

    #[test]
    fn extracts_conditions_and_resolves_enum_filters() {
        let card = json!({
            "fields": [
                {
                    "originName": "order_status",
                    "label": "状态",
                    "enumMap": { "1": "已支付", "0": "未支付" }
                }
            ]
        });
        let res = resolve_filters(&card, "查询状态等于已支付的订单");
        assert!(res.fully_resolved());
        assert_eq!(res.filters.len(), 1);
        assert_eq!(res.filters[0].column, "order_status");
        assert_eq!(res.filters[0].filter["value"], json!("1"));
    }
}
