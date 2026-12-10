use axum::http::HeaderMap;
use base64::{engine::general_purpose::STANDARD as BASE64_STD, Engine as _};
use gateway_kernel::GatewayError;
use jsonwebtoken::{decode, DecodingKey, Validation};
use once_cell::sync::Lazy;
use regex::Regex;
use serde::{Deserialize, Serialize};
use sm4::cipher::{BlockDecrypt, BlockEncrypt, KeyInit};
use sm4::Sm4;

/// Equivalent to `AuthProperties`.
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthConfig {
    pub enabled: bool,
    pub jwt_secret: String,
    pub whitelist_paths: Vec<String>,
    pub token_header: String,
    pub token_prefix: String,
}

impl Default for AuthConfig {
    fn default() -> Self {
        Self {
            enabled: true,
            jwt_secret: "change-me-in-production-secret-key".to_string(),
            whitelist_paths: vec![
                "/auth/login".to_string(),
                "/auth/captcha".to_string(),
                "/health".to_string(),
                "/actuator/health".to_string(),
            ],
            token_header: "Authorization".to_string(),
            token_prefix: "Bearer ".to_string(),
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct JwtClaims {
    pub sub: String,
    pub username: Option<String>,
    pub tenant_id: Option<String>,
    pub roles: Option<Vec<String>>,
    pub exp: usize,
}

impl AuthConfig {
    pub fn is_whitelisted(&self, path: &str) -> bool {
        self.whitelist_paths.iter().any(|w| {
            if let Some(prefix) = w.strip_suffix("/**") {
                path.starts_with(prefix)
            } else {
                path == w
            }
        })
    }

    pub fn verify_token(&self, headers: &HeaderMap) -> Result<JwtClaims, GatewayError> {
        if !self.enabled {
            return Ok(JwtClaims {
                sub: "anonymous".to_string(),
                username: Some("anonymous".to_string()),
                tenant_id: Some("default".to_string()),
                roles: Some(vec![]),
                exp: usize::MAX,
            });
        }

        let raw = headers
            .get(&self.token_header)
            .and_then(|v| v.to_str().ok())
            .ok_or_else(|| GatewayError::Unauthorized("missing authorization header".to_string()))?;

        let token = if !self.token_prefix.is_empty() {
            raw.strip_prefix(&self.token_prefix).unwrap_or(raw).trim()
        } else {
            raw.trim()
        };

        if token.is_empty() {
            return Err(GatewayError::Unauthorized("empty bearer token".to_string()));
        }

        let token_data = decode::<JwtClaims>(
            token,
            &DecodingKey::from_secret(self.jwt_secret.as_bytes()),
            &Validation::default(),
        )
        .map_err(|e| GatewayError::Unauthorized(format!("invalid token: {}", e)))?;

        Ok(token_data.claims)
    }
}

/// Equivalent to `SecurityCheckProperties`.
#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SecurityCheckConfig {
    pub xss_enabled: bool,
    pub sm4_enabled: bool,
    pub sm4_key_hex: String,
    pub allowed_methods: Vec<String>,
}

impl Default for SecurityCheckConfig {
    fn default() -> Self {
        Self {
            xss_enabled: true,
            sm4_enabled: false,
            // 16 bytes (32 hex chars) default key for local dev only
            sm4_key_hex: "0123456789abcdeffedcba9876543210".to_string(),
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

/// Equivalent to `BodyXssChecker`: inspects request bodies for XSS payloads.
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

/// Equivalent to `Sm4DecryptFilter` and `Sm4ResponseEncryptFilter` (PKCS#7 padded SM4 ECB).
pub struct Sm4Codec {
    key: [u8; 16],
}

impl Sm4Codec {
    pub fn from_hex(hex_str: &str) -> Result<Self, GatewayError> {
        let trimmed = hex_str.trim();
        if trimmed.len() != 32 {
            return Err(GatewayError::Internal(
                "SM4 key must be 16 bytes (32 hex chars)".to_string(),
            ));
        }
        let mut key = [0u8; 16];
        for i in 0..16 {
            key[i] = u8::from_str_radix(&trimmed[i * 2..i * 2 + 2], 16)
                .map_err(|e| GatewayError::Internal(format!("invalid SM4 hex key: {}", e)))?;
        }
        Ok(Self { key })
    }

    pub fn encrypt_to_base64(&self, plaintext: &[u8]) -> Result<String, GatewayError> {
        let cipher = Sm4::new(&self.key.into());
        let block_size = 16;
        let pad_len = block_size - (plaintext.len() % block_size);
        let mut padded = Vec::with_capacity(plaintext.len() + pad_len);
        padded.extend_from_slice(plaintext);
        padded.extend(std::iter::repeat(pad_len as u8).take(pad_len));

        for chunk in padded.chunks_exact_mut(block_size) {
            cipher.encrypt_block(chunk.into());
        }
        Ok(BASE64_STD.encode(padded))
    }

    pub fn decrypt_from_base64(&self, cipher_b64: &str) -> Result<Vec<u8>, GatewayError> {
        let cipher = Sm4::new(&self.key.into());
        let mut data = BASE64_STD
            .decode(cipher_b64.trim())
            .map_err(|e| GatewayError::BadRequest(format!("invalid SM4 base64 payload: {}", e)))?;
        if data.is_empty() || data.len() % 16 != 0 {
            return Err(GatewayError::BadRequest(
                "invalid SM4 ciphertext block length".to_string(),
            ));
        }
        for chunk in data.chunks_exact_mut(16) {
            cipher.decrypt_block(chunk.into());
        }
        let pad_val = *data.last().unwrap_or(&0) as usize;
        if pad_val == 0 || pad_val > 16 || data.len() < pad_val {
            return Err(GatewayError::BadRequest(
                "invalid SM4 PKCS7 padding".to_string(),
            ));
        }
        if !data[data.len() - pad_val..].iter().all(|&b| b as usize == pad_val) {
            return Err(GatewayError::BadRequest(
                "corrupted SM4 PKCS7 padding bytes".to_string(),
            ));
        }
        data.truncate(data.len() - pad_val);
        Ok(data)
    }
}

/// Equivalent to `DownloadSecurityHeaderFilter`: sets safe download headers.
pub struct DownloadSecurityHeaders;

impl DownloadSecurityHeaders {
    pub fn apply(headers: &mut HeaderMap) {
        headers.insert("X-Content-Type-Options", "nosniff".parse().unwrap());
        headers.insert("X-Download-Options", "noopen".parse().unwrap());
        headers.insert("Cache-Control", "no-store, no-cache, must-revalidate".parse().unwrap());
    }
}
