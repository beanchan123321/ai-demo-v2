//! Shared SQL query & pagination utilities (SSOT across all business domains).

/// Escapes `%`, `_`, and `\` for MySQL `LIKE ... ESCAPE '\\'` queries.
pub fn sql_like_escape(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    for ch in raw.chars() {
        match ch {
            '\\' | '%' | '_' => {
                out.push('\\');
                out.push(ch);
            }
            _ => out.push(ch),
        }
    }
    out
}

/// Builds a `%escaped%` substring pattern for MySQL `LIKE ? ESCAPE '\\'`.
/// Returns `None` if `raw` is `None` or blank after trimming.
pub fn sql_like_contains(raw: Option<&str>) -> Option<String> {
    raw.map(str::trim)
        .filter(|s| !s.is_empty())
        .map(|s| format!("%{}%", sql_like_escape(s)))
}

/// Normalized pagination bounds (`page >= 1`, `1 <= size <= max_size`, `offset = (page - 1) * size`).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct PageBounds {
    pub page: i64,
    pub size: i64,
    pub offset: i64,
}

impl PageBounds {
    pub fn new(page: Option<i64>, size: Option<i64>, default_size: i64, max_size: i64) -> Self {
        let max_s = max_size.max(1);
        let def_s = default_size.clamp(1, max_s);
        let p = page.unwrap_or(1).max(1);
        let s = size.unwrap_or(def_s).clamp(1, max_s);
        let offset = (p - 1).saturating_mul(s);
        Self {
            page: p,
            size: s,
            offset,
        }
    }

    pub fn from_i64(page: i64, size: i64, max_size: i64) -> Self {
        Self::new(Some(page), Some(size), size, max_size)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn like_escape_handles_wildcards_and_backslash() {
        assert_eq!(sql_like_escape("100%_test\\path"), r"100\%\_test\\path");
        assert_eq!(sql_like_contains(Some("  a_b%c  ")).as_deref(), Some(r"%a\_b\%c%"));
        assert_eq!(sql_like_contains(Some("   ")), None);
        assert_eq!(sql_like_contains(None), None);
    }

    #[test]
    fn page_bounds_clamps_values_safely() {
        let b = PageBounds::new(Some(0), Some(999), 20, 100);
        assert_eq!(b, PageBounds { page: 1, size: 100, offset: 0 });

        let b2 = PageBounds::new(Some(3), Some(20), 20, 100);
        assert_eq!(b2, PageBounds { page: 3, size: 20, offset: 40 });

        let b3 = PageBounds::new(None, None, 20, 200);
        assert_eq!(b3, PageBounds { page: 1, size: 20, offset: 0 });
    }
}
