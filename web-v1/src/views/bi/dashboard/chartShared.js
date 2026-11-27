// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar 整改：S3776 跳转/联动/option 构建拆函数、S6582 可选链、S7750 findLast、S7781 replaceAll、S9382 串行取数注明（行为不变）；S6582 下钻维度取值改可选链（保留 || 回退语义）
//@AI-GEN:2026-11-13 [NEW] by [GLM] ZCH BI 大屏图表共享逻辑
/**
 * 已发布查看页（ViewPanel.vue）与嵌入渲染器（PanelCanvasRenderer.vue）共用的图表逻辑。
 *
 * 背景：两份组件此前各自维护一份 buildOption / 事件绑定 / 联动跳转 / 下钻解析，
 * 改一处漏两处（已出现轻微漂移）。此处收敛为唯一实现，组件只保留「取哪份数据」的差异。
 */
import { savePendingLinkageFilters } from '@/utils/biLinkageFilter';
// @AI-GEN:2026-11-18 [FIX] by [GLM] ZR 视图端配色方案：与编辑器共用同一套 COLOR_THEMES
import { COLOR_THEMES } from './editorChartOption';

/** 解析图表 customAttr（JSON 字符串），异常返回空对象 */
export const parseChartAttr = chart => {
  try {
    return JSON.parse(chart.customAttr || '{}') || {};
  } catch {
    return {};
  }
};

/** 列表组件列配置，未配置返回 null */
export const getChartTableColumns = chart => {
  const attrs = parseChartAttr(chart);
  return Array.isArray(attrs.tableColumns) ? attrs.tableColumns : null;
};

/** 列表组件行轮播配置，未配置返回 null */
export const getChartTableCarousel = chart => {
  const attrs = parseChartAttr(chart);
  return attrs.carousel && typeof attrs.carousel === 'object' ? attrs.carousel : null;
};

/**
 * 图表配色方案色带（customAttr.colorTheme → COLOR_THEMES）。
 * ECharts 图表与列表组件的表头共用，保证编辑/查看两侧同一主题。
 * @AI-GEN:2026-11-18 [NEW] by [GLM] ZR
 */
export const getChartColorTheme = chart => {
  const attrs = parseChartAttr(chart);
  const theme = COLOR_THEMES[attrs.colorTheme || 0];
  return (theme || COLOR_THEMES[0]).colors;
};

/**
 * 列表组件专用色带：仅当用户显式选过配色方案（customAttr.colorTheme 为数字）才下发，
 * 未配置时返回空数组保持默认灰色表头（避免存量列表被默认主题色意外染色）。
 */
export const getChartTablePalette = chart => {
  const attrs = parseChartAttr(chart);
  return typeof attrs.colorTheme === 'number' ? getChartColorTheme(chart) : [];
};

/** 下钻配置（按 order 升序） */
export const getDrillConfig = chart => {
  try {
    const arr = chart.drillConfig ? JSON.parse(chart.drillConfig) : [];
    return (Array.isArray(arr) ? arr : []).filter(d => d.field).sort((a, b) => (a.order || 0) - (b.order || 0));
  } catch {
    return [];
  }
};

/** 联动配置 */
export const getLinkageConfig = chart => {
  try {
    const arr = chart.linkageConfig ? JSON.parse(chart.linkageConfig) : [];
    return (Array.isArray(arr) ? arr : []).filter(l => l.sourceField);
  } catch {
    return [];
  }
};

/** 跳转配置（未启用/无目标返回 null） */
export const getJumpConfig = chart => {
  try {
    const jc = chart.jumpConfig ? JSON.parse(chart.jumpConfig) : null;
    return jc?.enabled && jc.target ? jc : null;
  } catch {
    return null;
  }
};

/**
 * 绑定点击交互（联动 / 跳转 / 下钻）。
 * 调用方负责按图表类型过滤（词云为 G2Plot 实例、表格为 DOM 渲染，不适用 ECharts click）。
 */
export const bindChartEvents = (instance, chart, { onLinkage, onJump, onDrill } = {}) => {
  if (!instance) return;
  const drills = getDrillConfig(chart);
  const linkages = getLinkageConfig(chart);
  const jump = getJumpConfig(chart);
  if (drills.length === 0 && linkages.length === 0 && !jump) return;
  instance.off('click');
  instance.on('click', params => {
    if (!params.name && !params.value) return;
    if (linkages.length > 0) onLinkage?.(chart, params, linkages);
    if (jump) onJump?.(params, jump, linkages);
    if (drills.length > 0) onDrill?.(chart, params);
  });
};

/**
 * 执行跳转：URL 占位符/传参新窗口打开；大屏跳转到对应路由。
 * @param {object} opts
 * @param {object} opts.params ECharts click 参数
 * @param {object} opts.jumpConfig 跳转配置
 * @param {Array} opts.chartLinkages 图表的联动配置
 * @param {object} opts.router vue-router 实例
 * @param {(id: string) => string} opts.panelRoute 大屏 targetId → 目标路由
 */
/** URL 跳转：占位符替换 + 传参拼接 + 新窗口打开（自 performJump 拆出，降低圈复杂度） */
const openUrlJump = (jumpConfig, params, filterValue) => {
  let url = jumpConfig.target;
  url = url.replaceAll('{name}', filterValue).replaceAll('{value}', filterValue);
  if (jumpConfig.params) {
    try {
      const paramConfig = JSON.parse(jumpConfig.params);
      const queryParams = new URLSearchParams();
      paramConfig.forEach(p => {
        if (params[p.field] !== undefined) {
          queryParams.set(p.param || p.field, String(params[p.field]));
        }
      });
      url += `${url.includes('?') ? '&' : '?'}${queryParams.toString()}`;
    } catch {
      /* 参数配置非法时忽略，仍打开基础 URL */
    }
  }
  window.open(url, '_blank');
};

export const performJump = ({ params, jumpConfig, chartLinkages = [], router, panelRoute }) => {
  const filterValue = params.name || String(params.value || '');
  const crossPanel = chartLinkages.filter(lk => lk.scope === 'cross-panel' && lk.targetPanelId);
  if (crossPanel.length > 0 && jumpConfig.type === 'panel') {
    savePendingLinkageFilters(
      crossPanel.map(lk => ({
        sourceField: lk.sourceField,
        targetField: lk.targetField || lk.sourceField,
        filterValue
      }))
    );
  }
  if (jumpConfig.type === 'url') {
    openUrlJump(jumpConfig, params, filterValue);
  } else if (jumpConfig.type === 'panel') {
    const target = crossPanel.length > 0 ? crossPanel[0].targetPanelId : jumpConfig.target;
    const targetId = String(target || '')
      .trim()
      .split('/')
      .findLast(Boolean);
    if (targetId) router.push(panelRoute(targetId));
  }
};
/**
 * 同屏联动：刷新目标图表；跨面板联动：写入待应用过滤。
 * @param {object} opts
 * @param {Array} opts.charts 面板图表数组（charts.value）
 * @param {(targetChart: object) => Promise<void>} opts.refetchTarget 目标图表取数并重绘
 */
/**
 * 同屏联动：逐个目标图表注入联动过滤并重查（自 applyLinkageClick 拆出，降低圈复杂度）。
 * 刻意串行（Sonar S9382）：重查询逐图执行保护后端，单图失败不阻断其余目标。
 */
const applySamePanelLinkage = async (lk, charts, refetchTarget, filterValue, logTag) => {
  for (const targetId of lk.targetChartIds) {
    const targetChart = charts.find(c => String(c.id) === String(targetId));
    if (!targetChart?.tableId) continue;
    targetChart._linkageFilters = [{ field: lk.targetField || lk.sourceField, op: '=', value: filterValue }];
    try {
      await refetchTarget(targetChart); // NOSONAR S9382 串行重查保护后端
    } catch (e) {
      console.error(`${logTag} linkage refresh failed`, e);
    }
  }
};

export const applyLinkageClick = async ({ params, linkages, charts, refetchTarget, logTag = '[BI]' }) => {
  const filterValue = params.name || String(params.value);
  for (const lk of linkages) {
    if (lk.scope === 'same-panel' && Array.isArray(lk.targetChartIds) && lk.targetChartIds.length > 0) {
      await applySamePanelLinkage(lk, charts, refetchTarget, filterValue, logTag);
    }
    if (lk.scope === 'cross-panel' && lk.targetPanelId) {
      savePendingLinkageFilters([
        {
          sourceField: lk.sourceField,
          targetField: lk.targetField || lk.sourceField,
          filterValue
        }
      ]);
      return true;
    }
  }
  return false;
};

/**
 * 下钻一层：在 chart 上维护 _drillPath / _drillOriginXAxis。
 * @returns {{drills: Array, path: Array}|null} null 表示已到最深或点击无维度名
 */
export const advanceDrill = (chart, params, onMaxLevel) => {
  const drills = getDrillConfig(chart);
  const path = chart._drillPath || (chart._drillPath = []);
  if (path.length >= drills.length) {
    onMaxLevel?.();
    return null;
  }
  if (path.length === 0) {
    try {
      chart._drillOriginXAxis = JSON.parse(chart.xAxis || '[]');
    } catch {
      chart._drillOriginXAxis = [];
    }
  }
  const currentField =
    path.length === 0 ? chart._drillOriginXAxis[0]?.originName || null : drills[path.length - 1].field;
  const nextDrill = drills[path.length];
  if (!params.name) return null;
  path.push({ field: currentField, label: nextDrill.label || nextDrill.field, value: params.name });
  return { drills, path };
};

/** 按当前下钻层级构建查询维度与过滤条件（保留原过滤与联动过滤）
 *  @param {Array} extraFilters 面板级过滤（查看页使用；嵌入渲染器无面板过滤传空） */
export const buildDrillQuery = (chart, drills, extraFilters = []) => {
  const path = chart._drillPath || [];
  const level = path.length;
  let dim;
  if (level === 0) {
    dim = chart._drillOriginXAxis?.[0] || { originName: '', name: '' };
  } else {
    const t = drills[level - 1];
    dim = { originName: t.field, name: t.label || t.field, deType: 0, groupType: 'd' };
  }
  let baseFilter = [];
  if (chart.customFilter) {
    try {
      const p = JSON.parse(chart.customFilter);
      baseFilter = Array.isArray(p) ? p : [];
    } catch {
      /* ignore */
    }
  }
  const drillFilters = path.filter(p => p.field).map(p => ({ field: p.field, op: '=', value: p.value }));
  const linkageFilters = Array.isArray(chart._linkageFilters) ? chart._linkageFilters : [];
  return { dim, filters: [...baseFilter, ...extraFilters, ...linkageFilters, ...drillFilters] };
};

/**
 * 按图表轴配置解析维度/度量视图（自 buildChartOption 拆出，降低圈复杂度）。
 * 维度/度量按 xAxis/yAxis 配置排序取列，不再按响应字段顺序切片；轴配置非法时回退响应字段顺序。
 */
const resolveAxisView = (chart, fields) => {
  let axisView = fields;
  let axisDimCount = 1;
  try {
    const parseAxisCfg = axisJson => {
      const arr = JSON.parse(axisJson || '[]');
      return arr.map(el => (typeof el === 'string' ? JSON.parse(el) : el)).filter(el => el?.originName);
    };
    const resp = fields || [];
    const xCfg = parseAxisCfg(chart.xAxis);
    const yCfg = parseAxisCfg(chart.yAxis);
    if (xCfg.length) axisDimCount = Math.max(1, xCfg.length);
    if (xCfg.length || yCfg.length) {
      const byName = new Map(resp.map(f => [f.name, f]));
      const dimView = xCfg.map(el => byName.get(el.originName)).filter(Boolean);
      const matchedY = yCfg.map(el => byName.get(el.originName));
      let measureView;
      if (yCfg.length && matchedY.every(Boolean)) {
        measureView = matchedY.map((f, i) => ({ ...f, label: yCfg[i].name || f.label }));
      } else {
        measureView = resp.slice(xCfg.length).map((f, i) => (yCfg[i] ? { ...f, label: yCfg[i].name || f.label } : f));
      }
      const view = [...(dimView.length ? dimView : resp.slice(0, xCfg.length)), ...measureView];
      if (view.length) axisView = view;
    }
  } catch {
    /* 轴配置非法时回退响应字段顺序 */
  }
  return { axisView, axisDimCount };
};

/**
 * 高级配置趋势线/预测线追加（自 buildChartOption 拆出，降低圈复杂度）。
 * 每个度量系列各一条趋势线/预测段；趋势线用固定对比色（数值与原线重合时也可分辨），
 * 预测线颜色跟随图表配色方案（与主系列同色系，靠虚线样式区分）。
 */
const appendTrendAndPrediction = (series, xData, advCfg, formulaLines, themeColors) => {
  const lr = data => {
    const n = data.length;
    if (n < 2) return { slope: 0, intercept: 0 };
    let sumX = 0,
      sumY = 0,
      sumXY = 0,
      sumXX = 0;
    for (let i = 0; i < n; i++) {
      sumX += i;
      sumY += data[i];
      sumXY += i * data[i];
      sumXX += i * i;
    }
    const slope = (n * sumXY - sumX * sumY) / (n * sumXX - sumX * sumX);
    return { slope, intercept: (sumY - slope * sumX) / n };
  };
  const seriesColor = i => themeColors[i % themeColors.length];
  const trendPalette = ['#ff9800', '#9c27b0', '#00bcd4', '#ff5722', '#795548'];
  const realCount = series.length;
  if (advCfg.trendLine?.enabled) {
    series.slice(0, realCount).forEach((s, i) => {
      const nums = (s.data || []).map(v => Number(v) || 0);
      if (nums.length >= 2) {
        const { slope, intercept } = lr(nums);
        if (advCfg.trendLine.showFormula)
          formulaLines.push(
            `${s.name}：y = ${slope.toFixed(2)}x ${intercept >= 0 ? '+' : '-'} ${Math.abs(intercept).toFixed(2)}`
          );
        series.push({
          name: '趋势·' + s.name,
          type: 'line',
          data: nums.map((_, k) => Number((slope * k + intercept).toFixed(2))),
          lineStyle: { type: 'dashed', width: 1.5, color: trendPalette[i % trendPalette.length] },
          symbol: 'none',
          tooltip: { show: false }
        });
      }
    });
  }
  if (advCfg.prediction?.enabled) {
    const periods = advCfg.prediction.periods || 5;
    const predSeries = [];
    series.slice(0, realCount).forEach((s, i) => {
      const nums = (s.data || []).map(v => Number(v) || 0);
      if (nums.length < 3) return;
      const predData = [];
      if (advCfg.prediction.method === 'movingAverage') {
        const win = Math.min(3, nums.length);
        const avg = nums.slice(-win).reduce((a, b) => a + b, 0) / win;
        for (let k = 0; k < periods; k++) predData.push(Number(avg.toFixed(2)));
      } else {
        const { slope, intercept } = lr(nums);
        for (let k = 0; k < periods; k++) predData.push(Number((slope * (nums.length + k) + intercept).toFixed(2)));
      }
      predSeries.push({
        name: '预测·' + s.name,
        type: 'line',
        data: [...new Array(nums.length).fill(null), ...predData],
        lineStyle: { type: 'dotted', width: 2, color: seriesColor(i) },
        itemStyle: { color: seriesColor(i) },
        symbol: 'circle',
        symbolSize: 4
      });
    });
    if (predSeries.length) {
      for (let k = 0; k < periods; k++) xData.push('预测' + (k + 1));
      series.push(...predSeries);
    }
  }
};

export const buildChartOption = (chart, fields, rows) => {
  const type = chart.type || 'bar';
  // @AI-GEN:2026-11-18 [FIX] by [GLM] ZR 视图端此前完全不读 customAttr.colorTheme，
  // 编辑器里选中的配色方案在发布/预览/嵌入渲染时全部回退 ECharts 默认色（表现为"配色不生效"）。
  // 与 editorChartOption 同源取色，保证编辑态与查看态一致。
  const attrs = parseChartAttr(chart);
  const themeColors = COLOR_THEMES[attrs.colorTheme || 0]?.colors || COLOR_THEMES[0].colors;
  //@AI-GEN:2026-11-06 [FIX] by [GLM] ZR 维度/度量按图表轴配置排序取列，不再按响应字段顺序切片：
  // SQL 型数据集返回全列，旧逻辑把维度后第一列（如平台ID）当第一根度量线，图表画出"数据 id"。
  const { axisView, axisDimCount } = resolveAxisView(chart, fields);
  const fieldNames = axisView.map(f => f.name) || [];
  // 展示名（label=数据集字段中文名）与取值键（name=原始列名/f{i}别名）分离
  const displayNames = axisView.map(f => f.label || f.name) || [];
  const dimField = fieldNames[0] || 'x';
  const measureFields = fieldNames.slice(axisDimCount);

  // 指标卡（type === 'label'）与列表（table-normal）由 DOM 组件渲染，renderChart 提前返回，不会进入本函数
  if (type.startsWith('pie')) {
    return {
      color: themeColors,
      tooltip: { trigger: 'item' },
      legend: { bottom: 0 },
      series: [
        {
          type: 'pie',
          radius: type === 'pie-donut' ? ['40%', '70%'] : '70%',
          data: rows.map(r => ({ name: r[dimField], value: r[measureFields[0]] })),
        }
      ]
    };
  }
  if (type === 'gauge') {
    return {
      color: themeColors,
      series: [
        { type: 'gauge', data: [{ value: rows[0] ? Object.values(rows[0])[0] || 0 : 0 }], detail: { fontSize: 20 } }
      ]
    };
  }
  if (type === 'table-normal') {
    return {
      tooltip: { trigger: 'item' },
      dataset: { dimensions: displayNames, source: rows.map(r => fieldNames.map(f => r[f])) },
      grid: { left: 10, right: 10, bottom: 10, top: 10, containLabel: true }
    };
  }
  const xData = rows.map(r => r[dimField]);
  const series = measureFields.map((mf, mfi) => ({
    name: displayNames[mfi + 1] || mf,
    type: type.startsWith('bar') ? 'bar' : 'line',
    data: rows.map(r => r[mf]),
    smooth: type === 'line' || type === 'area',
    areaStyle: type === 'area' ? {} : undefined
  }));
  //@AI-GEN:2026-11-06 [NEW] by [GLM] ZR 视图端补齐高级配置趋势线/预测（原仅编辑器实现，发布/驾驶舱看不到）：
  const formulaLines = [];
  let advCfg = null;
  try {
    advCfg = chart.advancedConfig ? JSON.parse(chart.advancedConfig) : null;
  } catch {
    /* ignore */
  }
  const isAxisChartType = type.startsWith('bar') || type === 'line' || type === 'area';
  if (advCfg && isAxisChartType && (advCfg.trendLine?.enabled || advCfg.prediction?.enabled)) {
    appendTrendAndPrediction(series, xData, advCfg, formulaLines, themeColors);
  }
  const opt = { color: themeColors, tooltip: { trigger: 'axis' }, legend: { bottom: 0 }, series };
  if (formulaLines.length)
    opt.title = {
      text: chart.title || '',
      subtext: formulaLines.join('\n'),
      left: 'center',
      top: 2,
      subtextStyle: { color: '#909399', fontSize: 11, lineHeight: 15 }
    };
  if (type === 'bar-horizontal') {
    opt.yAxis = { type: 'category', data: xData };
    opt.xAxis = { type: 'value' };
  } else {
    opt.xAxis = { type: 'category', data: xData };
    opt.yAxis = { type: 'value' };
  }
  return opt;
};