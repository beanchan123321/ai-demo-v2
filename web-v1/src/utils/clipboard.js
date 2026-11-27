// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S7762 removeChild 改 node.remove；S1874 execCommand 为 HTTP 非安全上下文唯一可行降级（NOSONAR 注明）
//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
/**
 * 复制文本到剪贴板。
 * navigator.clipboard 仅在安全上下文（HTTPS / localhost）可用，
 * HTTP 部署（如 http://192.168.1.29:3000）下为 undefined，需降级 execCommand。
 */
export function copyText(text) {
  if (navigator.clipboard && window.isSecureContext) {
    return navigator.clipboard.writeText(text);
  }
  return new Promise((resolve, reject) => {
    const textarea = document.createElement('textarea');
    textarea.value = text;
    textarea.style.position = 'fixed';
    textarea.style.top = '-9999px';
    textarea.style.opacity = '0';
    document.body.appendChild(textarea);
    textarea.focus();
    textarea.select();
    try {
      // execCommand 已被标记弃用，但 navigator.clipboard 仅存在于安全上下文；
      // 本分支正是为 HTTP 部署（如 http://192.168.1.29:30000）兜底，无替代 API 可用
      const ok = document.execCommand('copy'); // NOSONAR S1874 HTTP 非安全上下文下的必要降级路径
      if (ok) resolve();
      else reject(new Error('execCommand copy failed'));
    } catch (e) {
      reject(e);
    } finally {
      textarea.remove();
    }
  });
}
