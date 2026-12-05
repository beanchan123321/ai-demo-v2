/**
 * BI 画布主题单一事实源（B11-2）。
 *
 * 为什么单独成文件：ECharts / canvas 需要真实色值，CSS 变量在图表配置里不会被解析，
 * 因此画布色不能直接写 `var(--ai-*)`。把这些色值集中到这里，页面只引用语义键，
 * 换主题/换肤时改一处即可，避免「同一个大屏底色在 4 个页面各写一遍」的漂移。
 *
 * 与 tokens.css 的关系：这里的取值是 tokens.css 中对应 L1/L2 令牌的镜像，
 * tests/unit/tokens.spec.js 之外的脚本化核对见 B11-2 文档「画布主题与令牌对照表」。
 * 修改任一取值时必须同步 tokens.css 与本文档，保持单一事实源。
 */

/** 画布（大屏/报表）主题，dark 为默认。 */
export const BI_CANVAS_THEMES = {
  dark: {
    canvasBg: '#131e3a',
    cardBg: '#1e2d4a',
    headerBg: '#16243d',
    headerText: '#e0e0e0',
    headerBorder: '#2a3f5f',
    previewBg: '#1a1a2e',
    gradientFrom: '#131e3a',
    gradientTo: '#1a2a50',
    gridLine: 'rgba(255, 255, 255, 0.07)',
    emptyText: '#909399'
  },
  light: {
    canvasBg: '#f5f7fa',
    cardBg: '#ffffff',
    headerBg: '#fafafa',
    headerText: '#303133',
    headerBorder: '#ebeef5',
    previewBg: '#ffffff',
    gradientFrom: '#f5f7fa',
    gradientTo: '#e8edf4',
    gridLine: 'rgba(30, 45, 74, 0.1)',
    emptyText: '#909399'
  }
};

/** 画布默认主题（与 globalStyle.theme 默认值保持一致）。 */
export const BI_DEFAULT_THEME = 'dark';

/** 取主题，未知主题回退默认主题。 */
export function biCanvasTheme(theme) {
  return BI_CANVAS_THEMES[theme] || BI_CANVAS_THEMES[BI_DEFAULT_THEME];
}

/** 画布组件默认样式（Tab / 文字 / 按钮），供编辑器与预览共用。 */
export const BI_COMPONENT_STYLE_DEFAULTS = {
  tab: {
    bgColor: 'rgba(28, 42, 68, 0.55)',
    borderColor: 'rgba(120, 160, 220, 0.35)',
    borderColorSoft: 'rgba(120, 160, 220, 0.25)',
    tabColor: '#9fb3c8',
    tabActiveColor: '#16a34a'
  },
  text: {
    color: '#ffffff'
  },
  button: {
    bgColor: '#16a34a',
    color: '#ffffff'
  },
  decoration: {
    color: '#2e7cf6'
  }
};

/** 画布默认尺寸（大屏监控预设）。 */
export const BI_DEFAULT_CANVAS_SIZE = { width: 1920, height: 1080 };

/** 阈值告警默认色（新增阈值行时的初始值，与 Element Plus danger 对齐）。 */
export const BI_DEFAULT_THRESHOLD_COLOR = '#f56c6c';

/** 画布组件默认边框色（boxStyle 未配置边框时）。 */
export const BI_DEFAULT_BORDER_COLOR = '#303133';

/** 表格表头文字对比色（按表头底色明暗二选一）。 */
export const BI_TABLE_HEADER_TEXT = {
  onLight: '#303133',
  onDark: '#ffffff'
};

/** 指标卡深/浅色取值（MetricCard 消费，禁止在组件内各写一套）。 */
export const BI_METRIC_CARD_THEME = {
  dark: {
    value: '#e0e0e0',
    title: '#d7dee8',
    sub: '#9aa7b8',
    bg: 'rgba(22, 163, 74, 0.12)'
  },
  light: {
    value: '#30343b',
    title: '#3a4149',
    sub: '#8b97a6',
    bg: '#eaf7ee'
  }
};
