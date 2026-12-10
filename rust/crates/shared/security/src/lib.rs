use axum::http::HeaderMap;
use gateway_kernel::GatewayError;
use once_cell::sync::Lazy;
use regex::Regex;
use serde::{Deserialize, Serialize};

/// Security check configuration (XSS filtering & allowed HTTP methods).
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SecurityCheckConfig {
    pub xss_enabled: bool,
    pub allowed_methods: Vec<String>,
}

impl Default for SecurityCheckConfig {
    fn default() -> Self {
        Self {
            xss_enabled: true,
            allowed_methods: vec![
                "GET".to_string(),
                "POST".to_string(),
                "PUT".to_string(),
                "DELETE".to_string(),
                "PATCH".to_string(),
                "OPTIONS".to_string(),
                "HEAD".to_string(),
            ],
        }
    }
}

static XSS_PATTERNS: Lazy<Vec<Regex>> = Lazy::new(|| {
    vec![
        Regex::new(r"(?i)<\s*script[^>]*>").expect("valid xss regex"),
        Regex::new(r"(?i)</\s*script\s*>").expect("valid xss regex"),
        Regex::new(r"(?i)javascript\s*:").expect("valid xss regex"),
        Regex::new(r"(?i)on(load|error|click|mouseover|focus|blur|submit)\s*=").expect("valid xss regex"),
        Regex::new(r"(?i)<\s*(iframe|object|embed|svg|img)[^>]*on\w+\s*=").expect("valid xss regex"),
    ]
});

/// Inspects request bodies for XSS payloads.
pub struct BodyXssChecker;

impl BodyXssChecker {
    pub fn check_bytes(body: &[u8]) -> Result<(), GatewayError> {
        let Ok(text) = std::str::from_utf8(body) else {
            return Ok(());
        };
        Self::check_str(text)
    }

    pub fn check_str(input: &str) -> Result<(), GatewayError> {
        for pat in XSS_PATTERNS.iter() {
            if pat.is_match(input) {
                return Err(GatewayError::BadRequest(
                    "potentially malicious XSS payload detected".to_string(),
                ));
            }
        }
        Ok(())
    }
}

/// Sets safe download headers for attachment responses.
pub struct DownloadSecurityHeaders;

impl DownloadSecurityHeaders {
    pub fn apply(headers: &mut HeaderMap) {
        headers.insert("X-Content-Type-Options", "nosniff".parse().unwrap());
        headers.insert("X-Download-Options", "noopen".parse().unwrap());
        headers.insert("Cache-Control", "no-store, no-cache, must-revalidate".parse().unwrap());
    }
}
