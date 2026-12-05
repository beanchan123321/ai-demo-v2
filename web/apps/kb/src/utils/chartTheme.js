/**
 * ECharts 配置无法直接消费 CSS 变量，统一从 :root 读取语义令牌。
 *
 * 这里不保留字面色兜底：令牌缺失时返回空串，由 ECharts 使用自身默认色，
 * 避免「令牌改了、页面还是旧色」的静默漂移。令牌定义见
 * packages/shared/src/styles/tokens.css。
 */

const SINGLE_TOKENS = {
  brand: '--ai-chart-category-1',
  accent: '--ai-chart-category-2',
  success: '--ai-chart-category-3',
  warning: '--ai-chart-category-4',
  danger: '--ai-chart-category-7',
  textPrimary: '--ai-text-primary',
  textSecondary: '--ai-text-secondary',
  borderSubtle: '--ai-border-light',
  bgElevated: '--ai-bg-card',
  labelOnFill: '--ai-text-on-primary'
};

const CATEGORY_TOKENS = [
  '--ai-chart-category-1',
  '--ai-chart-category-2',
  '--ai-chart-category-3',
  '--ai-chart-category-4',
  '--ai-chart-category-5',
  '--ai-chart-category-6',
  '--ai-chart-category-7'
];

/**
 * @param {HTMLElement} [root] 令牌宿主，默认 document.documentElement
 * @returns {{brand:string,accent:string,success:string,warning:string,danger:string,
 *   textPrimary:string,textSecondary:string,borderSubtle:string,bgElevated:string,
 *   labelOnFill:string,palette:string[]}}
 */
export function readChartTheme(root = document.documentElement) {
  const styles = getComputedStyle(root);
  const read = (name) => styles.getPropertyValue(name).trim();
  const theme = {};
  for (const [key, token] of Object.entries(SINGLE_TOKENS)) {
    theme[key] = read(token);
  }
  theme.palette = CATEGORY_TOKENS.map(read).filter(Boolean);
  return theme;
}
