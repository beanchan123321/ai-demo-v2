pub mod redact;
pub use redact::{is_resident_id_card, mask_api_keys, mask_phone, mask_resident_id_cards, mask_secret};

use axum::http::header::{
    CONTENT_DISPOSITION, CONTENT_SECURITY_POLICY, CONTENT_TYPE, HOST, ORIGIN, REFERER,
};
use axum::http::{HeaderMap, HeaderName, HeaderValue, Method};
use base64::{
    engine::general_purpose::{STANDARD as BASE64_STD, URL_SAFE_NO_PAD as BASE64_URL_NO_PAD},
    Engine as _,
};
use gateway_kernel::{
    bytes_to_lower_hex, constant_time_eq, percent_decode_once, GatewayError, PathGuardUtils,
};
use once_cell::sync::Lazy;
use rand::RngCore;
use regex::Regex;
use serde::{Deserialize, Serialize};
use sm3::{Digest, Sm3};
use sm4::cipher::{BlockDecrypt, BlockEncrypt, KeyInit};
use sm4::Sm4;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};

const SM4_MAC_DERIVE_SUFFIX: &str = "aidemo-sm4-mac";

/// Equivalent to `AuthProperties`: delegates authentication/RBAC to `admin-auth` `POST /api/auth/check`.
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthConfig {
    #[serde(default = "default_true")]
    pub enabled: bool,
    #[serde(default = "default_auth_check_url")]
    pub check_url: String,
    #[serde(default = "default_auth_connect_timeout_secs")]
    pub connect_timeout_secs: u64,
    #[serde(default = "default_auth_response_timeout_secs")]
    pub response_timeout_secs: u64,
    #[serde(default = "default_token_header")]
    pub token_header: String,
    #[serde(default = "default_auth_whitelist")]
    pub whitelist_paths: Vec<String>,
}

fn default_true() -> bool {
    true
}

fn default_false() -> bool {
    false
}

fn default_auth_check_url() -> String {
    "http://127.0.0.1:8084/api/auth/check".to_string()
}

fn default_auth_connect_timeout_secs() -> u64 {
    3
}

fn default_auth_response_timeout_secs() -> u64 {
    5
}

fn default_token_header() -> String {
    "Authorization".to_string()
}

fn default_auth_whitelist() -> Vec<String> {
    vec![
        "/api/admin/user/login".to_string(),
        "/api/admin/user/logout".to_string(),
        "/api/admin/user/captcha".to_string(),
        "/api/admin/config/public".to_string(),
        "/api/auth/health".to_string(),
        "/api/auth/refresh".to_string(),
        "/favicon.ico".to_string(),
    ]
}

impl Default for AuthConfig {
    fn default() -> Self {
        Self {
            enabled: true,
            check_url: default_auth_check_url(),
            connect_timeout_secs: default_auth_connect_timeout_secs(),
            response_timeout_secs: default_auth_response_timeout_secs(),
            token_header: default_token_header(),
            whitelist_paths: default_auth_whitelist(),
        }
    }
}

impl AuthConfig {
    pub fn is_whitelisted(&self, path: &str) -> bool {
        self.whitelist_paths
            .iter()
            .any(|w| PathGuardUtils::matches_segment_prefix(path, w))
    }
}

/// Equivalent to `SecurityProperties` + `SecurityCheckProperties` + `HttpMethodWhitelistFilter`.
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SecurityCheckConfig {
    #[serde(default = "default_true")]
    pub csrf_enabled: bool,
    #[serde(default = "default_false")]
    pub allow_null_origin: bool,
    #[serde(default = "default_true")]
    pub xss_enabled: bool,
    #[serde(default = "default_xss_scan_limit")]
    pub xss_body_scan_limit_bytes: usize,
    #[serde(default = "default_max_request_bytes")]
    pub xss_body_max_bytes: usize,
    #[serde(default = "default_xss_body_whitelist")]
    pub xss_body_whitelist_prefixes: Vec<String>,
    #[serde(default = "default_false")]
    pub ssrf_enabled: bool,
    #[serde(default)]
    pub ssrf_allowed_hosts: Vec<String>,
    #[serde(default = "default_false")]
    pub sm4_enabled: bool,
    #[serde(default = "default_false")]
    pub require_sm4_encryption: bool,
    #[serde(default = "default_true")]
    pub require_sm4_mac: bool,
    #[serde(default = "default_sm4_key_hex")]
    pub sm4_key_hex: String,
    #[serde(default = "default_max_request_bytes")]
    pub sm4_max_request_bytes: usize,
    #[serde(default = "default_sm4_max_response_bytes")]
    pub sm4_max_response_bytes: usize,
    #[serde(default = "default_sm4_whitelist")]
    pub sm4_whitelist_paths: Vec<String>,
    #[serde(default = "default_sm4_response_exclude_paths")]
    pub sm4_response_exclude_paths: Vec<String>,
    #[serde(default = "default_allowed_methods")]
    pub allowed_methods: Vec<String>,
    #[serde(default = "default_trusted_proxies")]
    pub trusted_proxies: Vec<String>,
}

fn default_xss_scan_limit() -> usize {
    64 * 1024
}

fn default_max_request_bytes() -> usize {
    10 * 1024 * 1024
}

fn default_sm4_max_response_bytes() -> usize {
    64 * 1024 * 1024
}

fn default_sm4_key_hex() -> String {
    "0123456789abcdeffedcba9876543210".to_string()
}

fn default_xss_body_whitelist() -> Vec<String> {
    vec![
        "/api/bi/dataset/".to_string(),
        "/api/bi/chart/".to_string(),
        "/api/bi/panel/".to_string(),
        "/api/warehouse/dataset/".to_string(),
    ]
}

fn default_sm4_whitelist() -> Vec<String> {
    vec![
        "/api/admin/user/logout".to_string(),
        "/api/auth/refresh".to_string(),
        "/api/auth/health".to_string(),
        "/api/auth/check".to_string(),
        "/favicon.ico".to_string(),
    ]
}

fn default_sm4_response_exclude_paths() -> Vec<String> {
    vec!["/api/warehouse/publish-api/open".to_string()]
}

fn default_allowed_methods() -> Vec<String> {
    vec![
        "GET".to_string(),
        "POST".to_string(),
        "HEAD".to_string(),
        "OPTIONS".to_string(),
    ]
}

fn default_trusted_proxies() -> Vec<String> {
    vec![
        "127.0.0.1".to_string(),
        "::1".to_string(),
        "10.0.0.0/8".to_string(),
        "172.16.0.0/12".to_string(),
        "192.168.0.0/16".to_string(),
    ]
}

impl Default for SecurityCheckConfig {
    fn default() -> Self {
        Self {
            csrf_enabled: true,
            allow_null_origin: false,
            xss_enabled: true,
            xss_body_scan_limit_bytes: default_xss_scan_limit(),
            xss_body_max_bytes: default_max_request_bytes(),
            xss_body_whitelist_prefixes: default_xss_body_whitelist(),
            ssrf_enabled: false,
            ssrf_allowed_hosts: Vec::new(),
            sm4_enabled: false,
            require_sm4_encryption: false,
            require_sm4_mac: true,
            sm4_key_hex: default_sm4_key_hex(),
            sm4_max_request_bytes: default_max_request_bytes(),
            sm4_max_response_bytes: default_sm4_max_response_bytes(),
            sm4_whitelist_paths: default_sm4_whitelist(),
            sm4_response_exclude_paths: default_sm4_response_exclude_paths(),
            allowed_methods: default_allowed_methods(),
            trusted_proxies: default_trusted_proxies(),
        }
    }
}

impl SecurityCheckConfig {
    pub fn is_sm4_whitelisted(&self, path: &str) -> bool {
        self.sm4_whitelist_paths
            .iter()
            .any(|w| PathGuardUtils::matches_segment_prefix(path, w))
    }

    pub fn should_encrypt_response_path(&self, path: &str) -> bool {
        if !PathGuardUtils::matches_segment_prefix(path, "/api/**") {
            return false;
        }
        !self
            .sm4_response_exclude_paths
            .iter()
            .any(|ex| PathGuardUtils::matches_segment_prefix(path, ex))
    }
}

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

/// Equivalent to `SecurityCheckFilter` CSRF same-origin validation.
pub struct CsrfChecker;

impl CsrfChecker {
    pub fn check(
        method: &Method,
        headers: &HeaderMap,
        allow_null_origin: bool,
    ) -> Result<(), GatewayError> {
        let is_state_changing = matches!(
            *method,
            Method::POST | Method::PUT | Method::DELETE | Method::PATCH
        );
        if !is_state_changing {
            return Ok(());
        }

        let origin_val = headers
            .get(ORIGIN)
            .and_then(|v| v.to_str().ok())
            .map(str::trim)
            .filter(|s| !s.is_empty());
        let referer_val = headers
            .get(REFERER)
            .and_then(|v| v.to_str().ok())
            .map(str::trim)
            .filter(|s| !s.is_empty());

        if origin_val.is_none() && referer_val.is_none() {
            return Ok(());
        }

        let Some(host_header) = headers
            .get(HOST)
            .and_then(|v| v.to_str().ok())
            .map(str::trim)
            .filter(|s| !s.is_empty())
        else {
            return Err(GatewayError::Forbidden(
                "检测到安全威胁: 缺少Host请求头".to_string(),
            ));
        };
        let target_host = strip_port_from_authority(host_header);

        for source in [origin_val, referer_val].into_iter().flatten() {
            if source.eq_ignore_ascii_case("null") {
                if allow_null_origin {
                    continue;
                }
                return Err(GatewayError::Forbidden(
                    "检测到安全威胁: 非法的跨站请求来源".to_string(),
                ));
            }

            let Some(source_host) = extract_url_host_ignoring_port(source) else {
                if allow_null_origin {
                    continue;
                }
                return Err(GatewayError::Forbidden(
                    "检测到安全威胁: 非法的跨站请求来源".to_string(),
                ));
            };

            if !source_host.eq_ignore_ascii_case(&target_host) {
                return Err(GatewayError::Forbidden(
                    "检测到安全威胁: CSRF同源校验失败".to_string(),
                ));
            }
        }
        Ok(())
    }
}

fn extract_url_host_ignoring_port(raw_url: &str) -> Option<String> {
    let after_scheme = raw_url
        .strip_prefix("http://")
        .or_else(|| raw_url.strip_prefix("https://"))?;
    let authority = after_scheme.split(['/', '?', '#']).next()?;
    if authority.is_empty() || authority.contains('@') {
        return None;
    }
    let host = strip_port_from_authority(authority);
    if host.is_empty() {
        None
    } else {
        Some(host)
    }
}

fn strip_port_from_authority(authority: &str) -> String {
    let trimmed = authority.trim();
    if let Some(rest) = trimmed.strip_prefix('[') {
        if let Some(end) = rest.find(']') {
            return rest[..end].to_string();
        }
    }
    if let Some((host, _port)) = trimmed.split_once(':') {
        host.to_string()
    } else {
        trimmed.to_string()
    }
}

static XSS_PATTERNS: Lazy<Vec<Regex>> = Lazy::new(|| {
    vec![
        Regex::new(r"(?i)<\s*script[^>]*>").expect("valid xss regex"),
        Regex::new(r"(?i)</\s*script\s*>").expect("valid xss regex"),
        Regex::new(r"(?i)javascript\s*:").expect("valid xss regex"),
        Regex::new(r"(?i)vbscript\s*:").expect("valid xss regex"),
        Regex::new(r"(?i)on(load|error|click|mouseover|focus|blur|submit|change|input)\s*=")
            .expect("valid xss regex"),
        Regex::new(r"(?i)<\s*(iframe|object|embed|svg|img|body|form)[^>]*on\w+\s*=")
            .expect("valid xss regex"),
        Regex::new(r"(?i)<\s*(iframe|object|embed)\b").expect("valid xss regex"),
        Regex::new(r"(?i)eval\s*\(").expect("valid xss regex"),
        Regex::new(r"(?i)expression\s*\(").expect("valid xss regex"),
        Regex::new(r"(?i)alert\s*\(").expect("valid xss regex"),
        Regex::new(r"(?i)document\s*\.").expect("valid xss regex"),
    ]
});

/// Equivalent to `SecurityCheckFilter` + `BodyXssChecker`.
pub struct BodyXssChecker;

impl BodyXssChecker {
    pub fn check_str(input: &str) -> Result<(), GatewayError> {
        for pat in XSS_PATTERNS.iter() {
            if pat.is_match(input) {
                return Err(GatewayError::Forbidden(
                    "检测到安全威胁: XSS攻击".to_string(),
                ));
            }
        }
        Ok(())
    }

    /// Scans query string with up to 2 rounds of URL decoding.
    pub fn check_query(query: &str) -> Result<(), GatewayError> {
        if query.is_empty() {
            return Ok(());
        }
        Self::check_str(query)?;
        let mut current = query.replace('+', " ");
        for _ in 0..2 {
            let Ok(decoded) = percent_decode_once(&current) else {
                break;
            };
            if decoded == current {
                break;
            }
            Self::check_str(&decoded)?;
            current = decoded;
        }
        Ok(())
    }

    /// Scans request headers, skipping `cookie`, `authorization`, `proxy-authorization`,
    /// `www-authenticate`, and `sec-ch-ua*`.
    pub fn check_headers(headers: &HeaderMap) -> Result<(), GatewayError> {
        for (name, val) in headers.iter() {
            let lower = name.as_str().to_ascii_lowercase();
            if lower == "cookie"
                || lower == "authorization"
                || lower == "proxy-authorization"
                || lower == "www-authenticate"
                || lower.starts_with("sec-ch-ua")
            {
                continue;
            }
            if let Ok(s) = val.to_str() {
                Self::check_str(s)?;
                let mut current = s.to_string();
                for _ in 0..2 {
                    let Ok(decoded) = percent_decode_once(&current) else {
                        break;
                    };
                    if decoded == current {
                        break;
                    }
                    Self::check_str(&decoded)?;
                    current = decoded;
                }
            }
        }
        Ok(())
    }

    /// Scans only the first `scan_limit` bytes of the body (default 64KB).
    pub fn check_body(body: &[u8], scan_limit: usize) -> Result<(), GatewayError> {
        if body.is_empty() {
            return Ok(());
        }
        let slice = if body.len() > scan_limit {
            &body[..scan_limit]
        } else {
            body
        };
        let text = String::from_utf8_lossy(slice);
        Self::check_str(&text)
    }

    pub fn is_body_whitelisted(path: &str, prefixes: &[String]) -> bool {
        prefixes
            .iter()
            .any(|p| PathGuardUtils::matches_segment_prefix(path, p))
    }
}

/// Equivalent to `Sm4Util`:
/// - Algorithm: `SM4/CBC/PKCS5Padding` + random 16-byte IV + Encrypt-then-MAC (`HMAC-SM3`)
/// - Derived MAC key: `macKeyHex = sm3Hex(sm4KeyHex + "aidemo-sm4-mac")`
/// - Wire payload: `Base64(ivHex[32] + cipherHex + macHex[64])` (for `SM4+BASE64`)
///   or raw `ivHex[32] + cipherHex + macHex[64]` (for `SM4`)
pub struct Sm4Codec {
    key: [u8; 16],
    mac_key_hex: String,
    require_mac: bool,
}

impl Sm4Codec {
    pub fn from_hex(hex_str: &str, require_mac: bool) -> Result<Self, GatewayError> {
        let trimmed = hex_str.trim();
        if trimmed.len() != 32 {
            return Err(GatewayError::Internal(
                "SM4 key must be 16 bytes (32 hex chars)".to_string(),
            ));
        }
        let key_bytes = hex_decode(trimmed)
            .map_err(|_| GatewayError::Internal("invalid SM4 hex key".to_string()))?;
        let mut key = [0u8; 16];
        key.copy_from_slice(&key_bytes);

        let derive_input = format!("{}{}", trimmed, SM4_MAC_DERIVE_SUFFIX);
        let mac_key_hex = sm3_hex(derive_input.as_bytes());

        Ok(Self {
            key,
            mac_key_hex,
            require_mac,
        })
    }

    /// Encrypts plaintext using SM4/CBC/PKCS5Padding + random 16B IV + EtM HMAC-SM3,
    /// returning `Base64(ivHex[32] + cipherHex + macHex[64])`.
    pub fn encrypt_to_base64(&self, plaintext: &[u8]) -> Result<String, GatewayError> {
        let raw_hex = self.encrypt_to_hex(plaintext)?;
        Ok(BASE64_STD.encode(raw_hex.as_bytes()))
    }

    /// Encrypts plaintext to `ivHex[32] + cipherHex + macHex[64]`.
    pub fn encrypt_to_hex(&self, plaintext: &[u8]) -> Result<String, GatewayError> {
        let mut iv = [0u8; 16];
        rand::thread_rng().fill_bytes(&mut iv);

        let cipher = Sm4::new(&self.key.into());
        let block_size = 16usize;
        let pad_len = block_size - (plaintext.len() % block_size);
        let mut padded = Vec::with_capacity(plaintext.len() + pad_len);
        padded.extend_from_slice(plaintext);
        padded.extend(std::iter::repeat_n(pad_len as u8, pad_len));

        let mut prev = iv;
        for chunk in padded.chunks_exact_mut(block_size) {
            for i in 0..block_size {
                chunk[i] ^= prev[i];
            }
            cipher.encrypt_block(chunk.into());
            prev.copy_from_slice(chunk);
        }

        let iv_hex = bytes_to_lower_hex(&iv);
        let cipher_hex = bytes_to_lower_hex(&padded);
        let iv_and_cipher = format!("{}{}", iv_hex, cipher_hex);
        let mac_hex = hmac_sm3_hex(self.mac_key_hex.as_bytes(), iv_and_cipher.as_bytes());
        Ok(format!("{}{}", iv_and_cipher, mac_hex))
    }

    /// Decrypts either `SM4+BASE64` (`is_base64 = true`) or raw `SM4` (`is_base64 = false`) payload.
    pub fn decrypt_payload(&self, payload: &[u8], is_base64: bool) -> Result<Vec<u8>, GatewayError> {
        let raw_str = std::str::from_utf8(payload)
            .map_err(|_| GatewayError::BadRequest("SM4密文不是有效的UTF-8文本".to_string()))?
            .trim();
        if raw_str.is_empty() {
            return Ok(Vec::new());
        }

        let hex_payload = if is_base64 {
            let decoded = BASE64_STD
                .decode(raw_str)
                .map_err(|_| GatewayError::BadRequest("SM4 Base64解码失败".to_string()))?;
            String::from_utf8(decoded)
                .map_err(|_| GatewayError::BadRequest("SM4解码结果不是有效文本".to_string()))?
        } else {
            raw_str.to_string()
        };

        let hex_trimmed = hex_payload.trim();
        let iv_and_cipher = self.verify_and_strip_mac(hex_trimmed)?;

        if iv_and_cipher.len() < 64 || !iv_and_cipher.len().is_multiple_of(32) {
            return Err(GatewayError::BadRequest("SM4密文长度不合法".to_string()));
        }

        let iv_bytes = hex_decode(&iv_and_cipher[..32])
            .map_err(|_| GatewayError::BadRequest("SM4 IV格式非法".to_string()))?;
        let mut data = hex_decode(&iv_and_cipher[32..])
            .map_err(|_| GatewayError::BadRequest("SM4密文Hex格式非法".to_string()))?;

        if data.is_empty() || !data.len().is_multiple_of(16) {
            return Err(GatewayError::BadRequest("SM4密文块长度不合法".to_string()));
        }

        let mut prev = [0u8; 16];
        prev.copy_from_slice(&iv_bytes);

        let cipher = Sm4::new(&self.key.into());
        let (chunks, _) = data.as_chunks_mut::<16>();
        for chunk in chunks {
            let next_prev = *chunk;
            cipher.decrypt_block(chunk.into());
            for i in 0..16 {
                chunk[i] ^= prev[i];
            }
            prev = next_prev;
        }

        let pad_val = *data.last().unwrap_or(&0) as usize;
        if pad_val == 0 || pad_val > 16 || data.len() < pad_val {
            return Err(GatewayError::BadRequest("SM4填充校验失败".to_string()));
        }
        let pad_start = data.len() - pad_val;
        if !data[pad_start..].iter().all(|&b| b as usize == pad_val) {
            return Err(GatewayError::BadRequest("SM4填充字节损坏".to_string()));
        }
        data.truncate(pad_start);
        Ok(data)
    }

    fn verify_and_strip_mac<'a>(&self, hex_str: &'a str) -> Result<&'a str, GatewayError> {
        if self.require_mac {
            if hex_str.len() < 128 {
                return Err(GatewayError::BadRequest("SM4报文缺少合法HMAC-SM3签名".to_string()));
            }
            let split = hex_str.len() - 64;
            let body_part = &hex_str[..split];
            let provided_mac = hex_str[split..].to_ascii_lowercase();
            let expected_mac = hmac_sm3_hex(self.mac_key_hex.as_bytes(), body_part.as_bytes());
            if !constant_time_eq(expected_mac.as_bytes(), provided_mac.as_bytes()) {
                return Err(GatewayError::BadRequest("SM4 HMAC-SM3完整性校验失败".to_string()));
            }
            Ok(body_part)
        } else {
            // Legacy compatibility: when requireSm4Mac=false, strip valid trailing 64-hex MAC if len >= 128
            if hex_str.len() >= 128 {
                let split = hex_str.len() - 64;
                let body_part = &hex_str[..split];
                let provided_mac = hex_str[split..].to_ascii_lowercase();
                let expected_mac = hmac_sm3_hex(self.mac_key_hex.as_bytes(), body_part.as_bytes());
                if constant_time_eq(expected_mac.as_bytes(), provided_mac.as_bytes()) {
                    return Ok(body_part);
                }
            }
            Ok(hex_str)
        }
    }

    /// Checks whether a response Content-Type should be encrypted by `Sm4ResponseEncryptFilter`.
    /// Only encrypts `application/json`, `application/*+json`, and `text/plain`.
    /// Explicitly skips SSE (`text/event-stream`) and binary types.
    pub fn should_encrypt_content_type(content_type: Option<&str>) -> bool {
        let Some(ct) = content_type else {
            return false;
        };
        let mime = ct.split(';').next().unwrap_or("").trim().to_ascii_lowercase();
        if mime == "text/event-stream" {
            return false;
        }
        mime == "application/json"
            || mime == "text/plain"
            || (mime.starts_with("application/") && mime.ends_with("+json"))
    }
}

fn sm3_hex(data: &[u8]) -> String {
    let digest = Sm3::digest(data);
    bytes_to_lower_hex(&digest)
}

/// Standard RFC 2104 HMAC-SM3 (64-byte block size) returning lowercase 64-char hex.
fn hmac_sm3_hex(key: &[u8], data: &[u8]) -> String {
    let mut k_block = [0u8; 64];
    if key.len() > 64 {
        let hashed = Sm3::digest(key);
        k_block[..hashed.len()].copy_from_slice(&hashed);
    } else {
        k_block[..key.len()].copy_from_slice(key);
    }

    let mut ipad = [0u8; 64];
    let mut opad = [0u8; 64];
    for i in 0..64 {
        ipad[i] = k_block[i] ^ 0x36;
        opad[i] = k_block[i] ^ 0x5c;
    }

    let mut inner = Sm3::new();
    inner.update(ipad);
    inner.update(data);
    let inner_hash = inner.finalize();

    let mut outer = Sm3::new();
    outer.update(opad);
    outer.update(inner_hash);
    let outer_hash = outer.finalize();
    bytes_to_lower_hex(&outer_hash)
}

fn hex_decode(hex: &str) -> Result<Vec<u8>, ()> {
    if !hex.len().is_multiple_of(2) {
        return Err(());
    }
    let bytes = hex.as_bytes();
    let mut out = Vec::with_capacity(bytes.len() / 2);
    for i in (0..bytes.len()).step_by(2) {
        let hi = hex_val(bytes[i])?;
        let lo = hex_val(bytes[i + 1])?;
        out.push((hi << 4) | lo);
    }
    Ok(out)
}

fn hex_val(b: u8) -> Result<u8, ()> {
    match b {
        b'0'..=b'9' => Ok(b - b'0'),
        b'a'..=b'f' => Ok(b - b'a' + 10),
        b'A'..=b'F' => Ok(b - b'A' + 10),
        _ => Err(()),
    }
}

/// Optional opt-in SSRF guard for explicit callback URL headers (disabled by default to avoid
/// blocking internal Docker/K8s microservice addresses).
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

        let host = strip_port_from_authority(authority);
        let host_lower = host.to_ascii_lowercase();

        if allowed_hosts
            .iter()
            .any(|h| h.trim().eq_ignore_ascii_case(&host_lower))
        {
            return Ok(());
        }

        if host_lower == "localhost"
            || host_lower.ends_with(".localhost")
            || host_lower.ends_with(".local")
            || host_lower.ends_with(".internal")
        {
            return Err(GatewayError::Forbidden(
                "检测到安全威胁: 非法的回调地址".to_string(),
            ));
        }

        if let Ok(ip) = host_lower.parse::<IpAddr>() {
            if is_private_or_reserved_ip(ip) {
                return Err(GatewayError::Forbidden(
                    "检测到安全威胁: 非法的内网回调地址".to_string(),
                ));
            }
        }
        Ok(())
    }

    pub fn check_url_like_value(value: &str, allowed_hosts: &[String]) -> Result<(), GatewayError> {
        let lower = value.to_ascii_lowercase();
        for marker in ["http://", "https://", "file://", "gopher://", "dict://"] {
            if let Some(pos) = lower.find(marker) {
                if !lower[pos..].starts_with("http://") && !lower[pos..].starts_with("https://") {
                    return Err(GatewayError::Forbidden(
                        "检测到安全威胁: 不允许的协议类型".to_string(),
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
        || (octets[0] == 100 && (octets[1] & 0xC0) == 64)
        || (octets[0] == 192 && octets[1] == 0 && octets[2] == 0)
        || (octets[0] == 198 && (octets[1] == 18 || octets[1] == 19))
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
    (segs[0] & 0xfe00) == 0xfc00 || (segs[0] & 0xffc0) == 0xfe80
}

/// Equivalent to `DownloadSecurityHeaderFilter`:
/// - Always adds `X-Content-Type-Options: nosniff` to every response.
/// - For download-like Content-Types (pdf/office/zip/octet-stream/yaml/xml/csv/plain),
///   adds `Content-Disposition: attachment` and `Content-Security-Policy: sandbox` if absent.
pub struct DownloadSecurityHeaders;

impl DownloadSecurityHeaders {
    pub fn apply(headers: &mut HeaderMap) {
        headers.insert(
            HeaderName::from_static("x-content-type-options"),
            HeaderValue::from_static("nosniff"),
        );

        // Skip adding attachment/sandbox on SM4-encrypted JSON responses (`X-Encrypt-Type` present)
        if headers.contains_key("x-encrypt-type") {
            return;
        }

        let is_download_ct = headers
            .get(CONTENT_TYPE)
            .and_then(|v| v.to_str().ok())
            .map(is_download_content_type)
            .unwrap_or(false);

        if is_download_ct {
            headers
                .entry(CONTENT_DISPOSITION)
                .or_insert_with(|| HeaderValue::from_static("attachment"));
            headers
                .entry(CONTENT_SECURITY_POLICY)
                .or_insert_with(|| HeaderValue::from_static("sandbox"));
        }
    }
}

fn is_download_content_type(ct: &str) -> bool {
    let mime = ct.split(';').next().unwrap_or("").trim().to_ascii_lowercase();
    mime == "application/pdf"
        || mime == "application/zip"
        || mime == "application/x-zip-compressed"
        || mime == "application/octet-stream"
        || mime == "application/msword"
        || mime == "application/xml"
        || mime == "text/xml"
        || mime == "text/csv"
        || mime == "text/plain"
        || mime == "application/x-yaml"
        || mime == "text/yaml"
        || mime.starts_with("application/vnd.ms-")
        || mime.starts_with("application/vnd.openxmlformats-officedocument.")
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::http::{header, HeaderValue, Method};

    #[test]
    fn sm4_cbc_hmac_sm3_roundtrip_and_tamper_detection() {
        let codec = Sm4Codec::from_hex("0123456789abcdeffedcba9876543210", true).unwrap();
        let plain = br#"{"username":"admin","ok":true}"#;
        let b64 = codec.encrypt_to_base64(plain).unwrap();
        let dec = codec.decrypt_payload(b64.as_bytes(), true).unwrap();
        assert_eq!(dec, plain);

        // 篡改密文或 MAC 必须被 HMAC-SM3 验签拒绝
        let mut tampered = b64.into_bytes();
        let last = tampered.len() - 2;
        tampered[last] = if tampered[last] == b'A' { b'B' } else { b'A' };
        assert!(codec.decrypt_payload(&tampered, true).is_err());
    }

    #[test]
    fn sm4_content_type_skips_sse_and_binary() {
        assert!(Sm4Codec::should_encrypt_content_type(Some("application/json")));
        assert!(Sm4Codec::should_encrypt_content_type(Some("application/json;charset=UTF-8")));
        assert!(Sm4Codec::should_encrypt_content_type(Some("text/plain")));
        assert!(!Sm4Codec::should_encrypt_content_type(Some("text/event-stream")));
        assert!(!Sm4Codec::should_encrypt_content_type(Some("application/octet-stream")));
        assert!(!Sm4Codec::should_encrypt_content_type(None));
    }

    #[test]
    fn csrf_checks_same_origin_and_blocks_null_origin() {
        let mut h = HeaderMap::new();
        h.insert(header::HOST, HeaderValue::from_static("admin.example.com:8080"));
        h.insert(header::ORIGIN, HeaderValue::from_static("https://admin.example.com"));
        assert!(CsrfChecker::check(&Method::POST, &h, false).is_ok());

        h.insert(header::ORIGIN, HeaderValue::from_static("https://evil.com"));
        assert!(CsrfChecker::check(&Method::POST, &h, false).is_err());

        h.insert(header::ORIGIN, HeaderValue::from_static("null"));
        assert!(CsrfChecker::check(&Method::POST, &h, false).is_err());
        assert!(CsrfChecker::check(&Method::GET, &h, false).is_ok());

        // Referer must still be checked even when Origin is valid
        let mut h2 = HeaderMap::new();
        h2.insert(header::HOST, HeaderValue::from_static("admin.example.com"));
        h2.insert(header::ORIGIN, HeaderValue::from_static("https://admin.example.com"));
        h2.insert(header::REFERER, HeaderValue::from_static("https://evil.com/attack"));
        assert!(CsrfChecker::check(&Method::POST, &h2, false).is_err());
    }

    #[test]
    fn xss_checker_detects_script_and_skips_bi_whitelist() {
        assert!(BodyXssChecker::check_str("normal text 123").is_ok());
        assert!(BodyXssChecker::check_str("<script>alert(1)</script>").is_err());
        assert!(BodyXssChecker::check_str("alert(1)").is_err());
        assert!(BodyXssChecker::check_str("document.cookie").is_err());
        assert!(BodyXssChecker::check_query("q=%253Cscript%253Ealert(1)%253C%2Fscript%253E").is_err());

        let mut hdrs = HeaderMap::new();
        hdrs.insert("x-custom", HeaderValue::from_static("%253Cscript%253E"));
        assert!(BodyXssChecker::check_headers(&hdrs).is_err());

        let wl = vec!["/api/bi/dataset/".to_string()];
        assert!(BodyXssChecker::is_body_whitelisted("/api/bi/dataset/query", &wl));
        assert!(!BodyXssChecker::is_body_whitelisted("/api/bi/dataset2/query", &wl));
        assert!(!BodyXssChecker::is_body_whitelisted("/api/admin/user", &wl));
    }

    #[test]
    fn download_security_headers_sets_nosniff_and_sandbox() {
        let mut h = HeaderMap::new();
        h.insert(header::CONTENT_TYPE, HeaderValue::from_static("application/pdf"));
        DownloadSecurityHeaders::apply(&mut h);
        assert_eq!(h.get("x-content-type-options").unwrap(), "nosniff");
        assert!(h.get(header::CONTENT_DISPOSITION).is_some());
        assert_eq!(h.get("content-security-policy").unwrap(), "sandbox");
    }
}
