use axum::http::HeaderMap;
use base64::{engine::general_purpose::{STANDARD as BASE64_STD, URL_SAFE_NO_PAD as BASE64_URL_NO_PAD}, Engine as _};
use gateway_kernel::GatewayError;
use once_cell::sync::Lazy;
use regex::Regex;
use serde::{Deserialize, Serialize};
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};

/// Security check configuration (XSS filtering, SSRF guard, and allowed HTTP methods).
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SecurityCheckConfig {
    pub xss_enabled: bool,
    #[serde(default = "default_ssrf_enabled")]
    pub ssrf_enabled: bool,
    #[serde(default)]
    pub ssrf_allowed_hosts: Vec<String>,
    pub allowed_methods: Vec<String>,
}

fn default_ssrf_enabled() -> bool {
    true
}

impl Default for SecurityCheckConfig {
    fn default() -> Self {
        Self {
            xss_enabled: true,
            ssrf_enabled: true,
            ssrf_allowed_hosts: vec![
                "localhost".to_string(),
                "127.0.0.1".to_string(),
            ],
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

/// Base64 codec helper supporting standard and URL-safe variants.
pub struct Base64Codec;

impl Base64Codec {
    pub fn encode_std(input: &[u8]) -> String {
        BASE64_STD.encode(input)
    }

    pub fn decode_std(input: &str) -> Result<Vec<u8>, GatewayError> {
        BASE64_STD
            .decode(input.trim())
            .map_err(|e| GatewayError::BadRequest(format!("invalid base64 payload: {}", e)))
    }

    pub fn encode_url_no_pad(input: &[u8]) -> String {
        BASE64_URL_NO_PAD.encode(input)
    }

    pub fn decode_url_no_pad(input: &str) -> Result<Vec<u8>, GatewayError> {
        BASE64_URL_NO_PAD
            .decode(input.trim())
            .map_err(|e| GatewayError::BadRequest(format!("invalid url-safe base64 payload: {}", e)))
    }
}

/// Inspects request bodies for XSS payloads (including base64-encoded script/event snippets).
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

/// Server-Side Request Forgery (SSRF) guard for upstream target URLs and forwarded URL parameters.
pub struct SsrfGuard;

impl SsrfGuard {
    pub fn validate_target_url(raw_url: &str, allowed_hosts: &[String]) -> Result<(), GatewayError> {
        let trimmed = raw_url.trim();
        let after_scheme = trimmed
            .strip_prefix("http://")
            .or_else(|| trimmed.strip_prefix("https://"))
            .ok_or_else(|| GatewayError::BadRequest("SSRF guard only allows http/https URLs".to_string()))?;

        let authority = after_scheme.split('/').next().unwrap_or("");
        if authority.is_empty() || authority.contains('@') {
            return Err(GatewayError::BadRequest(
                "invalid or userinfo-bearing URL blocked by SSRF guard".to_string(),
            ));
        }

        let host = extract_host_from_authority(authority)?;
        let host_lower = host.to_ascii_lowercase();

        if allowed_hosts
            .iter()
            .any(|h| h.trim().eq_ignore_ascii_case(&host_lower))
        {
            return Ok(());
        }

        if host_lower == "localhost" || host_lower.ends_with(".localhost") || host_lower.ends_with(".local") || host_lower.ends_with(".internal") {
            return Err(GatewayError::Forbidden(format!(
                "blocked internal/loopback hostname by SSRF guard: {}",
                host
            )));
        }

        if let Ok(ip) = host_lower.parse::<IpAddr>() {
            if is_private_or_reserved_ip(ip) {
                return Err(GatewayError::Forbidden(format!(
                    "blocked private/reserved IP by SSRF guard: {}",
                    ip
                )));
            }
        }

        Ok(())
    }

    /// Scans query string or header values for internal/loopback/metadata URLs.
    pub fn check_url_like_value(value: &str, allowed_hosts: &[String]) -> Result<(), GatewayError> {
        let lower = value.to_ascii_lowercase();
        for marker in ["http://", "https://", "file://", "gopher://", "dict://"] {
            if let Some(pos) = lower.find(marker) {
                if !lower[pos..].starts_with("http://") && !lower[pos..].starts_with("https://") {
                    return Err(GatewayError::Forbidden(
                        "blocked non-HTTP scheme by SSRF guard".to_string(),
                    ));
                }
                let candidate = &value[pos..];
                let end_idx = candidate
                    .find(|c: char| c.is_whitespace() || matches!(c, '"' | '\'' | '&' | '>' | '<'))
                    .unwrap_or(candidate.len());
                Self::validate_target_url(&candidate[..end_idx], allowed_hosts)?;
            }
        }
        Ok(())
    }
}

fn extract_host_from_authority(authority: &str) -> Result<String, GatewayError> {
    if let Some(rest) = authority.strip_prefix('[') {
        let end_bracket = rest
            .find(']')
            .ok_or_else(|| GatewayError::BadRequest("malformed IPv6 host in URL".to_string()))?;
        Ok(rest[..end_bracket].to_string())
    } else if let Some((host, _port)) = authority.split_once(':') {
        Ok(host.to_string())
    } else {
        Ok(authority.to_string())
    }
}

fn is_private_or_reserved_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => is_private_or_reserved_v4(v4),
        IpAddr::V6(v6) => is_private_or_reserved_v6(v6),
    }
}

fn is_private_or_reserved_v4(v4: Ipv4Addr) -> bool {
    let octets = v4.octets();
    v4.is_loopback()
        || v4.is_private()
        || v4.is_link_local()
        || v4.is_unspecified()
        || v4.is_multicast()
        || v4.is_broadcast()
        // 100.64.0.0/10 CGNAT / carrier-grade NAT
        || (octets[0] == 100 && (octets[1] & 0xC0) == 64)
        // 192.0.0.0/24 IETF protocol assignments
        || (octets[0] == 192 && octets[1] == 0 && octets[2] == 0)
        // 198.18.0.0/15 benchmark testing
        || (octets[0] == 198 && (octets[1] == 18 || octets[1] == 19))
        // Cloud metadata IP 169.254.169.254 is also link-local
        || (octets[0] == 169 && octets[1] == 254)
}

fn is_private_or_reserved_v6(v6: Ipv6Addr) -> bool {
    if v6.is_loopback() || v6.is_unspecified() || v6.is_multicast() {
        return true;
    }
    if let Some(v4_mapped) = v6.to_ipv4_mapped() {
        return is_private_or_reserved_v4(v4_mapped);
    }
    let segs = v6.segments();
    // fc00::/7 unique local address & fe80::/10 link-local
    (segs[0] & 0xfe00) == 0xfc00 || (segs[0] & 0xffc0) == 0xfe80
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
