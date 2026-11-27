//@AI-GEN:2026-11-17 [FIX] by [GLM] CHB - Sonar S7773：isNaN 改 Number.isNaN（实参恒为 number，语义等价）
/**
 * 日期格式化工具
 * yyyy-MM-dd          — 仅日期
 * yyyy-MM-dd HH:mm:ss — 日期 + 时分秒
 */

const pad = n => String(n).padStart(2, '0');

/**
 * 格式化为 yyyy-MM-dd
 * @param {string|Date|number} value  ISO字符串 / Date对象 / 时间戳
 * @param {string} [fallback=''] 空值时的兜底文案
 * @returns {string}
 */
export function formatDate(value, fallback = '') {
  if (!value) return fallback;
  const d = value instanceof Date ? value : new Date(value);
  if (Number.isNaN(d.getTime())) return value;
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

/**
 * 格式化为 yyyy-MM-dd HH:mm:ss
 * @param {string|Date|number} value
 * @param {string} [fallback=''] 空值时的兜底文案
 * @returns {string}
 */
export function formatDateTime(value, fallback = '') {
  if (!value) return fallback;
  const d = value instanceof Date ? value : new Date(value);
  if (Number.isNaN(d.getTime())) return value;
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
}
