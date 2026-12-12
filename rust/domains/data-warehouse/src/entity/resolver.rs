//! `EntityResolver`：数据集实体映射快照缓存、纯函数文本规范化/相似度计算、
//! 统一过滤构建（P0）与内层投影 CASE 改写器（P1）。

use crate::config::DataWarehouseDomainConfig;
use crate::entity::model::{
    DwEntity, DwEntityAlias, DwEntityFieldBinding, DwEntityType, EntityResolveCandidate,
    NormalizeRule,
};
use crate::models::FilterSpec;
use crate::sql_guard::BiSqlValidator;
use gateway_kernel::GatewayError;
use moka::future::Cache;
use serde_json::Value;
use sqlx::{MySql, MySqlPool, QueryBuilder};
use std::collections::{BTreeSet, HashMap, HashSet};
use std::sync::Arc;
use std::time::Duration;

// ======================== Text Normalization & Bigram Jaccard ========================

/// 全角字符转半角（含全角空格 U+3000 与 ASCII 全角段 U+FF01..=U+FF5E）。
pub fn fullwidth_to_halfwidth(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for ch in s.chars() {
        match ch {
            '\u{3000}' => out.push(' '),
            '\u{FF01}'..='\u{FF5E}' => {
                if let Some(hw) = char::from_u32(ch as u32 - 0xFEE0) {
                    out.push(hw);
                } else {
                    out.push(ch);
                }
            }
            _ => out.push(ch),
        }
    }
    out
}

/// 剥离成对中英文括号及其内部内容，如 `国家电网（总部）` -> `国家电网`。
pub fn strip_bracket_content(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    let mut depth = 0usize;
    for ch in s.chars() {
        match ch {
            '(' | '（' | '[' | '【' => depth += 1,
            ')' | '）' | ']' | '】' => depth = depth.saturating_sub(1),
            _ if depth == 0 => out.push(ch),
            _ => {}
        }
    }
    out
}

/// 按 `dw_entity_type.normalize_rule` 规范化原始字符串（仅用于候选召回与过滤宽松匹配）。
pub fn normalize_entity_text(raw: &str, rule: Option<&NormalizeRule>) -> String {
    let default_rule = NormalizeRule::default();
    let r = rule.unwrap_or(&default_rule);

    let mut s = if r.fullwidth_to_halfwidth {
        fullwidth_to_halfwidth(raw)
    } else {
        raw.to_string()
    };

    if r.strip_brackets {
        s = strip_bracket_content(&s);
    }

    if r.trim {
        s = s.split_whitespace().collect::<Vec<_>>().join(" ");
    }

    if r.lowercase {
        s = s.to_lowercase();
    }

    if !r.strip_suffixes.is_empty() {
        let mut suffixes: Vec<String> = r
            .strip_suffixes
            .iter()
            .map(|sf| {
                let mut v = if r.fullwidth_to_halfwidth {
                    fullwidth_to_halfwidth(sf)
                } else {
                    sf.clone()
                };
                if r.lowercase {
                    v = v.to_lowercase();
                }
                v.trim().to_string()
            })
            .filter(|sf| !sf.is_empty())
            .collect();
        // 按字符长度降序匹配，优先去掉更长后缀（如先去“有限责任公司”再去“公司”）
        suffixes.sort_by_key(|a| std::cmp::Reverse(a.chars().count()));

        let mut changed = true;
        while changed {
            changed = false;
            let trimmed = s.trim();
            for sf in &suffixes {
                if let Some(prefix) = trimmed.strip_suffix(sf.as_str()) {
                    let next = prefix.trim();
                    if !next.is_empty() {
                        s = next.to_string();
                        changed = true;
                        break;
                    }
                }
            }
        }
    }

    // 规范化键移除内部多余空白与常见标点连接符
    let cleaned: String = s
        .chars()
        .filter(|c| !c.is_whitespace() && !matches!(c, '-' | '_' | '·' | '.' | ',' | '，' | '、'))
        .collect();
    if cleaned.is_empty() {
        raw.trim().to_lowercase()
    } else {
        cleaned
    }
}

/// 字符 2-gram Jaccard 相似度（0.0..=1.0，不引入额外依赖）。
pub fn bigram_jaccard(a: &str, b: &str) -> f64 {
    let ca: Vec<char> = a.chars().filter(|c| !c.is_whitespace()).collect();
    let cb: Vec<char> = b.chars().filter(|c| !c.is_whitespace()).collect();
    if ca.is_empty() || cb.is_empty() {
        return 0.0;
    }
    if ca == cb {
        return 1.0;
    }
    if ca.len() < 2 || cb.len() < 2 {
        return 0.0;
    }
    let set_a: HashSet<(char, char)> = ca.windows(2).map(|w| (w[0], w[1])).collect();
    let set_b: HashSet<(char, char)> = cb.windows(2).map(|w| (w[0], w[1])).collect();
    let inter = set_a.intersection(&set_b).count() as f64;
    let union = set_a.union(&set_b).count() as f64;
    if union == 0.0 {
        0.0
    } else {
        inter / union
    }
}

pub fn parse_normalize_rule(raw: Option<&str>) -> NormalizeRule {
    raw.map(str::trim)
        .filter(|s| !s.is_empty())
        .and_then(|s| serde_json::from_str::<NormalizeRule>(s).ok())
        .unwrap_or_default()
}

// ======================== Mapping Snapshot ========================

#[derive(Debug, Clone, Default)]
pub struct DatasetEntityMap {
    /// field_name(小写) -> 字段映射
    pub fields: HashMap<String, FieldEntityMap>,
    pub version: i64,
}

impl DatasetEntityMap {
    pub fn is_empty(&self) -> bool {
        self.fields.is_empty()
    }

    pub fn get_field(&self, field_name: &str) -> Option<&FieldEntityMap> {
        self.fields.get(&field_name.trim().to_ascii_lowercase())
    }
}

#[derive(Debug, Clone)]
pub struct FieldEntityMap {
    pub type_id: i64,
    pub type_code: String,
    pub type_name: String,
    pub normalize_rule: NormalizeRule,
    /// 原始别名 -> 标准名
    pub alias_to_canonical: HashMap<String, String>,
    /// 标准名 -> 全部已确认原始别名（含标准名本身，已去重排序）
    pub canonical_to_aliases: HashMap<String, Vec<String>>,
    /// 规范化文本 -> 标准名（用于过滤值宽松匹配）
    pub normalized_to_canonical: HashMap<String, String>,
}

impl FieldEntityMap {
    pub fn total_confirmed_aliases(&self) -> usize {
        self.alias_to_canonical.len()
    }

    /// 把用户输入的过滤值解析为标准实体名：优先精确命中原始别名，其次走规范化文本宽松匹配。
    pub fn resolve_to_canonical(&self, raw: &str) -> Option<&str> {
        if let Some(c) = self.alias_to_canonical.get(raw) {
            return Some(c.as_str());
        }
        let trimmed = raw.trim();
        if let Some(c) = self.alias_to_canonical.get(trimmed) {
            return Some(c.as_str());
        }
        let norm = normalize_entity_text(trimmed, Some(&self.normalize_rule));
        self.normalized_to_canonical.get(&norm).map(String::as_str)
    }

    /// 将单个过滤值展开为对应标准实体的全部已确认别名集合；未命中返回 `None`。
    pub fn expand_value(&self, raw: &str) -> Option<Vec<String>> {
        let canonical = self.resolve_to_canonical(raw)?;
        self.canonical_to_aliases.get(canonical).cloned()
    }

    /// 针对 LIKE / CONTAINS，找出标准名或任一已确认别名包含 keyword（大小写不敏感）的实体，
    /// 返回这些实体的全部已确认别名并集（已去重排序）。
    pub fn expand_like_keyword(&self, keyword: &str) -> Vec<String> {
        let kw = keyword.trim().to_lowercase();
        if kw.is_empty() {
            return Vec::new();
        }
        let mut matched_canonicals: HashSet<&str> = HashSet::new();
        for (canonical, aliases) in &self.canonical_to_aliases {
            if canonical.to_lowercase().contains(&kw)
                || aliases.iter().any(|a| a.to_lowercase().contains(&kw))
            {
                matched_canonicals.insert(canonical.as_str());
            }
        }
        let mut out: BTreeSet<String> = BTreeSet::new();
        for c in matched_canonicals {
            if let Some(aliases) = self.canonical_to_aliases.get(c) {
                for a in aliases {
                    out.insert(a.clone());
                }
            }
        }
        out.into_iter().collect()
    }

    /// 生成内联 `CASE col WHEN 'alias' THEN 'canonical' ... ELSE col END` 表达式。
    /// 仅包含 `alias != canonical` 的条目；超限时返回 `Err(warning)`。
    pub fn build_case_expr(
        &self,
        quoted_col: &str,
        max_inline_aliases: usize,
    ) -> Result<Option<String>, String> {
        let total = self.total_confirmed_aliases();
        if total > max_inline_aliases {
            return Err(format!(
                "字段绑定的实体类型「{}」已确认别名数({})超过上限({})，已跳过该字段改写",
                self.type_name, total, max_inline_aliases
            ));
        }
        let mut pairs: Vec<(&str, &str)> = self
            .alias_to_canonical
            .iter()
            .filter(|(alias, canonical)| alias.as_str() != canonical.as_str())
            .map(|(a, c)| (a.as_str(), c.as_str()))
            .collect();
        if pairs.is_empty() {
            return Ok(None);
        }
        pairs.sort_unstable_by(|a, b| a.0.cmp(b.0));

        let mut sql = format!("CASE {}", quoted_col);
        for (alias, canonical) in pairs {
            sql.push_str(&format!(
                " WHEN {} THEN {}",
                sql_quote_str(alias),
                sql_quote_str(canonical)
            ));
        }
        sql.push_str(&format!(" ELSE {} END", quoted_col));
        Ok(Some(sql))
    }

    /// 导出标准实体名列表（截断至 `limit` 条，用于 `ai/schema` 提示大模型）。
    pub fn canonical_names(&self, limit: usize) -> Vec<String> {
        let mut names: Vec<String> = self.canonical_to_aliases.keys().cloned().collect();
        names.sort();
        names.truncate(limit);
        names
    }
}

/// 沿 `merged_into` 链路追溯到最终 `ACTIVE` 实体（含防环检测）。
pub fn resolve_active_entity_id(
    start_id: i64,
    entities: &HashMap<i64, &DwEntity>,
) -> Option<i64> {
    let mut cur = start_id;
    let mut visited = HashSet::new();
    while visited.insert(cur) {
        let ent = entities.get(&cur)?;
        if ent.deleted != 0 {
            return None;
        }
        let st = ent.status.trim().to_ascii_uppercase();
        if st == "ACTIVE" {
            return Some(ent.id);
        }
        if st == "MERGED" {
            if let Some(next_id) = ent.merged_into {
                cur = next_id;
                continue;
            }
        }
        return None;
    }
    None
}

// ======================== Unified Filter Builder & customFilter Parser (P0) ========================

#[derive(Debug, Clone)]
pub enum ParsedCustomFilter {
    Empty,
    Structured(Vec<FilterSpec>),
    LegacySql(String),
}

/// 解析前端 `customFilter`：
/// - JSON 数组/对象 -> 转为结构化 `FilterSpec` 列表（修复 Rust 版此前将 JSON 当原始 SQL 拼接的缺陷）
/// - 非 JSON 文本 -> 作为旧版 SQL 片段返回，交由调用方做参数注入与安全校验并输出 warning
pub fn parse_custom_filter(raw: &str) -> Result<ParsedCustomFilter, GatewayError> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return Ok(ParsedCustomFilter::Empty);
    }
    if trimmed.starts_with('[') || trimmed.starts_with('{') {
        let val: Value = serde_json::from_str(trimmed).map_err(|e| {
            GatewayError::BadRequest(format!("customFilter JSON 解析失败: {}", e))
        })?;
        let items = match val {
            Value::Array(arr) => arr,
            Value::Object(_) => vec![val],
            _ => return Ok(ParsedCustomFilter::Empty),
        };
        let mut specs = Vec::with_capacity(items.len());
        for item in items {
            let Some(obj) = item.as_object() else {
                continue;
            };
            let field = obj
                .get("originName")
                .or_else(|| obj.get("field"))
                .or_else(|| obj.get("fieldName"))
                .or_else(|| obj.get("name"))
                .and_then(Value::as_str)
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(ToString::to_string);
            let Some(field_name) = field else {
                continue;
            };
            let op = obj
                .get("operator")
                .or_else(|| obj.get("op"))
                .and_then(Value::as_str)
                .map(|s| s.trim().to_string())
                .filter(|s| !s.is_empty());
            let value = obj
                .get("value")
                .or_else(|| obj.get("values"))
                .cloned()
                .filter(|v| !v.is_null());
            let value2 = obj.get("value2").cloned().filter(|v| !v.is_null());
            specs.push(FilterSpec {
                field: field_name,
                op,
                value,
                value2,
            });
        }
        return Ok(ParsedCustomFilter::Structured(specs));
    }
    Ok(ParsedCustomFilter::LegacySql(trimmed.to_string()))
}

pub fn sql_quote_str(s: &str) -> String {
    format!("'{}'", s.replace('\\', "\\\\").replace('\'', "''"))
}

pub fn sql_literal(v: &Value) -> String {
    match v {
        Value::Null => "NULL".to_string(),
        Value::Bool(b) => if *b { "1" } else { "0" }.to_string(),
        Value::Number(n) => n.to_string(),
        Value::String(s) => sql_quote_str(s),
        other => sql_quote_str(&other.to_string()),
    }
}

fn value_as_lookup_string(v: &Value) -> Option<String> {
    match v {
        Value::String(s) => Some(s.clone()),
        Value::Number(n) => Some(n.to_string()),
        _ => None,
    }
}

/// 统一过滤条件构建器（供 `get_chart_data` 与 `ai_query` 共用），支持前端全部 operator 与实体别名展开。
/// 展开后的条件始终作用在原始物理列上（不包 CASE），保持源库与 Doris 索引可用。
pub fn build_filter_clause_with_entity(
    f: &FilterSpec,
    entity_map: Option<&DatasetEntityMap>,
    applied_fields: &mut HashSet<String>,
) -> Result<Option<String>, GatewayError> {
    let qf = BiSqlValidator::quote_ident(&f.field)?;
    let field_key = f.field.trim().to_ascii_lowercase();
    let field_map = entity_map.and_then(|m| m.fields.get(&field_key));

    let op = f
        .op
        .as_deref()
        .unwrap_or("=")
        .trim()
        .to_ascii_uppercase();

    match op.as_str() {
        "IS_NULL" | "IS NULL" | "NULL" => Ok(Some(format!("{} IS NULL", qf))),
        "IS_NOT_NULL" | "IS NOT NULL" | "NOT_NULL" => Ok(Some(format!("{} IS NOT NULL", qf))),
        "=" | "EQ" | "EQUAL" => {
            let Some(v) = &f.value else {
                return Ok(None);
            };
            if let Some(fm) = field_map {
                if let Some(raw_str) = value_as_lookup_string(v) {
                    if let Some(aliases) = fm.expand_value(&raw_str) {
                        applied_fields.insert(field_key);
                        let list = aliases
                            .iter()
                            .map(|a| sql_quote_str(a))
                            .collect::<Vec<_>>()
                            .join(", ");
                        return Ok(Some(format!("{} IN ({})", qf, list)));
                    }
                }
            }
            Ok(Some(format!("{} = {}", qf, sql_literal(v))))
        }
        "!=" | "<>" | "NE" | "NEQ" | "NOT_EQ" => {
            let Some(v) = &f.value else {
                return Ok(None);
            };
            if let Some(fm) = field_map {
                if let Some(raw_str) = value_as_lookup_string(v) {
                    if let Some(aliases) = fm.expand_value(&raw_str) {
                        applied_fields.insert(field_key);
                        let list = aliases
                            .iter()
                            .map(|a| sql_quote_str(a))
                            .collect::<Vec<_>>()
                            .join(", ");
                        return Ok(Some(format!("{} NOT IN ({})", qf, list)));
                    }
                }
            }
            Ok(Some(format!("{} <> {}", qf, sql_literal(v))))
        }
        "IN" | "NOT_IN" | "NOT IN" | "NOTIN" => {
            let kw = if op.starts_with("NOT") { "NOT IN" } else { "IN" };
            let raw_items: Vec<Value> = match &f.value {
                Some(Value::Array(arr)) if !arr.is_empty() => arr.clone(),
                Some(Value::String(s)) if !s.trim().is_empty() => {
                    if s.contains(',') {
                        s.split(',')
                            .map(str::trim)
                            .filter(|p| !p.is_empty())
                            .map(|p| Value::String(p.to_string()))
                            .collect()
                    } else {
                        vec![Value::String(s.clone())]
                    }
                }
                Some(v) if !v.is_null() => vec![v.clone()],
                _ => return Ok(None),
            };
            if raw_items.is_empty() {
                return Ok(None);
            }
            if let Some(fm) = field_map {
                let mut expanded_lits: BTreeSet<String> = BTreeSet::new();
                let mut hit_any = false;
                for item in &raw_items {
                    if let Some(raw_str) = value_as_lookup_string(item) {
                        if let Some(aliases) = fm.expand_value(&raw_str) {
                            hit_any = true;
                            for a in aliases {
                                expanded_lits.insert(sql_quote_str(&a));
                            }
                            continue;
                        }
                    }
                    expanded_lits.insert(sql_literal(item));
                }
                if hit_any {
                    applied_fields.insert(field_key);
                }
                let list = expanded_lits.into_iter().collect::<Vec<_>>().join(", ");
                return Ok(Some(format!("{} {} ({})", qf, kw, list)));
            }
            let vals = raw_items
                .iter()
                .map(sql_literal)
                .collect::<Vec<_>>()
                .join(", ");
            Ok(Some(format!("{} {} ({})", qf, kw, vals)))
        }
        "BETWEEN" => {
            let (Some(v1), Some(v2)) = (&f.value, &f.value2) else {
                return Ok(None);
            };
            Ok(Some(format!(
                "{} BETWEEN {} AND {}",
                qf,
                sql_literal(v1),
                sql_literal(v2)
            )))
        }
        "LIKE" | "CONTAINS" => {
            let Some(v) = &f.value else { return Ok(None) };
            let s = v
                .as_str()
                .map(ToString::to_string)
                .unwrap_or_else(|| v.to_string());
            let trimmed = s.trim();
            if trimmed.is_empty() {
                return Ok(None);
            }
            let like_lit = sql_quote_str(&format!("%{}%", trimmed));
            if let Some(fm) = field_map {
                let matched_aliases = fm.expand_like_keyword(trimmed);
                if !matched_aliases.is_empty() {
                    applied_fields.insert(field_key);
                    let list = matched_aliases
                        .iter()
                        .map(|a| sql_quote_str(a))
                        .collect::<Vec<_>>()
                        .join(", ");
                    return Ok(Some(format!(
                        "({} LIKE {} OR {} IN ({}))",
                        qf, like_lit, qf, list
                    )));
                }
            }
            Ok(Some(format!("{} LIKE {}", qf, like_lit)))
        }
        "NOT_LIKE" | "NOT LIKE" => {
            let Some(v) = &f.value else { return Ok(None) };
            let s = v
                .as_str()
                .map(ToString::to_string)
                .unwrap_or_else(|| v.to_string());
            let trimmed = s.trim();
            if trimmed.is_empty() {
                return Ok(None);
            }
            let like_lit = sql_quote_str(&format!("%{}%", trimmed));
            Ok(Some(format!("{} NOT LIKE {}", qf, like_lit)))
        }
        "STARTS_WITH" | "PREFIX" => {
            let Some(v) = &f.value else { return Ok(None) };
            let s = v
                .as_str()
                .map(ToString::to_string)
                .unwrap_or_else(|| v.to_string());
            let like_lit = sql_quote_str(&format!("{}%", s.trim()));
            Ok(Some(format!("{} LIKE {}", qf, like_lit)))
        }
        "ENDS_WITH" | "SUFFIX" => {
            let Some(v) = &f.value else { return Ok(None) };
            let s = v
                .as_str()
                .map(ToString::to_string)
                .unwrap_or_else(|| v.to_string());
            let like_lit = sql_quote_str(&format!("%{}", s.trim()));
            Ok(Some(format!("{} LIKE {}", qf, like_lit)))
        }
        ">" | "GT" => Ok(f.value.as_ref().map(|v| format!("{} > {}", qf, sql_literal(v)))),
        ">=" | "GTE" | "GE" => {
            Ok(f.value.as_ref().map(|v| format!("{} >= {}", qf, sql_literal(v))))
        }
        "<" | "LT" => Ok(f.value.as_ref().map(|v| format!("{} < {}", qf, sql_literal(v)))),
        "<=" | "LTE" | "LE" => {
            Ok(f.value.as_ref().map(|v| format!("{} <= {}", qf, sql_literal(v))))
        }
        other => Err(GatewayError::BadRequest(format!(
            "不支持的过滤操作符: {}",
            other
        ))),
    }
}

/// 构造「单次内层投影 + 原始列过滤下推」的 FROM 子查询：
/// - `needed_cols` 中命中实体映射且未超上限的列在内层做一次 `CASE ... END AS `col``，
/// - 其余列原样透传 `` `col` ``，
/// - `where_clauses`（已按原始列展开）下推到内层 `WHERE`，完全保留源库与 Doris 索引。
///
/// 返回 `(effective_from_expr, projected_applied_fields, warnings)`。
pub fn build_entity_projected_from(
    from_expr: &str,
    needed_cols: &[String],
    where_clauses: &[String],
    entity_map: &DatasetEntityMap,
    max_inline_aliases: usize,
) -> Result<(String, HashSet<String>, Vec<String>, bool), GatewayError> {
    let mut warnings: Vec<String> = Vec::new();
    let mut projected_applied: HashSet<String> = HashSet::new();
    let mut inner_selects: Vec<String> = Vec::with_capacity(needed_cols.len());
    let mut seen_cols: HashSet<String> = HashSet::new();
    let mut has_any_case = false;

    for col in needed_cols {
        let key = col.trim().to_ascii_lowercase();
        if key.is_empty() || !seen_cols.insert(key.clone()) {
            continue;
        }
        let qcol = BiSqlValidator::quote_ident(col)?;
        if let Some(fm) = entity_map.fields.get(&key) {
            match fm.build_case_expr(&qcol, max_inline_aliases) {
                Ok(Some(case_expr)) => {
                    has_any_case = true;
                    projected_applied.insert(key);
                    inner_selects.push(format!("{} AS {}", case_expr, qcol));
                }
                Ok(None) => {
                    inner_selects.push(qcol);
                }
                Err(warn_msg) => {
                    warnings.push(warn_msg);
                    inner_selects.push(qcol);
                }
            }
        } else {
            inner_selects.push(qcol);
        }
    }

    if !has_any_case {
        return Ok((from_expr.to_string(), projected_applied, warnings, false));
    }

    let mut inner_sql = format!("SELECT {} FROM {}", inner_selects.join(", "), from_expr);
    if !where_clauses.is_empty() {
        inner_sql.push_str(" WHERE ");
        inner_sql.push_str(&where_clauses.join(" AND "));
    }
    Ok((
        format!("({}) AS _ent", inner_sql),
        projected_applied,
        warnings,
        true,
    ))
}

// ======================== EntityResolver (Cached Loader) ========================

#[derive(Clone)]
pub struct EntityResolver {
    db: MySqlPool,
    cfg: Arc<DataWarehouseDomainConfig>,
    cache: Cache<i64, Arc<DatasetEntityMap>>,
}

impl EntityResolver {
    pub fn new(db: MySqlPool, cfg: Arc<DataWarehouseDomainConfig>) -> Self {
        let ttl = cfg.entity.cache_ttl_seconds.max(5);
        let cache = Cache::builder()
            .max_capacity(4_096)
            .time_to_live(Duration::from_secs(ttl))
            .build();
        Self { db, cfg, cache }
    }

    pub fn max_inline_aliases(&self) -> usize {
        self.cfg.entity.max_inline_aliases.max(1)
    }

    pub async fn invalidate_dataset(&self, dataset_id: i64) {
        self.cache.invalidate(&dataset_id).await;
    }

    pub fn invalidate_all(&self) {
        self.cache.invalidate_all();
    }

    /// 加载指定数据集的实体对齐快照（带 60s moka 缓存；无绑定时返回空映射，查询零开销）。
    pub async fn load_dataset_map(
        &self,
        dataset_id: i64,
    ) -> Result<Arc<DatasetEntityMap>, GatewayError> {
        if let Some(hit) = self.cache.get(&dataset_id).await {
            return Ok(hit);
        }

        let bindings: Vec<DwEntityFieldBinding> = match sqlx::query_as(
            "SELECT id, dataset_id, field_name, type_id, enabled, create_by, create_time, update_time \
             FROM dw_entity_field_binding \
             WHERE dataset_id = ? AND enabled = 1",
        )
        .bind(dataset_id)
        .fetch_all(&self.db)
        .await
        {
            Ok(rows) => rows,
            Err(e) => {
                // 若存量库尚未执行 20261212 迁移脚本建表，安全降级为空映射，避免阻断原有 BI/AI 查询
                let msg = e.to_string();
                if msg.contains("doesn't exist") || msg.contains("1146") {
                    let empty = Arc::new(DatasetEntityMap::default());
                    self.cache.insert(dataset_id, empty.clone()).await;
                    return Ok(empty);
                }
                return Err(GatewayError::Internal(format!(
                    "查询实体字段绑定失败: {}",
                    e
                )));
            }
        };

        if bindings.is_empty() {
            let empty = Arc::new(DatasetEntityMap::default());
            self.cache.insert(dataset_id, empty.clone()).await;
            return Ok(empty);
        }

        let type_ids: Vec<i64> = bindings
            .iter()
            .map(|b| b.type_id)
            .collect::<HashSet<_>>()
            .into_iter()
            .collect();

        let type_map = self.load_types_by_ids(&type_ids).await?;
        let entities = self.load_entities_by_type_ids(&type_ids).await?;
        let aliases = self.load_confirmed_aliases_by_type_ids(&type_ids).await?;

        let field_maps_by_type =
            build_field_maps_by_type(&type_map, &entities, &aliases);

        let mut fields: HashMap<String, FieldEntityMap> = HashMap::new();
        for b in bindings {
            if let Some(fm) = field_maps_by_type.get(&b.type_id) {
                fields.insert(b.field_name.trim().to_ascii_lowercase(), fm.clone());
            }
        }

        let snapshot = Arc::new(DatasetEntityMap {
            fields,
            version: chrono::Utc::now().timestamp_millis(),
        });
        self.cache.insert(dataset_id, snapshot.clone()).await;
        Ok(snapshot)
    }

    /// 供 `ai/schema` 与 `ai/datasets/fields` 返回绑定字段的标准实体类型与标准名列表（最多 200 条）。
    pub async fn canonical_values_for_dataset(
        &self,
        dataset_id: i64,
        limit: usize,
    ) -> Result<HashMap<String, (String, Vec<String>)>, GatewayError> {
        let map = self.load_dataset_map(dataset_id).await?;
        let mut out = HashMap::new();
        for (field_lower, fm) in &map.fields {
            out.insert(
                field_lower.clone(),
                (fm.type_name.clone(), fm.canonical_names(limit)),
            );
        }
        Ok(out)
    }

    /// 供 `/api/warehouse/entity/resolve` 与 AI Agent 消歧工具调用。
    pub async fn resolve_text(
        &self,
        text: &str,
        type_code: Option<&str>,
        dataset_id: Option<i64>,
    ) -> Result<Vec<EntityResolveCandidate>, GatewayError> {
        let trimmed = text.trim();
        if trimmed.is_empty() {
            return Ok(Vec::new());
        }

        // 确定候选搜索的 type_id 范围
        let mut filter_type_ids: Option<Vec<i64>> = None;
        if let Some(ds_id) = dataset_id {
            let map = self.load_dataset_map(ds_id).await?;
            let ids: Vec<i64> = map
                .fields
                .values()
                .map(|f| f.type_id)
                .collect::<HashSet<_>>()
                .into_iter()
                .collect();
            if ids.is_empty() {
                return Ok(Vec::new());
            }
            filter_type_ids = Some(ids);
        }

        let all_types: Vec<DwEntityType> = {
            let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
                "SELECT id, code, name, ont_class_id, normalize_rule, description, create_by, create_time, update_time, deleted \
                 FROM dw_entity_type WHERE deleted = 0",
            );
            if let Some(tc) = type_code.map(str::trim).filter(|s| !s.is_empty()) {
                qb.push(" AND code = ").push_bind(tc);
            }
            if let Some(ref ids) = filter_type_ids {
                qb.push(" AND id IN (");
                let mut sep = qb.separated(", ");
                for id in ids {
                    sep.push_bind(*id);
                }
                qb.push(")");
            }
            qb.build_query_as()
                .fetch_all(&self.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("查询实体类型失败: {}", e)))?
        };
        if all_types.is_empty() {
            return Ok(Vec::new());
        }

        let type_ids: Vec<i64> = all_types.iter().map(|t| t.id).collect();
        let type_map: HashMap<i64, DwEntityType> =
            all_types.into_iter().map(|t| (t.id, t)).collect();
        let entities = self.load_entities_by_type_ids(&type_ids).await?;
        let aliases = self.load_confirmed_aliases_by_type_ids(&type_ids).await?;

        let entity_by_id: HashMap<i64, &DwEntity> = entities.iter().map(|e| (e.id, e)).collect();
        let mut aliases_by_entity: HashMap<i64, Vec<String>> = HashMap::new();
        for a in &aliases {
            if let Some(eid) = a.entity_id {
                if let Some(active_id) = resolve_active_entity_id(eid, &entity_by_id) {
                    aliases_by_entity
                        .entry(active_id)
                        .or_default()
                        .push(a.alias_text.clone());
                }
            }
        }
        for e in &entities {
            if e.deleted == 0 && e.status.eq_ignore_ascii_case("ACTIVE") {
                let entry = aliases_by_entity.entry(e.id).or_default();
                if !entry.contains(&e.canonical_name) {
                    entry.push(e.canonical_name.clone());
                }
                entry.sort();
                entry.dedup();
            }
        }

        let mut best_by_entity: HashMap<i64, EntityResolveCandidate> = HashMap::new();
        for e in &entities {
            if e.deleted != 0 || !e.status.eq_ignore_ascii_case("ACTIVE") {
                continue;
            }
            let Some(et) = type_map.get(&e.type_id) else {
                continue;
            };
            let rule = parse_normalize_rule(et.normalize_rule.as_deref());
            let q_norm = normalize_entity_text(trimmed, Some(&rule));
            let ent_aliases = aliases_by_entity.get(&e.id).cloned().unwrap_or_default();

            let mut best_score = 0.0f64;
            let mut matched_alias = String::new();
            let mut match_kind = String::new();

            for al in &ent_aliases {
                if al == trimmed || al.eq_ignore_ascii_case(trimmed) {
                    best_score = 1.0;
                    matched_alias = al.clone();
                    match_kind = "EXACT".to_string();
                    break;
                }
                let a_norm = normalize_entity_text(al, Some(&rule));
                if !q_norm.is_empty() && a_norm == q_norm && best_score < 0.95 {
                    best_score = 0.95;
                    matched_alias = al.clone();
                    match_kind = "NORMALIZED".to_string();
                } else {
                    let sim = bigram_jaccard(&q_norm, &a_norm);
                    if sim >= 0.45 && sim > best_score {
                        best_score = (sim * 1000.0).round() / 1000.0;
                        matched_alias = al.clone();
                        match_kind = "SIMILARITY".to_string();
                    }
                }
            }

            if best_score > 0.0 {
                best_by_entity.insert(
                    e.id,
                    EntityResolveCandidate {
                        entity_id: e.id,
                        canonical_name: e.canonical_name.clone(),
                        type_id: et.id,
                        type_code: et.code.clone(),
                        type_name: et.name.clone(),
                        matched_alias,
                        aliases: ent_aliases,
                        confidence: best_score,
                        match_kind,
                    },
                );
            }
        }

        let mut list: Vec<EntityResolveCandidate> = best_by_entity.into_values().collect();
        list.sort_by(|a, b| {
            b.confidence
                .partial_cmp(&a.confidence)
                .unwrap_or(std::cmp::Ordering::Equal)
                .then_with(|| a.canonical_name.cmp(&b.canonical_name))
        });
        list.truncate(10);
        Ok(list)
    }

    async fn load_types_by_ids(
        &self,
        type_ids: &[i64],
    ) -> Result<HashMap<i64, DwEntityType>, GatewayError> {
        if type_ids.is_empty() {
            return Ok(HashMap::new());
        }
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, code, name, ont_class_id, normalize_rule, description, create_by, create_time, update_time, deleted \
             FROM dw_entity_type WHERE deleted = 0 AND id IN (",
        );
        {
            let mut sep = qb.separated(", ");
            for id in type_ids {
                sep.push_bind(*id);
            }
        }
        qb.push(")");
        let rows: Vec<DwEntityType> = qb
            .build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("加载实体类型失败: {}", e)))?;
        Ok(rows.into_iter().map(|t| (t.id, t)).collect())
    }

    async fn load_entities_by_type_ids(
        &self,
        type_ids: &[i64],
    ) -> Result<Vec<DwEntity>, GatewayError> {
        if type_ids.is_empty() {
            return Ok(Vec::new());
        }
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, type_id, canonical_name, code, attributes, status, merged_into, create_by, create_time, update_time, deleted \
             FROM dw_entity WHERE deleted = 0 AND type_id IN (",
        );
        {
            let mut sep = qb.separated(", ");
            for id in type_ids {
                sep.push_bind(*id);
            }
        }
        qb.push(")");
        qb.build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("加载标准实体失败: {}", e)))
    }

    async fn load_confirmed_aliases_by_type_ids(
        &self,
        type_ids: &[i64],
    ) -> Result<Vec<DwEntityAlias>, GatewayError> {
        if type_ids.is_empty() {
            return Ok(Vec::new());
        }
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, type_id, entity_id, suggested_entity_name, alias_text, normalized_text, \
                    source, status, CAST(confidence AS DOUBLE) AS confidence, reason, reviewed_by, \
                    reviewed_time, create_time, update_time \
             FROM dw_entity_alias WHERE status = 'CONFIRMED' AND entity_id IS NOT NULL AND type_id IN (",
        );
        {
            let mut sep = qb.separated(", ");
            for id in type_ids {
                sep.push_bind(*id);
            }
        }
        qb.push(")");
        qb.build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("加载已确认别名失败: {}", e)))
    }
}

/// 纯函数构建 `type_id -> FieldEntityMap`（便于无库单元测试）。
pub fn build_field_maps_by_type(
    type_map: &HashMap<i64, DwEntityType>,
    entities: &[DwEntity],
    aliases: &[DwEntityAlias],
) -> HashMap<i64, FieldEntityMap> {
    let entity_by_id: HashMap<i64, &DwEntity> = entities.iter().map(|e| (e.id, e)).collect();

    let mut out: HashMap<i64, FieldEntityMap> = HashMap::new();
    for (tid, et) in type_map {
        let rule = parse_normalize_rule(et.normalize_rule.as_deref());
        out.insert(
            *tid,
            FieldEntityMap {
                type_id: *tid,
                type_code: et.code.clone(),
                type_name: et.name.clone(),
                normalize_rule: rule,
                alias_to_canonical: HashMap::new(),
                canonical_to_aliases: HashMap::new(),
                normalized_to_canonical: HashMap::new(),
            },
        );
    }

    // 先写入 ACTIVE 实体的标准名自身，保证 canonical_to_aliases 始终含标准名
    for e in entities {
        if e.deleted != 0 || !e.status.eq_ignore_ascii_case("ACTIVE") {
            continue;
        }
        if let Some(fm) = out.get_mut(&e.type_id) {
            fm.alias_to_canonical
                .insert(e.canonical_name.clone(), e.canonical_name.clone());
            fm.canonical_to_aliases
                .entry(e.canonical_name.clone())
                .or_default()
                .push(e.canonical_name.clone());
            let norm = normalize_entity_text(&e.canonical_name, Some(&fm.normalize_rule));
            fm.normalized_to_canonical
                .entry(norm)
                .or_insert_with(|| e.canonical_name.clone());
        }
    }

    // 再叠加已确认别名（含 MERGED 链式追溯归并）
    for a in aliases {
        if !a.status.eq_ignore_ascii_case("CONFIRMED") {
            continue;
        }
        let Some(eid) = a.entity_id else {
            continue;
        };
        let Some(active_id) = resolve_active_entity_id(eid, &entity_by_id) else {
            continue;
        };
        let Some(target) = entity_by_id.get(&active_id) else {
            continue;
        };
        if let Some(fm) = out.get_mut(&target.type_id) {
            fm.alias_to_canonical
                .insert(a.alias_text.clone(), target.canonical_name.clone());
            fm.canonical_to_aliases
                .entry(target.canonical_name.clone())
                .or_default()
                .push(a.alias_text.clone());
            let norm = if a.normalized_text.trim().is_empty() {
                normalize_entity_text(&a.alias_text, Some(&fm.normalize_rule))
            } else {
                a.normalized_text.trim().to_string()
            };
            fm.normalized_to_canonical
                .entry(norm)
                .or_insert_with(|| target.canonical_name.clone());
        }
    }

    for fm in out.values_mut() {
        for list in fm.canonical_to_aliases.values_mut() {
            list.sort();
            list.dedup();
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn sample_map() -> DatasetEntityMap {
        let mut type_map = HashMap::new();
        type_map.insert(
            1,
            DwEntityType {
                id: 1,
                code: "org".to_string(),
                name: "单位".to_string(),
                ont_class_id: None,
                normalize_rule: None,
                description: None,
                create_by: None,
                create_time: None,
                update_time: None,
                deleted: 0,
            },
        );
        let entities = vec![
            DwEntity {
                id: 100,
                type_id: 1,
                canonical_name: "国家电网有限公司".to_string(),
                code: None,
                attributes: None,
                status: "ACTIVE".to_string(),
                merged_into: None,
                create_by: None,
                create_time: None,
                update_time: None,
                deleted: 0,
            },
            // 已合并的旧实体，测试链式追溯
            DwEntity {
                id: 101,
                type_id: 1,
                canonical_name: "老国网".to_string(),
                code: None,
                attributes: None,
                status: "MERGED".to_string(),
                merged_into: Some(100),
                create_by: None,
                create_time: None,
                update_time: None,
                deleted: 0,
            },
        ];
        let aliases = vec![
            DwEntityAlias {
                id: 1,
                type_id: 1,
                entity_id: Some(100),
                suggested_entity_name: None,
                alias_text: "国网总部".to_string(),
                normalized_text: "国网总部".to_string(),
                source: "MANUAL".to_string(),
                status: "CONFIRMED".to_string(),
                confidence: Some(1.0),
                reason: None,
                reviewed_by: None,
                reviewed_time: None,
                create_time: None,
                update_time: None,
            },
            DwEntityAlias {
                id: 2,
                type_id: 1,
                entity_id: Some(101),
                suggested_entity_name: None,
                alias_text: "国家电网中心".to_string(),
                normalized_text: "国家电网中心".to_string(),
                source: "AI".to_string(),
                status: "CONFIRMED".to_string(),
                confidence: Some(0.9),
                reason: None,
                reviewed_by: None,
                reviewed_time: None,
                create_time: None,
                update_time: None,
            },
        ];
        let by_type = build_field_maps_by_type(&type_map, &entities, &aliases);
        let mut fields = HashMap::new();
        fields.insert("party_a".to_string(), by_type.get(&1).unwrap().clone());
        DatasetEntityMap { fields, version: 1 }
    }

    #[test]
    fn normalize_and_bigram_distinguish_hq_from_branch() {
        let rule = NormalizeRule::default();
        assert_eq!(
            normalize_entity_text("国家电网有限公司（总部）", Some(&rule)),
            "国家电网"
        );
        assert_eq!(
            normalize_entity_text("国家电网公司", Some(&rule)),
            "国家电网"
        );
        let sim_branch = bigram_jaccard(
            &normalize_entity_text("国网总部", Some(&rule)),
            &normalize_entity_text("国网北京分公司", Some(&rule)),
        );
        assert!(
            sim_branch < 0.6,
            "国网总部 vs 国网北京分公司不应高置信，实际 {}",
            sim_branch
        );
        let sim_close = bigram_jaccard("国家电网总部", "国家电网中心");
        assert!(sim_close >= 0.4);
    }

    #[test]
    fn merged_chain_and_cycle_guard_work() {
        let e1 = DwEntity {
            id: 1,
            type_id: 1,
            canonical_name: "A".into(),
            code: None,
            attributes: None,
            status: "MERGED".into(),
            merged_into: Some(2),
            create_by: None,
            create_time: None,
            update_time: None,
            deleted: 0,
        };
        let e2 = DwEntity {
            id: 2,
            type_id: 1,
            canonical_name: "B".into(),
            code: None,
            attributes: None,
            status: "MERGED".into(),
            merged_into: Some(3),
            create_by: None,
            create_time: None,
            update_time: None,
            deleted: 0,
        };
        let e3 = DwEntity {
            id: 3,
            type_id: 1,
            canonical_name: "C".into(),
            code: None,
            attributes: None,
            status: "ACTIVE".into(),
            merged_into: None,
            create_by: None,
            create_time: None,
            update_time: None,
            deleted: 0,
        };
        let mut map = HashMap::new();
        map.insert(1, &e1);
        map.insert(2, &e2);
        map.insert(3, &e3);
        assert_eq!(resolve_active_entity_id(1, &map), Some(3));

        // 构造环路 10 -> 11 -> 10
        let c1 = DwEntity {
            id: 10,
            merged_into: Some(11),
            ..e1.clone()
        };
        let c2 = DwEntity {
            id: 11,
            merged_into: Some(10),
            ..e2.clone()
        };
        map.insert(10, &c1);
        map.insert(11, &c2);
        assert_eq!(resolve_active_entity_id(10, &map), None);
    }

    #[test]
    fn case_expr_and_filter_expansion_cover_all_operators() {
        let ds_map = sample_map();
        let fm = ds_map.get_field("party_a").unwrap();

        let case_sql = fm.build_case_expr("`party_a`", 2000).unwrap().unwrap();
        assert!(case_sql.contains("WHEN '国网总部' THEN '国家电网有限公司'"));
        assert!(case_sql.contains("WHEN '国家电网中心' THEN '国家电网有限公司'"));
        assert!(!case_sql.contains("WHEN '国家电网有限公司'"));

        // 超上限降级
        assert!(fm.build_case_expr("`party_a`", 1).is_err());

        // = 展开为 IN 全部别名
        let mut applied = HashSet::new();
        let eq_clause = build_filter_clause_with_entity(
            &FilterSpec {
                field: "party_a".into(),
                op: Some("=".into()),
                value: Some(json!("国网总部")),
                value2: None,
            },
            Some(&ds_map),
            &mut applied,
        )
        .unwrap()
        .unwrap();
        assert_eq!(
            eq_clause,
            "`party_a` IN ('国家电网中心', '国家电网有限公司', '国网总部')"
        );
        assert!(applied.contains("party_a"));

        // LIKE 展开
        let like_clause = build_filter_clause_with_entity(
            &FilterSpec {
                field: "party_a".into(),
                op: Some("like".into()),
                value: Some(json!("电网")),
                value2: None,
            },
            Some(&ds_map),
            &mut applied,
        )
        .unwrap()
        .unwrap();
        assert!(like_clause.contains("`party_a` LIKE '%电网%' OR `party_a` IN ("));
        assert!(like_clause.contains("'国网总部'"));

        // 未知值原样透传
        let unknown_clause = build_filter_clause_with_entity(
            &FilterSpec {
                field: "party_a".into(),
                op: Some("=".into()),
                value: Some(json!("南方电网")),
                value2: None,
            },
            Some(&ds_map),
            &mut applied,
        )
        .unwrap()
        .unwrap();
        assert_eq!(unknown_clause, "`party_a` = '南方电网'");
    }

    #[test]
    fn custom_filter_parses_panel_json_array_and_rejects_broken_json() {
        let raw = r#"[{"originName":"party_a","operator":"=","value":"国网总部"},{"originName":"amount","operator":">=","value":100}]"#;
        match parse_custom_filter(raw).unwrap() {
            ParsedCustomFilter::Structured(items) => {
                assert_eq!(items.len(), 2);
                assert_eq!(items[0].field, "party_a");
                assert_eq!(items[0].op.as_deref(), Some("="));
                assert_eq!(items[1].field, "amount");
            }
            _ => panic!("expected structured customFilter"),
        }
        assert!(matches!(
            parse_custom_filter("status = 1").unwrap(),
            ParsedCustomFilter::LegacySql(_)
        ));
        assert!(parse_custom_filter("[{broken").is_err());
    }

    #[test]
    fn inner_projection_wraps_once_and_pushes_filters_down() {
        let ds_map = sample_map();
        let (from_sql, applied, warns, wrapped) = build_entity_projected_from(
            "`dw_contract`",
            &["party_a".to_string(), "amount".to_string()],
            &["`party_a` IN ('国家电网中心', '国家电网有限公司', '国网总部')".to_string()],
            &ds_map,
            2000,
        )
        .unwrap();
        assert!(wrapped);
        assert!(warns.is_empty());
        assert!(applied.contains("party_a"));
        assert!(from_sql.starts_with("(SELECT CASE `party_a`"));
        assert!(from_sql.contains("FROM `dw_contract` WHERE `party_a` IN ("));
        assert!(from_sql.ends_with(") AS _ent"));
    }
}
