//! BI SQL 安全校验器（等价于 Java `BiSqlValidator`）与字段语义角色唯一解析入口（`SemanticRoleResolver`）。

use crate::models::{DatasetFieldVO, DwDatasetFieldMeta};
use chrono::Local;
use gateway_kernel::GatewayError;
use regex::{Captures, Regex};
use std::collections::HashMap;
use std::sync::LazyLock;

const MAX_SQL_LENGTH: usize = 100_000;

const FORBIDDEN_SCHEMAS: &[&str] = &[
    "information_schema",
    "performance_schema",
    "mysql",
    "sys",
    "pg_catalog",
    "pg_toast",
    "pg_temp",
    "pg_information_schema",
];

const CALC_FUNCTIONS: &[&str] = &[
    "ABS", "CEILING", "FLOOR", "ROUND", "COALESCE", "IFNULL", "NULLIF", "CONCAT", "LOWER", "UPPER",
    "TRIM", "SUBSTRING", "LENGTH", "CHAR_LENGTH", "REPLACE", "LEFT", "RIGHT", "DATE_FORMAT",
    "STR_TO_DATE", "YEAR", "MONTH", "DAY", "NOW", "CURDATE", "DATEDIFF", "TIMESTAMPDIFF", "IF",
];

static BLOCK_COMMENT_RE: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"/\*[\s\S]*?\*/").unwrap());
static LINE_COMMENT_RE: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"(?m)--[^\n]*$").unwrap());
static FORBIDDEN_FN_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?i)\b(LOAD_FILE|BENCHMARK|SLEEP|PG_SLEEP|PG_READ_FILE|PG_READ_BINARY_FILE|PG_LS_DIR|GET_LOCK|RELEASE_LOCK|MASTER_POS_WAIT|LO_IMPORT|LO_EXPORT|DBLINK|UPDATEXML|EXTRACTVALUE)\s*\(").unwrap()
});
static FORBIDDEN_SYNTAX_RE: LazyLock<Vec<Regex>> = LazyLock::new(|| {
    vec![
        Regex::new(r"(?i)\bINTO\s+(OUTFILE|DUMPFILE)\b").unwrap(),
        Regex::new(r"(?i)\bLOAD\s+DATA\b").unwrap(),
        Regex::new(r"(?i)\bFOR\s+(UPDATE|SHARE|NO\s+KEY\s+UPDATE)\b").unwrap(),
        Regex::new(r"(?i)\bLOCK\s+IN\s+SHARE\s+MODE\b").unwrap(),
        Regex::new(r"(?i)\b(INSERT|UPDATE|DELETE|DROP|ALTER|TRUNCATE|CREATE|GRANT|REVOKE|REPLACE|CALL|EXECUTE)\b").unwrap(),
    ]
});
static TABLE_REF_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r#"(?i)\b(?:FROM|JOIN)\s+([`"\[]?[A-Za-z0-9_$.]+[`"\]]?)"#).unwrap());
static SAFE_IDENT_RE: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"^[A-Za-z_][A-Za-z0-9_$]*$").unwrap());
static CALC_FN_CALL_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)\b([A-Za-z_][A-Za-z0-9_]*)\s*\(").unwrap());

pub struct BiSqlValidator;

impl BiSqlValidator {
    /// 三层只读 SQL 校验：单条 SELECT 结构 + 拒绝系统库表 + 拒绝危险函数与写/锁语法。
    pub fn validate(sql: &str) -> Result<(), GatewayError> {
        let trimmed = sql.trim();
        if trimmed.is_empty() {
            return Err(GatewayError::BadRequest("SQL 不能为空".to_string()));
        }
        if trimmed.len() > MAX_SQL_LENGTH {
            return Err(GatewayError::BadRequest("SQL 长度超过上限".to_string()));
        }
        let single = trimmed.strip_suffix(';').unwrap_or(trimmed).trim();
        let masked = mask_string_literals(single);
        let no_block = BLOCK_COMMENT_RE.replace_all(&masked, " ");
        let no_comments = LINE_COMMENT_RE.replace_all(&no_block, " ");
        if no_comments.contains(';') {
            return Err(GatewayError::BadRequest("SQL 不允许包含多条语句".to_string()));
        }

        let upper = no_comments.trim().to_ascii_uppercase();
        if !upper.starts_with("SELECT ") && !upper.starts_with("WITH ") {
            return Err(GatewayError::BadRequest("仅允许 SELECT 查询语句".to_string()));
        }
        if let Some(m) = FORBIDDEN_FN_RE.find(&upper) {
            return Err(GatewayError::BadRequest(format!(
                "SQL 包含不允许的函数: {}",
                m.as_str().trim()
            )));
        }
        for re in FORBIDDEN_SYNTAX_RE.iter() {
            if let Some(m) = re.find(&upper) {
                return Err(GatewayError::BadRequest(format!(
                    "SQL 包含不允许的语法: {}",
                    m.as_str().trim()
                )));
            }
        }
        for cap in TABLE_REF_RE.captures_iter(&no_comments) {
            let cleaned = cap[1]
                .replace(['`', '"', '[', ']'], "")
                .trim()
                .to_ascii_lowercase();
            let parts: Vec<&str> = cleaned.split('.').collect();
            let table = parts.last().copied().unwrap_or("");
            let schema = if parts.len() > 1 {
                parts[parts.len() - 2]
            } else {
                ""
            };
            if FORBIDDEN_SCHEMAS.contains(&schema) {
                return Err(GatewayError::BadRequest(format!(
                    "不允许访问系统库: {}",
                    schema
                )));
            }
            if table.starts_with("pg_") || table.starts_with("sql_") {
                return Err(GatewayError::BadRequest(format!(
                    "不允许访问系统表: {}",
                    table
                )));
            }
        }
        Ok(())
    }

    /// 计算字段表达式安全白名单校验（禁止子查询、分号与白名单外函数）。
    pub fn validate_calc_expression(expr: &str) -> Result<(), GatewayError> {
        let trimmed = expr.trim();
        if trimmed.is_empty() {
            return Err(GatewayError::BadRequest("表达式不能为空".to_string()));
        }
        if trimmed.len() > 2000 {
            return Err(GatewayError::BadRequest("表达式过长（上限 2000 字符）".to_string()));
        }
        let masked = mask_string_literals(trimmed);
        let no_block = BLOCK_COMMENT_RE.replace_all(&masked, " ");
        let no_comments = LINE_COMMENT_RE.replace_all(&no_block, " ");
        if no_comments.contains(';') {
            return Err(GatewayError::BadRequest("表达式不允许包含分号".to_string()));
        }
        let upper = no_comments.to_ascii_uppercase();
        if upper.contains("SELECT ") || upper.contains("SELECT\n") || upper.contains("(SELECT") {
            return Err(GatewayError::BadRequest("计算字段表达式禁止包含子查询".to_string()));
        }
        for cap in CALC_FN_CALL_RE.captures_iter(&no_comments) {
            let fn_name = cap[1].trim().to_ascii_uppercase();
            if matches!(fn_name.as_str(), "IN" | "AND" | "OR" | "NOT" | "CASE" | "WHEN") {
                continue;
            }
            if !CALC_FUNCTIONS.contains(&fn_name.as_str()) {
                return Err(GatewayError::BadRequest(format!(
                    "表达式包含不允许的函数: {}",
                    fn_name
                )));
            }
        }
        Ok(())
    }

    /// 检查外层查询是否已包含 LIMIT（剥离括号内子查询的 LIMIT）。
    pub fn has_outer_limit(sql: &str) -> bool {
        let masked = mask_string_literals(sql);
        let mut depth = 0i32;
        let mut outer = String::with_capacity(masked.len());
        for ch in masked.chars() {
            match ch {
                '(' => depth += 1,
                ')' => depth = (depth - 1).max(0),
                _ if depth == 0 => outer.push(ch),
                _ => outer.push(' '),
            }
        }
        outer.to_ascii_uppercase().contains(" LIMIT ")
    }

    pub fn require_safe_ident(ident: &str) -> Result<String, GatewayError> {
        let t = ident.trim().trim_matches('`');
        if !SAFE_IDENT_RE.is_match(t) {
            return Err(GatewayError::BadRequest(format!("非法 SQL 标识符: {}", ident)));
        }
        Ok(t.to_string())
    }

    pub fn quote_ident(ident: &str) -> Result<String, GatewayError> {
        let safe = Self::require_safe_ident(ident)?;
        Ok(format!("`{}`", safe))
    }
}

fn mask_string_literals(sql: &str) -> String {
    let chars: Vec<char> = sql.chars().collect();
    let mut out = Vec::with_capacity(chars.len());
    let mut in_lit = false;
    let mut i = 0;
    while i < chars.len() {
        if chars[i] == '\'' {
            if in_lit && i + 1 < chars.len() && chars[i + 1] == '\'' {
                out.push(' ');
                out.push(' ');
                i += 2;
                continue;
            }
            in_lit = !in_lit;
            out.push(' ');
        } else if in_lit {
            out.push(' ');
        } else {
            out.push(chars[i]);
        }
        i += 1;
    }
    out.into_iter().collect()
}

// ======================== SemanticRoleResolver ========================

pub const VALID_SEMANTIC_ROLES: &[&str] = &[
    "PERSON_NAME",
    "PERSON_ID",
    "URI",
    "MODULE",
    "TIME",
    "METRIC",
    "DIMENSION",
    "ENUM",
];

static TIME_COL_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)(^|_)(time|date|datetime|timestamp|ts)$|time$|date$|_at$|时间|日期").unwrap());
static DURATION_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)duration|elapsed|latency|cost|耗时|时长|用时").unwrap());
static ID_COL_RE: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"(?i)(^|_)id$|_id$|^id$").unwrap());
static NUMERIC_TYPE_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?i)^(tinyint|smallint|mediumint|int|integer|bigint|long|short|byte|float|double|real|decimal|numeric|number|money|unsigned.*|signed.*)$").unwrap()
});

pub struct SemanticRoleResolver;

impl SemanticRoleResolver {
    pub fn normalize_declared(raw: Option<&str>) -> Option<&'static str> {
        let up = raw?.trim().to_ascii_uppercase();
        VALID_SEMANTIC_ROLES.iter().copied().find(|r| *r == up)
    }

    pub fn resolve_role_source(meta: Option<&DwDatasetFieldMeta>) -> &'static str {
        if Self::normalize_declared(meta.and_then(|m| m.semantic_role.as_deref())).is_some() {
            "DECLARED"
        } else {
            "INFERRED"
        }
    }

    pub fn resolve_role(
        col_name: &str,
        field: Option<&DatasetFieldVO>,
        meta: Option<&DwDatasetFieldMeta>,
    ) -> String {
        if let Some(declared) = Self::normalize_declared(meta.and_then(|m| m.semantic_role.as_deref())) {
            return declared.to_string();
        }
        if let Some(m) = meta {
            if m.enum_values.as_deref().map(|s| !s.trim().is_empty()).unwrap_or(false) {
                return "ENUM".to_string();
            }
        }
        Self::resolve_semantic_type(col_name, field, meta).to_string()
    }

    pub fn resolve_semantic_type(
        col_name: &str,
        field: Option<&DatasetFieldVO>,
        meta: Option<&DwDatasetFieldMeta>,
    ) -> &'static str {
        let raw_type = field
            .and_then(|f| f.field_type.as_deref())
            .unwrap_or("")
            .to_ascii_uppercase();
        if raw_type.contains("DATE") || raw_type.contains("TIME") {
            return "TIME";
        }
        let disp = meta
            .and_then(|m| m.display_name.as_deref())
            .unwrap_or("");
        let duration_like = DURATION_RE.is_match(col_name) || DURATION_RE.is_match(disp);
        if !duration_like && TIME_COL_RE.is_match(col_name) {
            return "TIME";
        }
        let is_quant = field
            .and_then(|f| f.group_type.as_deref())
            .map(|g| g.eq_ignore_ascii_case("q"))
            .unwrap_or(false);
        if !is_quant {
            return "DIMENSION";
        }
        if field.and_then(|f| f.is_primary) == Some(1) || ID_COL_RE.is_match(col_name) {
            return "DIMENSION";
        }
        let base_type = raw_type.split('(').next().unwrap_or("").trim();
        if !NUMERIC_TYPE_RE.is_match(base_type) {
            return "DIMENSION";
        }
        "METRIC"
    }
}

static SQL_PARAM_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"\$\{([A-Za-z_][A-Za-z0-9_]*)\}").unwrap());

/// SQL 参数注入器（替换 `${name}` 与系统变量 `CURRENT_USER_ID`、`CURRENT_USER_NAME`、`TODAY`、`NOW`）。
pub struct SqlParamInjector;

impl SqlParamInjector {
    fn sanitize_param_value(raw: &str) -> Result<String, GatewayError> {
        if raw.contains('\0')
            || raw.contains(';')
            || raw.contains("--")
            || raw.contains("/*")
            || raw.contains("*/")
        {
            return Err(GatewayError::BadRequest(
                "SQL 参数值包含非法控制字符或注释标记".to_string(),
            ));
        }
        Ok(raw.replace('\\', "\\\\").replace('\'', "''"))
    }

    pub fn inject(
        sql: &str,
        params: Option<&HashMap<String, String>>,
        user_id: Option<i64>,
        username: Option<&str>,
    ) -> Result<String, GatewayError> {
        if !sql.contains("${") {
            return Ok(sql.to_string());
        }
        let today = Local::now().format("%Y-%m-%d").to_string();
        let now = Local::now().format("%Y-%m-%d %H:%M:%S").to_string();
        let uid_str = user_id.map(|id| id.to_string()).unwrap_or_default();
        let uname_str = username.unwrap_or_default();

        let mut err: Option<GatewayError> = None;
        let replaced = SQL_PARAM_RE.replace_all(sql, |caps: &Captures| {
            if err.is_some() {
                return String::new();
            }
            let key = &caps[1];
            let raw_val: Option<&str> = match key {
                "CURRENT_USER_ID" => Some(uid_str.as_str()),
                "CURRENT_USER_NAME" => Some(uname_str),
                "TODAY" => Some(today.as_str()),
                "NOW" => Some(now.as_str()),
                other => params.and_then(|m| m.get(other).map(String::as_str)),
            };
            match raw_val {
                Some(v) => match Self::sanitize_param_value(v) {
                    Ok(safe) => safe,
                    Err(e) => {
                        err = Some(e);
                        String::new()
                    }
                },
                None => caps[0].to_string(),
            }
        });
        if let Some(e) = err {
            return Err(e);
        }
        Ok(replaced.into_owned())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sql_validator_blocks_injection_and_allows_safe_select() {
        assert!(BiSqlValidator::validate("SELECT id, name FROM dw_orders WHERE remark LIKE '%for update%' LIMIT 10").is_ok());
        assert!(BiSqlValidator::validate("DELETE FROM dw_orders").is_err());
        assert!(BiSqlValidator::validate("SELECT * FROM information_schema.tables").is_err());
        assert!(BiSqlValidator::validate("SELECT SLEEP(5)").is_err());
        assert!(BiSqlValidator::validate("SELECT 1; DROP TABLE users").is_err());
        assert!(BiSqlValidator::has_outer_limit("SELECT * FROM t LIMIT 5"));
        assert!(!BiSqlValidator::has_outer_limit("SELECT * FROM t WHERE id IN (SELECT id FROM u LIMIT 5)"));
    }

    #[test]
    fn calc_validator_enforces_whitelist() {
        assert!(BiSqlValidator::validate_calc_expression("ROUND(amount / 100, 2)").is_ok());
        assert!(BiSqlValidator::validate_calc_expression("SLEEP(1)").is_err());
        assert!(BiSqlValidator::validate_calc_expression("(SELECT 1)").is_err());
    }

    #[test]
    fn semantic_role_resolver_prioritizes_declared_and_excludes_duration() {
        let f = DatasetFieldVO {
            id: 1,
            table_id: 1,
            origin_name: Some("elapsed_time".to_string()),
            name: Some("耗时".to_string()),
            group_type: Some("q".to_string()),
            field_type: Some("BIGINT".to_string()),
            de_type: Some("2".to_string()),
            checked: Some(1),
            column_index: Some(0),
            ext_field: 0,
            is_primary: Some(0),
            field_length: None,
            semantic_role: None,
            role_source: None,
        };
        assert_eq!(SemanticRoleResolver::resolve_semantic_type("elapsed_time", Some(&f), None), "METRIC");
        assert_eq!(SemanticRoleResolver::resolve_semantic_type("create_time", Some(&f), None), "TIME");
        assert_eq!(SemanticRoleResolver::resolve_semantic_type("user_id", Some(&f), None), "DIMENSION");
    }

    #[test]
    fn sql_param_injector_substitutes_system_and_custom_vars_safely() {
        let mut params = HashMap::new();
        params.insert("dept".to_string(), "R&D's".to_string());
        let sql = "SELECT * FROM t WHERE uid = ${CURRENT_USER_ID} AND uname = '${CURRENT_USER_NAME}' AND dt = '${TODAY}' AND ts >= '${NOW}' AND dept = '${dept}'";
        let out = SqlParamInjector::inject(sql, Some(&params), Some(42), Some("alice")).unwrap();
        assert!(out.contains("uid = 42"));
        assert!(out.contains("uname = 'alice'"));
        assert!(out.contains("dept = 'R&D''s'"));
        assert!(!out.contains("${TODAY}"));
        assert!(!out.contains("${NOW}"));

        params.insert("bad".to_string(), "1; DROP TABLE users".to_string());
        assert!(SqlParamInjector::inject("SELECT * FROM t WHERE x = ${bad}", Some(&params), None, None).is_err());
    }
}
