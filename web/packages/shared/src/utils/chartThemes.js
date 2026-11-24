/**
 * 管理端 ECharts 皮肤主题（多皮肤规范 FS-06）。
 *
 * - 启动时注册一次 `ai-<skinId>` 主题（main.js 调 registerSkinChartThemes）；
 * - 管理页图表初始化统一 `echarts.init(el, skinChartTheme())`；
 * - 大屏画布（PanelCanvasRenderer/ViewPanel/Editor）不使用本主题：画布主题随面板数据
 *   的 dark/light 走内置主题（FS-05）；质量评分 PDF 报告图表随皮肤（FS-04 已调整）。
 */
import echarts from '../utils/echarts';
import { DEFAULT_SKIN_ID, SKINS } from '../store/skin';

/** 各皮肤图表色板（序列色，第一个为主色）。
 *  ⚠ 值必须是字面色：ECharts 是 canvas 渲染，'var(--x)' 字符串无效（FS-01 的 JS 例外，
 *  本文件在门禁豁免清单里，色值随 registerSkinChartThemes 显式维护） */
const CHART_PALETTES = {
  'national-green': ['#16a34a', '#2563eb', '#f59e0b', '#ef4444', '#8b5cf6', '#06b6d4', '#84cc16', '#ec4899'],
  'ocean-blue': ['#2563eb', '#16a34a', '#f59e0b', '#ef4444', '#8b5cf6', '#06b6d4', '#84cc16', '#ec4899'],
  dark: ['#4ade80', '#60a5fa', '#fbbf24', '#f87171', '#a78bfa', '#22d3ee', '#a3e635', '#f472b6']
};

/** 注册全部皮肤主题（幂等，main.js 启动时调用一次） */
export function registerSkinChartThemes() {
  for (const skin of SKINS) {
    const dark = !!skin.dark;
    echarts.registerTheme(`ai-${skin.id}`, {
      color: CHART_PALETTES[skin.id] || CHART_PALETTES[DEFAULT_SKIN_ID],
      backgroundColor: 'transparent',
      textStyle: dark ? { color: '#cbd5e1' } : {},
      legend: dark ? { textStyle: { color: '#cbd5e1' } } : {}
    });
  }
}

/** 当前皮肤的图表主题名（组件 init 时传给 echarts.init 的第二个参数） */
export function skinChartTheme() {
  const id = typeof document !== 'undefined' ? document.documentElement.dataset.skin : '';
  return `ai-${id || DEFAULT_SKIN_ID}`;
}

/**
 * 读取皮肤令牌的当前值（多皮肤规范 FS-01：JS/图表配置里的颜色必须来自令牌而非硬编码）。
 * ECharts option 是构建时取值的纯数据，皮肤切换后在下次 setOption/init 时生效。
 * @param {string} name 令牌名，如 '--ai-text-body'
 * @param {string} fallback 令牌不存在时的兜底（同时是打印/离屏环境的固定值）
 */
export function cssVar(name, fallback = '') {
  if (typeof window === 'undefined' || !name) return fallback;
  try {
    const value = getComputedStyle(document.documentElement).getPropertyValue(name).trim();
    return value || fallback;
  } catch {
    return fallback;
  }
}

/**
 * 图表 chrome 配色（坐标轴/网格/标注等"框线"层，随皮肤；数据系列色按 FS-03 固定）。
 * 默认皮肤取值与历史硬编码一致（视觉零变化），深色皮肤返回暗色值。
 */
export function chartChrome() {
  return {
    axisLine: cssVar('--ai-border-divider', '#dcdfe6'),
    splitLine: cssVar('--ai-bg-subtle-2', '#f0f2f5'),
    axisLabel: cssVar('--ai-text-faint', '#86909c'),
    labelText: cssVar('--ai-text-body', '#4e5969'),
    bandText: cssVar('--ai-text-faint', '#98a2b3'),
    seriesBorder: cssVar('--ai-bg-card', '#ffffff')
  };
}
