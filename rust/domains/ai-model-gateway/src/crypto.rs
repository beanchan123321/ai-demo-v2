//! AES-256-GCM 密钥加解密与脱敏服务，完全兼容 Java `AES/GCM/NoPadding` 存储格式：
//! `Base64(12-byte IV || ciphertext || 16-byte GCM tag)`。

use base64::engine::general_purpose::STANDARD as BASE64;
use base64::Engine;
use gateway_kernel::GatewayError;
use rand::RngCore;
use ring::aead::{Aad, LessSafeKey, Nonce, UnboundKey, AES_256_GCM};
use tracing::warn;

const GCM_IV_LENGTH: usize = 12;
const KEY_LENGTH_BYTES: usize = 32;
const MASK_PREFIX_LENGTH: usize = 3;
const MASK_SUFFIX_LENGTH: usize = 4;
const MASK_THRESHOLD_LENGTH: usize = 7;

#[derive(Clone)]
pub struct AesCryptoService {
    key_bytes: [u8; KEY_LENGTH_BYTES],
}

impl AesCryptoService {
    /// 从 Base64 编码的 32 字节密钥构造；若为空则生成进程内临时随机密钥并告警。
    pub fn new(configured_key_base64: Option<&str>) -> Result<Self, GatewayError> {
        if let Some(raw) = configured_key_base64.map(str::trim).filter(|s| !s.is_empty()) {
            let decoded = BASE64
                .decode(raw)
                .map_err(|_| GatewayError::Internal("ai-gateway.aes-key Base64 解码失败".to_string()))?;
            if decoded.len() != KEY_LENGTH_BYTES {
                return Err(GatewayError::Internal(
                    "ai-gateway.aes-key 必须为 32 字节 Base64 编码".to_string(),
                ));
            }
            let mut key_bytes = [0u8; KEY_LENGTH_BYTES];
            key_bytes.copy_from_slice(&decoded);
            return Ok(Self { key_bytes });
        }

        let mut key_bytes = [0u8; KEY_LENGTH_BYTES];
        rand::thread_rng().fill_bytes(&mut key_bytes);
        warn!("未配置 AI_GATEWAY_AES_KEY，已生成进程内临时 AES 密钥（重启后密文将无法解密）");
        Ok(Self { key_bytes })
    }

    fn build_key(&self) -> Result<LessSafeKey, GatewayError> {
        let unbound = UnboundKey::new(&AES_256_GCM, &self.key_bytes)
            .map_err(|_| GatewayError::Internal("初始化 AES-256-GCM 密钥失败".to_string()))?;
        Ok(LessSafeKey::new(unbound))
    }

    /// 使用 AES-256-GCM 加密明文，输出 `Base64(IV + 密文 + Tag)`；空输入返回空串。
    pub fn encrypt(&self, plain_text: &str) -> Result<String, GatewayError> {
        if plain_text.trim().is_empty() {
            return Ok(String::new());
        }
        let mut iv = [0u8; GCM_IV_LENGTH];
        rand::thread_rng().fill_bytes(&mut iv);
        let nonce = Nonce::assume_unique_for_key(iv);
        let key = self.build_key()?;

        let mut in_out = plain_text.as_bytes().to_vec();
        key.seal_in_place_append_tag(nonce, Aad::empty(), &mut in_out)
            .map_err(|_| GatewayError::Internal("API Key 加密失败".to_string()))?;

        let mut combined = Vec::with_capacity(GCM_IV_LENGTH + in_out.len());
        combined.extend_from_slice(&iv);
        combined.extend_from_slice(&in_out);
        Ok(BASE64.encode(combined))
    }

    /// 解密 `Base64(IV + 密文 + Tag)` 格式的密文；空输入返回空串。
    pub fn decrypt(&self, cipher_text: &str) -> Result<String, GatewayError> {
        if cipher_text.trim().is_empty() {
            return Ok(String::new());
        }
        let decoded = BASE64
            .decode(cipher_text.trim())
            .map_err(|_| GatewayError::Internal("API Key 解密失败".to_string()))?;
        if decoded.len() <= GCM_IV_LENGTH {
            return Err(GatewayError::Internal("API Key 密文损坏".to_string()));
        }
        let (iv_slice, ct_slice) = decoded.split_at(GCM_IV_LENGTH);
        let mut iv = [0u8; GCM_IV_LENGTH];
        iv.copy_from_slice(iv_slice);
        let nonce = Nonce::assume_unique_for_key(iv);
        let key = self.build_key()?;

        let mut buf = ct_slice.to_vec();
        let plain = key
            .open_in_place(nonce, Aad::empty(), &mut buf)
            .map_err(|_| GatewayError::Internal("API Key 解密失败".to_string()))?;
        String::from_utf8(plain.to_vec())
            .map_err(|_| GatewayError::Internal("API Key 明文非合法 UTF-8".to_string()))
    }

    /// 对明文 API Key 脱敏：保留前 3 位与后 4 位，中间以 `****` 掩盖。
    pub fn mask(&self, plain_key: &str) -> String {
        let trimmed = plain_key.trim();
        if trimmed.is_empty() {
            return String::new();
        }
        let chars: Vec<char> = trimmed.chars().collect();
        if chars.len() <= MASK_THRESHOLD_LENGTH {
            return "****".to_string();
        }
        let prefix: String = chars[..MASK_PREFIX_LENGTH].iter().collect();
        let suffix: String = chars[chars.len() - MASK_SUFFIX_LENGTH..].iter().collect();
        format!("{}****{}", prefix, suffix)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn roundtrip_and_mask() {
        let key_b64 = BASE64.encode([7u8; 32]);
        let svc = AesCryptoService::new(Some(&key_b64)).unwrap();
        let plain = "sk-test-1234567890abcdef";
        let ct = svc.encrypt(plain).unwrap();
        assert_ne!(ct, plain);
        assert_eq!(svc.decrypt(&ct).unwrap(), plain);
        assert_eq!(svc.mask(plain), "sk-****cdef");
        assert_eq!(svc.mask("short"), "****");
        assert_eq!(svc.mask(""), "");
        assert_eq!(svc.encrypt("").unwrap(), "");
        assert_eq!(svc.decrypt("").unwrap(), "");
    }
}
