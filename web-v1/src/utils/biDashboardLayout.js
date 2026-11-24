// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - vue-review F-007/L04：更正说明——S1788 整改同时把 countTabChildren
// 参数序从 (charts, componentId) 调整为 (componentId, charts)，导出 API 签名有变（全仓 grep 无调用方，无运行时影响），
// 后续接入须按新签名传参；原「语义不变」表述仅指函数体逻辑
// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S6582 可选链改写、S7744 去除无用空对象展开、S1788 默认参数后置（语义不变）
const DEFAULT_CHART_WIDTH = 560;
const DEFAULT_CHART_HEIGHT = 340;
const CHART_GAP = 20;
const CANVAS_PADDING = 24;

const layoutsOverlap = (left, right) =>
  left.x < right.x + right.width &&
  left.x + left.width > right.x &&
  left.y < right.y + right.height &&
  left.y + left.height > right.y;

export const normalizeChartLayout = (layout = {}, canvasWidth = 1920, canvasHeight = 1080) => {
  const widthLimit = Math.max(1, Number(canvasWidth) || 1920);
  const heightLimit = Math.max(1, Number(canvasHeight) || 1080);
  const minWidth = Math.min(240, widthLimit);
  const minHeight = Math.min(180, heightLimit);
  const width = Math.min(widthLimit, Math.max(minWidth, Number(layout.width) || DEFAULT_CHART_WIDTH));
  const height = Math.min(heightLimit, Math.max(minHeight, Number(layout.height) || DEFAULT_CHART_HEIGHT));

  const normalized = {
    x: Math.min(Math.max(0, Number(layout.x) || 0), Math.max(0, widthLimit - width)),
    y: Math.min(Math.max(0, Number(layout.y) || 0), Math.max(0, heightLimit - height)),
    width,
    height
  };
  // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR（Tab 容器：图表归属字段随布局透传，否则保存一次归属即丢）
  if (layout.containerId) normalized.containerId = String(layout.containerId);
  if (layout.tabKey) normalized.tabKey = String(layout.tabKey);
  return normalized;
};

export const createDefaultChartLayout = (index = 0, canvasWidth = 1920, canvasHeight = 1080) => {
  const widthLimit = Math.max(1, Number(canvasWidth) || 1920);
  const heightLimit = Math.max(1, Number(canvasHeight) || 1080);
  const width = Math.min(DEFAULT_CHART_WIDTH, Math.max(Math.min(240, widthLimit), widthLimit - CANVAS_PADDING * 2));
  const height = Math.min(DEFAULT_CHART_HEIGHT, Math.max(Math.min(180, heightLimit), heightLimit - CANVAS_PADDING * 2));
  const columns = Math.max(1, Math.floor((widthLimit - CANVAS_PADDING * 2 + CHART_GAP) / (width + CHART_GAP)));
  const row = Math.floor(index / columns);
  const column = index % columns;

  // Do not clamp later rows to the current canvas bottom: doing so stacks all overflow charts
  // on the same Y coordinate. The caller expands the canvas to fit these rows.
  return {
    x: CANVAS_PADDING + column * (width + CHART_GAP),
    y: CANVAS_PADDING + row * (height + CHART_GAP),
    width,
    height
  };
};

export const placeChartWithoutOverlap = (layout, placedLayouts = []) => {
  const candidate = { ...layout };
  while (placedLayouts.some(placed => layoutsOverlap(candidate, placed))) {
    candidate.y += candidate.height + CHART_GAP;
  }
  return candidate;
};

export const resolveChartLayoutCollisions = (charts = [], preferredChartId = null, baseLayouts = {}) => {
  if (!Array.isArray(charts) || charts.length === 0) return charts;

  const preferredChart =
    preferredChartId == null ? null : charts.find(chart => String(chart.id) === String(preferredChartId));
  // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR（Tab 容器子图表坐标为容器内相对值，不参与绝对域碰撞重排）
  const entries = charts
    .filter(chart => !(chart?._layout?.containerId))
    .map((chart, index) => ({
      chart,
      index,
      layout: { ...(baseLayouts[String(chart.id)] || chart._layout) }
    }));
  const placedLayouts = [];

  if (preferredChart) {
    const preferredEntry = entries.find(entry => entry.chart === preferredChart);
    // @AI-GEN:2026-11-12 [FIX] by [GLM] ZR Tab 容器：preferred 图表可能因归属容器被过滤（undefined 崩溃）
    if (preferredEntry) {
      preferredEntry.chart._layout = { ...preferredChart._layout };
      placedLayouts.push(preferredEntry.chart._layout);
    }
  }

  entries
    .filter(entry => entry.chart !== preferredChart)
    .sort(
      (left, right) =>
        (Number(left.layout.y) || 0) - (Number(right.layout.y) || 0) ||
        (Number(left.layout.x) || 0) - (Number(right.layout.x) || 0) ||
        left.index - right.index
    )
    .forEach(entry => {
      entry.chart._layout = placeChartWithoutOverlap(entry.layout, placedLayouts);
      placedLayouts.push(entry.chart._layout);
    });

  return charts;
};

export const fitCanvasHeightToLayouts = (charts = [], currentHeight = 1080, padding = CANVAS_PADDING) => {
  const maxBottom = charts.reduce((bottom, chart) => {
    const layout = chart?._layout || chart;
    if (!layout) return bottom;
    return Math.max(bottom, (Number(layout.y) || 0) + (Number(layout.height) || DEFAULT_CHART_HEIGHT));
  }, 0);
  const fittedHeight = Math.ceil((maxBottom + padding) / 100) * 100;
  return Math.max(Number(currentHeight) || 1080, fittedHeight);
};

export const parsePanelLayout = panelData => {
  if (!panelData) return { order: [], layouts: {} };
  try {
    const parsed = typeof panelData === 'string' ? JSON.parse(panelData) : panelData;
    if (Array.isArray(parsed)) {
      if (parsed.some(item => item && typeof item === 'object')) {
        return {
          order: [],
          layouts: {},
          orderedLayouts: parsed.map(item => item?.layout || item?.position || null)
        };
      }
      return { order: parsed.map(String), layouts: {}, orderedLayouts: [] };
    }
    if (parsed && typeof parsed === 'object') {
      return {
        order: Array.isArray(parsed.order) ? parsed.order.map(String) : [],
        layouts: parsed.layouts && typeof parsed.layouts === 'object' ? parsed.layouts : {},
        //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR（画布静态组件：文字/图片/按钮）
        components: Array.isArray(parsed.components) ? parsed.components : []
      };
    }
  } catch {}
  return { order: [], layouts: {} };
};

//@AI-GEN:2026-10-15 [NEW] by [GLM] ZR（components：画布静态组件随布局一并序列化）
// ==================== Tab 容器（复合数据视图）工具 2026-11-12 ====================
// @AI-GEN:2026-11-12 [NEW] by [GLM] ZR
// 数据约定：components 中 type==='tab' 为容器；归入容器的图表 _layout 只存「相对容器内容区」的 x/y/w/h，
// 并携带 containerId + tabKey 两个归属字段；渲染/拖拽使用绝对坐标（见 chartAbsoluteLayout）。

/** Tab 页签头高度（容器内容区从容器顶 + 该高度开始） */
export const TAB_HEADER_HEIGHT = 34;

/** 容器组件按 componentId 建索引 */
export const indexComponentsById = (components = []) => {
  const map = {};
  for (const comp of components || []) {
    if (comp?.componentId) map[comp.componentId] = comp;
  }
  return map;
};

/** 读取图表绝对布局：容器子图表 = 容器布局 + 页签头偏移 + 相对坐标；顶层图表 = 规范化绝对布局 */
export const chartAbsoluteLayout = (chart, components = [], canvasWidth = 1920, canvasHeight = 1080) => {
  const raw = chart?._layout || {};
  if (!raw.containerId) return normalizeChartLayout(raw, canvasWidth, canvasHeight);
  const comp = indexComponentsById(components)[raw.containerId];
  if (!comp?.layout) return normalizeChartLayout(raw, canvasWidth, canvasHeight);
  const container = normalizeChartLayout(comp.layout, canvasWidth, canvasHeight);
  return {
    x: Math.max(0, container.x + (Number(raw.x) || 0)),
    y: Math.max(0, container.y + TAB_HEADER_HEIGHT + (Number(raw.y) || 0)),
    width: Math.max(60, Number(raw.width) || 240),
    height: Math.max(40, Number(raw.height) || 180),
    containerId: raw.containerId,
    tabKey: raw.tabKey || null
  };
};

/** 图表/组件落点是否在某 Tab 容器内容区内：返回 {containerId, tabKey, relX, relY} 或 null */
export const findTabContainerAt = (
  absX,
  absY,
  components = [],
  canvasWidth = 1920,
  canvasHeight = 1080,
  activeTabMap = {}
) => {
  for (const comp of components || []) {
    if (comp?.type !== 'tab' || !comp.layout) continue;
    const c = normalizeChartLayout(comp.layout, canvasWidth, canvasHeight);
    const contentTop = c.y + TAB_HEADER_HEIGHT;
    if (absX >= c.x && absX <= c.x + c.width && absY >= contentTop && absY <= c.y + c.height) {
      const tabs = comp.props?.tabs || [];
      const tabKey = activeTabMap[comp.componentId] || comp.props?.defaultTab || tabs[0]?.key || null;
      return {
        containerId: comp.componentId,
        tabKey,
        relX: Math.max(0, Math.round(absX - c.x)),
        relY: Math.max(0, Math.round(absY - contentTop))
      };
    }
  }
  return null;
};

/** 每个 Tab 组件默认激活页签映射 {componentId: tabKey} */
export const buildTabActiveMap = (components = []) => {
  const map = {};
  for (const comp of components || []) {
    if (comp?.type === 'tab') {
      const tabs = comp.props?.tabs || [];
      map[comp.componentId] = comp.props?.defaultTab || tabs[0]?.key || null;
    }
  }
  return map;
};

/** 图表是否在当前激活页签中可见（非容器图表恒可见） */
export const chartVisibleInTab = (chart, activeTabMap = {}) => {
  const containerId = chart?._layout?.containerId;
  if (!containerId) return true;
  const active = activeTabMap[containerId];
  return !chart._layout.tabKey || chart._layout.tabKey === active;
};

/** 容器内子图表数量（删除确认/属性展示用）；componentId 在前、charts 默认参数后置（S1788） */
export const countTabChildren = (componentId, charts = []) =>
  (charts || []).filter(chart => chart?._layout?.containerId === componentId).length;

export const serializePanelLayout = (charts, canvasWidth = 1920, canvasHeight = 1080, components = []) => ({
  version: 2,
  order: charts.map(chart => String(chart.id)),
  layouts: Object.fromEntries(
    charts
      .filter(chart => chart.id != null)
      .map(chart => [String(chart.id), normalizeChartLayout(chart._layout, canvasWidth, canvasHeight)])
  ),
  components: (components || []).map((comp, idx) => ({
    componentId: comp.componentId || `comp-${idx}`,
    type: comp.type,
    name: comp.name,
    props: comp.props || {},
    layout: comp.layout || comp._layout || { x: 24, y: 24, width: 320, height: 120 }
  }))
});
