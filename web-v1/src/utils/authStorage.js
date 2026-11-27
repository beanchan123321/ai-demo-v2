/**
 * 【等保2.0 B3-24】认证信息唯一读写入口。
 *
 * 现状：JWT 仍存 localStorage（刷新页面/多标签页免重复登录的产品要求）。
 * 风险：同源任意 JS 都能读取 localStorage，一旦出现 XSS，token 可被直接外带。
 * 已采取的缓解：
 *   1) 所有读写收敛到本文件，后续切换 HttpOnly + SameSite Cookie（需后端 Set-Cookie 配合）
 *      只改这一处，不用翻遍调用方；
 *   2) 生产 njet 下发 CSP `script-src 'self'`（k8s/kylin26-middleware/njet/ai-admin.conf），
 *      阻断内联脚本/外域脚本这条最常用的 XSS 执行路径；
 *   3) 读取时校验 JWT 三段结构，畸形值直接丢弃，避免下游 atob/JSON.parse 抛异常。
 */
const TOKEN_KEY = 'token';
const USER_KEY = 'userInfo';

/** 读取 token；非三段式 JWT 一律视为无效（被篡改/被注入脏值） */
export function getToken() {
  const token = localStorage.getItem(TOKEN_KEY) || '';
  return token.split('.').length === 3 ? token : '';
}

export function setToken(token) {
  localStorage.setItem(TOKEN_KEY, token || '');
}

/**
 * 判断 JWT 是否已过期（解析 payload.exp）。
 * 非三段式/无法解析的 token 视为无效（等价过期），由调用方清除并重新登录。
 * @param {string} [token] 默认取当前存储的 token
 * @returns {boolean} true=已过期/无效/缺失
 */
export function isTokenExpired(token = getToken()) {
  if (!token) return true;
  try {
    const parts = token.split('.');
    if (parts.length !== 3) return true;
    // V2 后端 jjwt 签发的 payload 是 base64url（含 - / _），atob 只认标准 base64，
    // 需先转成 base64 并补齐 padding，否则解码失败被误判为过期，登录成功也被守卫拦截回登录页。
    const b64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const padded = b64.padEnd(Math.ceil(b64.length / 4) * 4, '=');
    const payload = JSON.parse(atob(padded));
    return !!payload.exp && payload.exp * 1000 <= Date.now();
  } catch {
    return true;
  }
}

export function getUserInfo() {
  try {
    return JSON.parse(localStorage.getItem(USER_KEY) || '{}');
  } catch {
    return {};
  }
}

export function setUserInfo(info) {
  localStorage.setItem(USER_KEY, JSON.stringify(info || {}));
}

// ── 强制改密标记（同样属认证状态，统一收口，避免各页面直读 localStorage）──
const MUST_CHANGE_PWD_KEY = 'mustChangePwd';

export function getMustChangePwd() {
  return localStorage.getItem(MUST_CHANGE_PWD_KEY) === 'true';
}

export function setMustChangePwd(flag) {
  if (flag) localStorage.setItem(MUST_CHANGE_PWD_KEY, 'true');
  else localStorage.removeItem(MUST_CHANGE_PWD_KEY);
}

/** 清除全部认证状态（401/登出/主动过期时调用） */
export function clearAuth() {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(USER_KEY);
  localStorage.removeItem(MUST_CHANGE_PWD_KEY);
}
