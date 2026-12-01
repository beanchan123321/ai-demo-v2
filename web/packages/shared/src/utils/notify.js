import { ElMessage, ElMessageBox, ElNotification } from 'element-plus';

/**
 * 1 级：常规瞬时结果（强制 grouping: true 去重防刷屏）
 */
export function notifySuccess(message, options = {}) {
  return ElMessage({ type: 'success', message, grouping: true, ...options });
}

export function notifyWarning(message, options = {}) {
  return ElMessage({ type: 'warning', message, grouping: true, ...options });
}

export function notifyError(message, options = {}) {
  return ElMessage({ type: 'error', message, grouping: true, ...options });
}

export function notifyInfo(message, options = {}) {
  return ElMessage({ type: 'info', message, grouping: true, ...options });
}

/**
 * 3 级：后台长任务（导出、同步、索引构建等）右下角通知
 */
export function notifyLongTask({ title = '后台任务', message, type = 'info', duration = 4500, ...rest }) {
  return ElNotification({
    title,
    message,
    type,
    duration,
    position: 'bottom-right',
    ...rest
  });
}

/**
 * 4 级：不可逆高危删除确认（必须明确列出影响对象）
 */
export function confirmDanger({
  title = '高危操作确认',
  targetName,
  impact = '删除后不可恢复，请谨慎确认。',
  confirmText = '确认删除',
  cancelText = '取消'
}) {
  const detail = targetName
    ? `即将操作对象：「${targetName}」。${impact}`
    : impact;
  return ElMessageBox.confirm(detail, title, {
    confirmButtonText: confirmText,
    cancelButtonText: cancelText,
    type: 'error',
    confirmButtonClass: 'el-button--danger',
    closeOnClickModal: false
  });
}

/**
 * 第 3 档慢请求（>1.5s）可取消任务封装（基于 AbortController）
 * @param {(signal: AbortSignal) => Promise<T>} taskFn
 * @param {{ slowMs?: number, onSlow?: () => void }} [options]
 * @template T
 */
export function createAbortableTask(taskFn, { slowMs = 1500, onSlow } = {}) {
  const controller = new AbortController();
  let timer = null;

  const promise = (async () => {
    if (typeof onSlow === 'function' && slowMs > 0) {
      timer = setTimeout(() => {
        if (!controller.signal.aborted) {
          onSlow();
        }
      }, slowMs);
    }
    try {
      return await taskFn(controller.signal);
    } finally {
      if (timer) clearTimeout(timer);
    }
  })();

  return {
    promise,
    abort: () => {
      if (timer) clearTimeout(timer);
      controller.abort();
    },
    signal: controller.signal
  };
}
