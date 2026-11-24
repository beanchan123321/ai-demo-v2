//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
import { onBeforeUnmount, onMounted, ref } from 'vue';

/**
 * 媒体类组件分辨率适配系数（--comp-adj）。
 * 组件按 1920 设计画布固定像素排版，画布随浏览器 transform 缩放：
 * 1440 屏整体 ×0.75（字号显小），≥1920 屏按设计值 1:1 渲染（字号显大）。
 * 本系数让正文在 2560 下从 18px 回落到 16px（缩小 2px，比例 16/18），
 * ≤1920 保持设计值，1920→2560 线性过渡；组件内尺寸统一
 * calc(Npx * var(--comp-adj, 1))，间距随字号同比缩放。
 */
export function useResolutionFontScale() {
  const fontAdj = ref(1);
  const update = () => {
    const t = Math.min(1, Math.max(0, (window.innerWidth - 1920) / 640));
    fontAdj.value = 1 - (2 / 18) * t;
  };
  onMounted(() => {
    update();
    window.addEventListener('resize', update);
  });
  onBeforeUnmount(() => window.removeEventListener('resize', update));
  return { fontAdj };
}
