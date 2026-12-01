import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { ElMessageBox } from 'element-plus';

function stableSerialize(value) {
  if (value === null || typeof value !== 'object') {
    return JSON.stringify(value);
  }
  if (Array.isArray(value)) {
    return `[${value.map(stableSerialize).join(',')}]`;
  }
  const keys = Object.keys(value).sort();
  return `{${keys.map(k => `${JSON.stringify(k)}:${stableSerialize(value[k])}`).join(',')}}`;
}

/**
 * 表单提交校验失败时，平滑滚动并聚焦到首个出错字段。
 * @param {import('vue').ComponentPublicInstance | HTMLElement | null} formEl
 */
export function scrollToFirstFormError(formEl) {
  if (typeof document === 'undefined' || !formEl) return false;
  const root = formEl.$el instanceof HTMLElement ? formEl.$el : formEl;
  if (!(root instanceof HTMLElement)) return false;

  const firstError = root.querySelector('.el-form-item.is-error');
  if (!firstError) return false;

  firstError.scrollIntoView({ behavior: 'smooth', block: 'center' });
  const focusTarget = firstError.querySelector(
    'input:not([disabled]), textarea:not([disabled]), select:not([disabled]), [tabindex]:not([tabindex="-1"])'
  );
  if (focusTarget instanceof HTMLElement) {
    focusTarget.focus({ preventScroll: true });
  }
  return true;
}

/**
 * 表单脏数据比对与未保存关闭防丢守卫。
 * @param {() => unknown} getCurrent - 返回当前表单数据对象的函数
 * @param {unknown} [initialSnapshot] - 初始快照（可选，不传则取初始化时 getCurrent()）
 */
export function useFormDirtyGuard(getCurrent, initialSnapshot) {
  const baseline = ref(
    stableSerialize(initialSnapshot !== undefined ? initialSnapshot : getCurrent())
  );

  const isDirty = computed(() => stableSerialize(getCurrent()) !== baseline.value);

  function resetBaseline(nextSnapshot) {
    baseline.value = stableSerialize(
      nextSnapshot !== undefined ? nextSnapshot : getCurrent()
    );
  }

  async function confirmDiscard(onDiscard, options = {}) {
    if (!isDirty.value) {
      onDiscard?.();
      return true;
    }
    try {
      await ElMessageBox.confirm(
        options.message || '当前存在未保存的修改，确定放弃并关闭吗？',
        options.title || '放弃未保存更改',
        {
          confirmButtonText: options.confirmText || '放弃更改',
          cancelButtonText: options.cancelText || '继续编辑',
          type: 'warning',
          closeOnClickModal: false
        }
      );
      onDiscard?.();
      return true;
    } catch {
      return false;
    }
  }

  return {
    isDirty,
    resetBaseline,
    confirmDiscard
  };
}

/**
 * 保存资料完整闭环：loading 锁宽文案 -> 短暂「✓ 已保存」反馈 -> 优雅关闭并局部刷新；失败不清空表单。
 */
export function useFormSubmitFlow({ submit, onSuccess, onError, close, savedDelayMs = 300 }) {
  const saving = ref(false);
  const saved = ref(false);

  const submitLabel = computed(() => {
    if (saving.value) return '保存中…';
    if (saved.value) return '✓ 已保存';
    return '保存';
  });

  async function run(...args) {
    if (saving.value) return;
    saving.value = true;
    saved.value = false;
    try {
      const result = await submit(...args);
      saved.value = true;
      await onSuccess?.(result);
      if (close) {
        setTimeout(() => {
          saved.value = false;
          close();
        }, savedDelayMs);
      }
      return result;
    } catch (err) {
      saved.value = false;
      onError?.(err);
      throw err;
    } finally {
      saving.value = false;
    }
  }

  return {
    saving,
    saved,
    submitLabel,
    run
  };
}

/**
 * 全局键盘效率：Ctrl/Cmd+S 快捷保存、Esc 关闭非脏弹层。
 */
export function useKeyboardShortcuts({ onSave, onEscape, enabled = () => true } = {}) {
  function handleKeydown(event) {
    if (!enabled()) return;
    const isSaveCombo = (event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 's';
    if (isSaveCombo && onSave) {
      event.preventDefault();
      onSave(event);
      return;
    }
    if (event.key === 'Escape' && onEscape) {
      onEscape(event);
    }
  }

  onMounted(() => {
    if (typeof window !== 'undefined') {
      window.addEventListener('keydown', handleKeydown);
    }
  });

  onBeforeUnmount(() => {
    if (typeof window !== 'undefined') {
      window.removeEventListener('keydown', handleKeydown);
    }
  });
}

/**
 * 标准刷新按钮连贯旋转控制：保证至少完成一整圈（默认 600ms）动画，避免接口过快导致旋转半途卡停。
 * @param {() => Promise<unknown> | unknown} taskFn
 * @param {number} [minDurationMs]
 */
export function useRefreshSpin(taskFn, minDurationMs = 600) {
  const spinning = ref(false);

  async function trigger(...args) {
    if (spinning.value) return;
    spinning.value = true;
    const start = Date.now();
    try {
      return await taskFn(...args);
    } finally {
      const elapsed = Date.now() - start;
      const remain = Math.max(0, minDurationMs - elapsed);
      if (remain > 0) {
        await new Promise((resolve) => setTimeout(resolve, remain));
      }
      spinning.value = false;
    }
  }

  return { spinning, trigger };
}
