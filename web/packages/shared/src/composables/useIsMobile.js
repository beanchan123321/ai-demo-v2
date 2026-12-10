import { onMounted, onUnmounted, ref } from 'vue';

const MOBILE_QUERY = '(max-width: 767.98px)';

/**
 * 响应式断点检测（< 768px 为移动端，>= 768px 为桌面端）。
 * 基于 matchMedia 监听，避免频繁 resize 回调，保证 PC 端零回归。
 */
export function useIsMobile() {
  const isMobile = ref(
    typeof window !== 'undefined' ? window.matchMedia(MOBILE_QUERY).matches : false
  );

  let mql = null;
  const update = (e) => {
    isMobile.value = e.matches;
  };

  onMounted(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return;
    mql = window.matchMedia(MOBILE_QUERY);
    isMobile.value = mql.matches;
    if (typeof mql.addEventListener === 'function') {
      mql.addEventListener('change', update);
    } else if (typeof mql.addListener === 'function') {
      mql.addListener(update);
    }
  });

  onUnmounted(() => {
    if (!mql) return;
    if (typeof mql.removeEventListener === 'function') {
      mql.removeEventListener('change', update);
    } else if (typeof mql.removeListener === 'function') {
      mql.removeListener(update);
    }
    mql = null;
  });

  return { isMobile };
}
