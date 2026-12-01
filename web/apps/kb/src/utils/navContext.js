const PREFIX = 'kb_nav_ctx:';

/**
 * 写入一次性跨页导航上下文（避免在 URL Query 中暴露内部雪花主键 ID）。
 */
export function setKbNavContext(target, payload) {
  try {
    sessionStorage.setItem(`${PREFIX}${target}`, JSON.stringify(payload || {}));
  } catch {
    // 忽略隐私模式下 storage 不可用
  }
}

/**
 * 读取并立即销毁一次性导航上下文。
 */
export function consumeKbNavContext(target) {
  try {
    const key = `${PREFIX}${target}`;
    const raw = sessionStorage.getItem(key);
    if (!raw) return null;
    sessionStorage.removeItem(key);
    return JSON.parse(raw);
  } catch {
    return null;
  }
}
