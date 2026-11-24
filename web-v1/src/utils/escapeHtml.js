// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S7781 全局字面量正则替换改为 replaceAll（语义不变）
/**
 * HTML 实体转义工具。
 *
 * 背景：ECharts tooltip（formatter 返回的字符串）会按 HTML 渲染，
 * 后端数据（分组名/序列名/维度值等）若含 <script>、onerror 等内容，
 * 直接拼接进 formatter 会形成存储型 XSS。所有把动态字符串拼进
 * tooltip/label formatter 的位置，必须先经本函数转义。
 *
 * 数字、布尔等非字符串入参原样返回（Number/String 转换由调用方决定）；
 * null/undefined 返回空串，避免拼出字面量 "undefined"。
 * @param {*} value 待转义值
 * @returns {string} 转义后的字符串
 */
export function escapeHtml(value) {
  if (value == null) return '';
  const text = String(value);
  if (!text) return text;
  return text
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}
