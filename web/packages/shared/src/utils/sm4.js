import { sm4, sm3 } from 'sm-crypto';

// 密钥仅支持构建期注入（VITE_SM4_KEY，写在 ai-admin/.env.local，已被 git 忽略）。
// 【等保要求】禁止在源码中内置回退密钥；必须与网关环境变量 SM4_KEY 完全一致，
// 否则加密请求会被网关以 400 拒绝。
const SM4_KEY = import.meta.env?.VITE_SM4_KEY || '';

/** 【等保要求】加密/解密前校验密钥已配置，未配置时显式报错而非静默降级为明文 */
function requireSm4Key() {
  if (!SM4_KEY) {
    throw new Error(
      'SM4 密钥未配置：请在 ai-admin/.env.local 设置 VITE_SM4_KEY（与后端 SM4_KEY 一致，参考根目录 .env.example）'
    );
  }
}

// 双向加密开关：构建期可用 VITE_SM4_REQUEST_ENCRYPT=false / VITE_SM4_RESPONSE_DECRYPT=false
// 分别关闭上行加密、下行解密（配合网关 Nacos 开关 aidemo.security.require-sm4-encryption /
// sm4-response-encryption 使用）。默认都开启。
const REQUEST_ENCRYPT_ENABLED = (import.meta.env?.VITE_SM4_REQUEST_ENCRYPT ?? 'true') !== 'false';
export const RESPONSE_DECRYPT_ENABLED = (import.meta.env?.VITE_SM4_RESPONSE_DECRYPT ?? 'true') !== 'false';

/**
 * SM4 报文完整性认证（Encrypt-then-MAC，HMAC-SM3）：
 * 开启后上行密文末尾追加 64 字符 MAC，下行密文解密前先验 MAC，篡改即报错。
 * 必须与网关 Nacos aidemo.security.require-sm4-mac 同值（紧急回退时双侧同步置 false 并重建前端）。
 * MAC 密钥由 SM4 主密钥派生：sm3(SM4_KEY + 盐)，与后端 Sm4Util.deriveMacKeyHex 一致。
 */
const SM4_HMAC_ENABLED = (import.meta.env?.VITE_SM4_HMAC ?? 'true') !== 'false';
const MAC_KEY_SALT = 'aidemo-sm4-mac';
const MAC_HEX_LENGTH = 64;

/** 派生 MAC 密钥（hex）。sm3(string) 按 UTF-8 字节哈希，与后端 getBytes(UTF_8) 一致 */
function deriveMacKey() {
  return sm3(SM4_KEY + MAC_KEY_SALT);
}

/* 【跨语言互操作向量】key=0123456789abcdeffedcba9876543210 时（与后端 Sm4UtilMacTest 对应）：
 *   macKey = sm3(key + 'aidemo-sm4-mac')
 *          = '219cc76ae23b54d7dabfd8ce3ce2eb88764dd955a13f383415d15090400fb56f'
 *   hmac   = sm3('0123456789abcdef0123456789abcdef', {mode:'hmac', key: macKey})
 *          = 'ef43b9c6b4b34f458d95ef05c08791c9aa2728ac1c0f7cf4a059f94eef5b0bb0'
 * 浏览器控制台可执行以上两行自检，结果应与注释一致（2026-10-23 与 BouncyCastle 双向实算）。 */

/**
 * 标准 HMAC-SM3（sm-crypto 内建 RFC2104 实现）。
 * MAC 输入统一为 hex 串本身的 ASCII/UTF-8 字节（与后端 Sm4Util.hmacSm3Hex 的
 * data.getBytes(UTF_8) 一致）——不要先做 hex 解码，否则与后端字节流不同导致校验失败。
 */
function hmacSm3(dataStr, macKeyHex) {
  return sm3(dataStr, { mode: 'hmac', key: macKeyHex });
}

/** 响应头是否标记为 SM4 加密（网关 Sm4ResponseEncryptFilter 下发） */
export function isSm4EncryptedResponse(headerValue) {
  return /^SM4(\+BASE64)?$/i.test(String(headerValue || ''));
}

/**
 * 解密网关下行的 SM4+BASE64 响应体（与后端 Sm4Util.encryptToIvPrefixedHex 互通）。
 * 报文格式：Base64( ivHex(32字符) + cipherHex + macHex(64字符) )，SM4-CBC/PKCS7 + HMAC-SM3。
 * @param {string} payload Base64 密文
 * @returns {string} 明文
 */
export function decryptResponseData(payload) {
  if (typeof payload !== 'string' || !payload) {
    throw new Error('SM4响应密文为空');
  }
  requireSm4Key();
  const raw = atob(payload);
  // 至少 32 字符 IV + 16 字节(32字符)一个分组密文
  if (raw.length < 64 || /[^0-9a-fA-F]/.test(raw)) {
    throw new Error('SM4响应密文格式错误');
  }
  let ivAndCipher = raw;
  if (SM4_HMAC_ENABLED) {
    // EtM：末尾 64 字符是 HMAC-SM3 认证码，先校验再解密
    if (raw.length < 64 + MAC_HEX_LENGTH) {
      throw new Error('SM4响应密文缺少完整性认证码');
    }
    ivAndCipher = raw.slice(0, raw.length - MAC_HEX_LENGTH);
    const mac = raw.slice(-MAC_HEX_LENGTH);
    if (hmacSm3(ivAndCipher, deriveMacKey()) !== mac.toLowerCase()) {
      throw new Error('SM4响应完整性校验失败（数据可能被篡改）');
    }
  }
  const ivHex = ivAndCipher.slice(0, 32);
  const cipherHex = ivAndCipher.slice(32);
  return sm4.decrypt(cipherHex, SM4_KEY, { mode: 'cbc', iv: ivHex, padding: 'pkcs#7' });
}

export default class Sm4Util {
  encrypt(plainText) {
    requireSm4Key();
    // Generate random 16-byte IV
    const ivBytes = crypto.getRandomValues(new Uint8Array(16));
    const ivHex = Array.from(ivBytes)
      .map(b => b.toString(16).padStart(2, '0'))
      .join('');

    // SM4-CBC encrypt → hex ciphertext
    const cipherHex = sm4.encrypt(plainText, SM4_KEY, {
      mode: 'cbc',
      iv: ivHex,
      padding: 'pkcs#7'
    });

    // EtM：上行密文末尾追加 HMAC-SM3 认证码（网关解密前校验）
    const ivAndCipher = ivHex + cipherHex;
    const mac = SM4_HMAC_ENABLED ? hmacSm3(ivAndCipher, deriveMacKey()) : '';

    // Return Base64(IV_hex + ciphertext_hex + mac_hex)
    return btoa(ivAndCipher + mac);
  }
}

/** 网关 SM4 白名单（明文放行）：登出无敏感凭据走明文（Sm4DecryptFilter.isWhitelistPath 同样放行）。
 * 登录/注册不在白名单：请求体携带账号密码，与其他写请求一样强制 SM4 加密。 */
const AUTH_PATHS = ['/admin/user/logout'];

/** 与网关 Sm4DecryptFilter.needsBodyHandling 对齐的写方法集合 */
const BODY_METHODS = new Set(['post', 'put', 'delete', 'patch']);

/**
 * 对 axios 请求配置做 SM4 加密预处理（纯函数，可单测）。
 *
 * 规则：
 * - 仅 POST/PUT/DELETE/PATCH 参与，认证白名单路径跳过。
 * - 带请求体：整体加密为 Base64(ivHex + cipherHex)，以 text/plain 发送并附带加密标识头。
 * - FormData（multipart 上传）或空体：不加密，仅附带标识头由网关透传
 *   （网关对 multipart/空体本身不解密，但强制加密模式下无标识头会被 400 拒绝）。
 *
 * @param {object} config axios 请求配置
 * @returns {boolean} 请求体是否已加密
 */
export function encryptRequestConfig(config) {
  if (!config) return false;
  if (!REQUEST_ENCRYPT_ENABLED) return false;

  const method = (config.method || 'get').toLowerCase();
  if (!BODY_METHODS.has(method)) return false;

  const url = config.url || '';
  if (AUTH_PATHS.some(path => url.startsWith(path))) return false;

  config.headers = config.headers || {};
  config.headers['X-Encrypt-Type'] = 'SM4+BASE64';

  const data = config.data;
  const isFormData = typeof FormData !== 'undefined' && data instanceof FormData;
  if (isFormData || data === undefined || data === null) {
    return false;
  }

  const plainBody = typeof data === 'string' ? data : JSON.stringify(data);
  config.data = new Sm4Util().encrypt(plainBody);
  config.headers['Content-Type'] = 'text/plain';
  config.headers['X-Request-Timestamp'] = String(Date.now());
  const nonceBytes = crypto.getRandomValues(new Uint8Array(16));
  config.headers['X-Request-Nonce'] = Array.from(nonceBytes)
    .map(b => b.toString(16).padStart(2, '0'))
    .join('');
  return true;
}
