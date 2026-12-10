//! SM4/CBC/PKCS7 敏感凭据加解密（100% 兼容 Java `SecretCrypto` / `DatasourceConfigCipher` `ENCv1:` 格式）
//! 以及 `PublishedApiTokenCodec`（SHA-256 加盐摘要 + 定长比对防时序侧信道）。

use base64::engine::general_purpose::STANDARD as B64;
use base64::Engine;
use gateway_kernel::GatewayError;
use rand::RngCore;
use serde_json::Value;
use sha2::{Digest, Sha256};
use sm4::cipher::{BlockDecrypt, BlockEncrypt, KeyInit};
use sm4::Sm4;

pub const ENC_PREFIX: &str = "ENCv1:";

const SECRET_KEYS: &[&str] = &[
    "password",
    "sshpassword",
    "clientsecret",
    "keyvalue",
    "authkeyvalue",
    "accesstoken",
    "accesskeysecret",
    "secret",
    "token",
    "authorization",
    "cookie",
    "xapikey",
    "apikey",
    "refreshtoken",
    "privatekey",
];

#[derive(Clone)]
pub struct DatasourceConfigCipher {
    key: Option<[u8; 16]>,
}

impl DatasourceConfigCipher {
    pub fn new(raw_key: &str) -> Result<Self, GatewayError> {
        let trimmed = raw_key.trim();
        if trimmed.is_empty() {
            return Ok(Self { key: None });
        }
        let key = normalize_sm4_key(trimmed)?;
        Ok(Self { key: Some(key) })
    }

    pub fn is_encrypted(val: &str) -> bool {
        val.starts_with(ENC_PREFIX)
    }

    pub fn encrypt_value(&self, plain: &str) -> Result<String, GatewayError> {
        if plain.is_empty() || Self::is_encrypted(plain) {
            return Ok(plain.to_string());
        }
        let Some(key) = self.key else {
            return Ok(plain.to_string());
        };
        let mut iv = [0u8; 16];
        rand::thread_rng().fill_bytes(&mut iv);
        let cipher_bytes = sm4_cbc_encrypt(&key, &iv, plain.as_bytes());
        Ok(format!("{}{}:{}", ENC_PREFIX, B64.encode(iv), B64.encode(cipher_bytes)))
    }

    pub fn decrypt_value(&self, value: &str) -> Result<String, GatewayError> {
        if !Self::is_encrypted(value) {
            return Ok(value.to_string());
        }
        let Some(key) = self.key else {
            return Err(GatewayError::Internal(
                "未配置 DATASOURCE_SECRET_KEY，无法解密数据源密文".to_string(),
            ));
        };
        let body = &value[ENC_PREFIX.len()..];
        let Some((iv_b64, cipher_b64)) = body.split_once(':') else {
            return Err(GatewayError::Internal("密文格式非法（缺少 IV）".to_string()));
        };
        let iv_vec = B64
            .decode(iv_b64.trim())
            .map_err(|_| GatewayError::Internal("密文 IV Base64 解码失败".to_string()))?;
        if iv_vec.len() != 16 {
            return Err(GatewayError::Internal("密文 IV 长度非 16 字节".to_string()));
        }
        let mut iv = [0u8; 16];
        iv.copy_from_slice(&iv_vec);
        let cipher_bytes = B64
            .decode(cipher_b64.trim())
            .map_err(|_| GatewayError::Internal("密文内容 Base64 解码失败".to_string()))?;
        let plain_bytes = sm4_cbc_decrypt(&key, &iv, &cipher_bytes)?;
        String::from_utf8(plain_bytes)
            .map_err(|_| GatewayError::Internal("SM4 解密结果非合法 UTF-8".to_string()))
    }

    /// 递归加密 JSON 中的全部敏感字段（幂等；纯星号掩码值不重复加密）。
    pub fn encrypt_json(&self, raw_json: &str) -> String {
        self.transform_json(raw_json, TransformMode::Encrypt)
    }

    /// 递归解密 JSON 中的全部敏感字段（历史明文原样保留）。
    pub fn decrypt_json(&self, raw_json: &str) -> String {
        self.transform_json(raw_json, TransformMode::Decrypt)
    }

    /// 对外输出前脱敏：将所有敏感字段替换为 `******`。
    pub fn mask_json(&self, raw_json: &str) -> String {
        self.transform_json(raw_json, TransformMode::Mask)
    }

    fn transform_json(&self, raw_json: &str, mode: TransformMode) -> String {
        if raw_json.trim().is_empty() {
            return raw_json.to_string();
        }
        let Ok(mut root) = serde_json::from_str::<Value>(raw_json) else {
            return raw_json.to_string();
        };
        self.walk(&mut root, mode);
        serde_json::to_string(&root).unwrap_or_else(|_| raw_json.to_string())
    }

    fn walk(&self, node: &mut Value, mode: TransformMode) {
        match node {
            Value::Object(map) => {
                for (k, v) in map.iter_mut() {
                    if v.is_object() || v.is_array() {
                        self.walk(v, mode);
                    } else if let Value::String(s) = v {
                        if is_secret_key(k) && needs_transform(s) {
                            match mode {
                                TransformMode::Encrypt => {
                                    if let Ok(enc) = self.encrypt_value(s) {
                                        *s = enc;
                                    }
                                }
                                TransformMode::Decrypt => {
                                    if let Ok(dec) = self.decrypt_value(s) {
                                        *s = dec;
                                    }
                                }
                                TransformMode::Mask => {
                                    *s = "******".to_string();
                                }
                            }
                        }
                    }
                }
            }
            Value::Array(arr) => {
                for item in arr.iter_mut() {
                    if item.is_object() || item.is_array() {
                        self.walk(item, mode);
                    }
                }
            }
            _ => {}
        }
    }
}

#[derive(Clone, Copy)]
enum TransformMode {
    Encrypt,
    Decrypt,
    Mask,
}

fn is_secret_key(name: &str) -> bool {
    let norm: String = name
        .chars()
        .filter(|c| *c != '-' && *c != '_')
        .map(|c| c.to_ascii_lowercase())
        .collect();
    SECRET_KEYS.contains(&norm.as_str())
}

fn needs_transform(text: &str) -> bool {
    let t = text.trim();
    !t.is_empty() && !t.chars().all(|c| c == '*')
}

fn normalize_sm4_key(raw: &str) -> Result<[u8; 16], GatewayError> {
    if raw.len() == 32 && raw.chars().all(|c| c.is_ascii_hexdigit()) {
        let mut out = [0u8; 16];
        for i in 0..16 {
            out[i] = u8::from_str_radix(&raw[i * 2..i * 2 + 2], 16)
                .map_err(|_| GatewayError::Internal("SM4 hex 密钥解析失败".to_string()))?;
        }
        return Ok(out);
    }
    if let Ok(decoded) = B64.decode(raw) {
        if decoded.len() == 16 {
            let mut out = [0u8; 16];
            out.copy_from_slice(&decoded);
            return Ok(out);
        }
    }
    let bytes = raw.as_bytes();
    if bytes.len() == 16 {
        let mut out = [0u8; 16];
        out.copy_from_slice(bytes);
        return Ok(out);
    }
    Err(GatewayError::Internal(format!(
        "SM4 密钥长度非法：需要 16 字节（32位hex/Base64/16字符），实际 {} 字节",
        bytes.len()
    )))
}

fn sm4_cbc_encrypt(key: &[u8; 16], iv: &[u8; 16], plaintext: &[u8]) -> Vec<u8> {
    let cipher = Sm4::new(key.into());
    let pad_len = 16 - (plaintext.len() % 16);
    let mut padded = Vec::with_capacity(plaintext.len() + pad_len);
    padded.extend_from_slice(plaintext);
    padded.resize(plaintext.len() + pad_len, pad_len as u8);

    let mut out = Vec::with_capacity(padded.len());
    let mut prev = *iv;
    for chunk in padded.as_chunks::<16>().0 {
        let mut block = [0u8; 16];
        for i in 0..16 {
            block[i] = chunk[i] ^ prev[i];
        }
        let mut ga = block.into();
        cipher.encrypt_block(&mut ga);
        let encrypted: [u8; 16] = ga.into();
        out.extend_from_slice(&encrypted);
        prev = encrypted;
    }
    out
}

fn sm4_cbc_decrypt(key: &[u8; 16], iv: &[u8; 16], ciphertext: &[u8]) -> Result<Vec<u8>, GatewayError> {
    if ciphertext.is_empty() || !ciphertext.len().is_multiple_of(16) {
        return Err(GatewayError::Internal("SM4 密文长度不是 16 字节整数倍".to_string()));
    }
    let cipher = Sm4::new(key.into());
    let mut out = Vec::with_capacity(ciphertext.len());
    let mut prev = *iv;
    for &arr in ciphertext.as_chunks::<16>().0 {
        let mut ga = arr.into();
        cipher.decrypt_block(&mut ga);
        let dec: [u8; 16] = ga.into();
        for i in 0..16 {
            out.push(dec[i] ^ prev[i]);
        }
        prev = arr;
    }
    let pad = *out.last().unwrap_or(&0) as usize;
    if pad == 0 || pad > 16 || pad > out.len() {
        return Err(GatewayError::Internal("SM4 PKCS7 填充校验失败".to_string()));
    }
    if !out[out.len() - pad..].iter().all(|&b| b as usize == pad) {
        return Err(GatewayError::Internal("SM4 PKCS7 填充字节不一致".to_string()));
    }
    out.truncate(out.len() - pad);
    Ok(out)
}

// ======================== PublishedApiTokenCodec ========================

pub struct PublishedApiTokenCodec;

impl PublishedApiTokenCodec {
    pub fn new_salt() -> String {
        let mut bytes = [0u8; 16];
        rand::thread_rng().fill_bytes(&mut bytes);
        bytes.iter().map(|b| format!("{:02x}", b)).collect()
    }

    pub fn new_token() -> String {
        const CHARSET: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        let mut rng = rand::thread_rng();
        let mut buf = [0u8; 32];
        rng.fill_bytes(&mut buf);
        buf.iter()
            .map(|b| CHARSET[(*b as usize) % CHARSET.len()] as char)
            .collect()
    }

    pub fn hash(salt: &str, plaintext: &str) -> String {
        let mut h = Sha256::new();
        h.update(salt.as_bytes());
        h.update(plaintext.as_bytes());
        h.finalize().iter().map(|b| format!("{:02x}", b)).collect()
    }

    pub fn verify(salt: &str, stored_hash: &str, presented: &str) -> bool {
        if salt.is_empty() || stored_hash.is_empty() || presented.is_empty() {
            return false;
        }
        let computed = Self::hash(salt, presented);
        ct_eq(computed.as_bytes(), stored_hash.as_bytes())
    }

    pub fn verify_plain(stored: &str, presented: &str) -> bool {
        if stored.is_empty() || presented.is_empty() {
            return false;
        }
        ct_eq(stored.as_bytes(), presented.as_bytes())
    }
}


pub fn ct_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff = 0u8;
    for (&x, &y) in a.iter().zip(b.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sm4_cbc_json_roundtrip_and_mask() {
        let cipher = DatasourceConfigCipher::new("0123456789abcdef0123456789abcdef").unwrap();
        let raw = r#"{"host":"127.0.0.1","password":"secret123","ssh":{"sshPassword":"ssh-pw"}}"#;
        let enc = cipher.encrypt_json(raw);
        assert!(enc.contains("ENCv1:"));
        assert!(!enc.contains("secret123"));
        assert!(!enc.contains("ssh-pw"));

        let dec = cipher.decrypt_json(&enc);
        assert!(dec.contains("secret123"));
        assert!(dec.contains("ssh-pw"));

        let masked = cipher.mask_json(&enc);
        assert!(masked.contains("******"));
        assert!(!masked.contains("ENCv1:"));
    }

    #[test]
    fn published_api_token_salted_constant_time_verify() {
        let salt = PublishedApiTokenCodec::new_salt();
        let tok = PublishedApiTokenCodec::new_token();
        assert_eq!(salt.len(), 32);
        assert_eq!(tok.len(), 32);
        let h = PublishedApiTokenCodec::hash(&salt, &tok);
        assert!(PublishedApiTokenCodec::verify(&salt, &h, &tok));
        assert!(!PublishedApiTokenCodec::verify(&salt, &h, "wrong-token"));
    }
}
