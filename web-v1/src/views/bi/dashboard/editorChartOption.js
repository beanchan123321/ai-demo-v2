// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S3776(cx122) 按图表类型拆分构建函数、S6582、S3358
//@AI-GEN:2026-11-17 [FIX] by [GLM] CHB - Sonar S7773：isNaN 改 Number.isNaN
//@AI-GEN:2026-11-13 [NEW] by [GLM] ZCH 编辑器图表 ECharts option 构建（从 Editor.vue 外置）
/**
 * 设计器画布的图表 option 构建（比发布/嵌入渲染器多高级样式、辅助线、雷达等能力）。
 * theme 由调用方传入（'dark' / 其它），attrs 为已解析的 customAttr，避免函数内重复解析。
 */
// 图表系列类型
export const mapChartType = type => {
  if (type.startsWith('bar')) return 'bar';
  if (type === 'area' || type === 'line') return 'line';
  if (type === 'scatter') return 'scatter';
  return 'bar';
};

// 计算辅助线数值
export const computeAuxLineValue = (data, type, customValue) => {
  if (type === 'custom') return Number(customValue) || 0;
  const values = data.filter(v => typeof v === 'number');
  if (values.length === 0) return 0;
  if (type === 'average') return values.reduce((a, b) => a + b, 0) / values.length;
  if (type === 'max') return Math.max(...values);
  if (type === 'min') return Math.min(...values);
  return 0;
};

// 线性回归计算
export const linearRegression = data => {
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
  const intercept = (sumY - slope * sumX) / n;
  return { slope, intercept };
};

export const COLOR_THEMES = [
  { name: '默认', colors: ['#5470c6', '#91cc75', '#fac858', '#ee6666', '#73c0de', '#3ba272', '#fc8452', '#9a60b4'] },
  { name: '科技', colors: ['#409eff', '#67c23a', '#e6a23c', '#f56c6c', '#909399', '#00c1de', '#ff8c00', '#8b5cf6'] },
  { name: '商务', colors: ['#2563eb', '#059669', '#d97706', '#dc2626', '#7c3aed', '#0891b2', '#e11d48', '#65a30d'] },
  { name: '暗夜', colors: ['#818cf8', '#34d399', '#fbbf24', '#f87171', '#38bdf8', '#a78bfa', '#fb923c', '#4ade80'] },
  { name: '清爽', colors: ['#06b6d4', '#10b981', '#f59e0b', '#ef4444', '#6366f1', '#ec4899', '#84cc16', '#14b8a6'] },
  { name: '复古', colors: ['#d97706', '#7c2d12', '#4d7c0f', '#1e40af', '#9f1239', '#0f766e', '#b45309', '#4c1d95'] },
  { name: '活力', colors: ['#f43f5e', '#fb923c', '#facc15', '#4ade80', '#2dd4bf', '#60a5fa', '#c084fc', '#f472b6'] },
  { name: '海洋', colors: ['#0369a1', '#0891b2', '#06b6d4', '#14b8a6', '#22d3ee', '#0ea5e9', '#6366f1', '#3b82f6'] },
  { name: '暖阳', colors: ['#dc2626', '#ea580c', '#d97706', '#ca8a04', '#65a30d', '#16a34a', '#0891b2', '#7c3aed'] },
  { name: '石墨', colors: ['#f8fafc', '#cbd5e1', '#94a3b8', '#64748b', '#475569', '#334155', '#e2e8f0', '#94a3b8'] }
];

/**
 * 按图表轴配置解析维度/度量视图（自 buildEditorChartOption 拆出，降低圈复杂度）。
 * 度量 originName 查不中（db 型列名是 f{i} 聚合别名）时回退响应顺序并按轴配置回填展示名，db 型行为不变。
 */
const resolveEditorAxisView = (chart, fields) => {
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
    axisDimCount = Math.max(1, xCfg.length);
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
  } catch {}
  const fieldNames = axisView.map(f => f.name) || [];
  // 展示名（label=数据集字段中文名）与取值键（name=原始列名/f{i}别名）分离
  const displayNames = axisView.map(f => f.label || f.name) || [];
  return { fieldNames, displayNames, axisDimCount };
};

/** 列表组件 option（自 buildEditorChartOption 拆出，降低圈复杂度） */
const buildTableOptionEditor = (chart, title, displayNames, fieldNames, rows) => ({
  title,
  tooltip: { trigger: 'item' },
  dataset: { dimensions: displayNames, source: rows.map(r => fieldNames.map(f => r[f])) },
  grid: { left: 10, right: 10, bottom: 10, top: chart.title ? 40 : 10, containLabel: true }
});

/** 指标卡维度显示名：优先数据集字段中文名（label），旧图表存的 name 可能是改名前英文（自 buildEditorChartOption 拆出） */
const resolveLabelDim = (chart, fields) => {
  let labelDim = '';
  try {
    const xArr = JSON.parse(chart.xAxis || '[]');
    const xFirst = xArr[0];
    const xObj = typeof xFirst === 'string' ? JSON.parse(xFirst) : xFirst;
    if (xObj) {
      const cur = (fields || []).find(f => f.name === xObj.originName);
      labelDim = cur?.label || xObj.name || xObj.originName || '';
    }
  } catch {}
  return labelDim;
};

/** 指标卡维度显示名兜底：数据集字段显示名是英文原名时映射为中文 //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取 */
const resolveLabelDisplayDim = labelDim => {
  if (labelDim && !/[\u4e00-\u9fa5]/.test(labelDim)) {
    const FIELD_CN = {
      meeting_status_name: '会议状态',
      meeting_type_name: '会议类型',
      meeting_subject: '会议主题',
      attendee_count: '参会人数',
      room_location: '会议室位置',
      room_name: '会议室名称',
      room_ref_id: '会议室关联ID',
      device_status_name: '设备状态',
      fault_count: '故障数',
      ongoing_meeting_count: '进行中会议数',
      has_online_meeting: '是否有进行中会议',
      terminal_count: '绑定终端数',
      inspection_fault_unresolved_total: '未处理故障数'
    };
    if (FIELD_CN[labelDim]) return FIELD_CN[labelDim];
  }
  return labelDim;
};

/** 指标卡主/副文案组装：配置了字段映射走「标签：值单位」，否则回退旧「值 / 按 维度 统计」 */
const composeLabelText = (labelCfg, row0, unit, labelDim) => {
  const pick = name => (row0 && name && row0[name] != null && row0[name] !== '' ? String(row0[name]) : null);
  if (labelCfg.labelField || labelCfg.valueField) {
    const lv = pick(labelCfg.labelField);
    let vv = pick(labelCfg.valueField);
    if (vv == null && row0) vv = String(Object.values(row0).find(v => v != null && v !== '') ?? 0);
    const uv = unit || pick(labelCfg.unitField) || '';
    return { mainText: `${lv ? lv + '：' : ''}${vv ?? 0}${uv}`, subText: '' };
  }
  // @AI-GEN:2026-11-18 [FIX] by [GLM] CHB vue-review F-021/L04：未配置字段映射时回退旧「值 / 按 维度 统计」，
  // 取首行首个非空值兜底——否则 mainText 为 undefined，下方 mainText.includes('{v|') 直接 TypeError（图表渲染白屏）
  const mainText = row0 ? String(Object.values(row0).find(v => v != null && v !== '') ?? 0) : '0';
  return { mainText, subText: labelDim ? `按 ${labelDim} 统计` : '' };
};

/** 指标卡 option（自 buildEditorChartOption 拆出，降低圈复杂度） */
const buildLabelOptionEditor = (chart, fields, rows, { theme, attrs, colors }) => {
  // SQL 型数据集返回原始行（全列），优先取 Y 轴配置的度量字段；部分行度量可能为 NULL。
  // 注意 yAxis/xAxis 元素是双重 JSON 编码（选项值本身是 JSON 字符串）
  const labelDim = resolveLabelDisplayDim(resolveLabelDim(chart, fields)); //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 维度名兜底提取
  // 指标卡专属样式 //@AI-GEN:2026-10-22 [MOD] by [GLM] ZR（数值色=调色板自选 valueColor 优先于配色第一色；字号 fontSize 可调）
  const unit = attrs.unit || '';
  const labelCfg = attrs.labelConfig || {};
  const dark = theme === 'dark';
  const valueFill = labelCfg.valueColor || colors[0] || (dark ? '#e0e0e0' : '#30343b');
  const valueFontSize = Number(labelCfg.fontSize) || 34;
  const dimFill = colors[1] || (dark ? '#9aa7b8' : '#8b97a6');
  // 位置：水平基准 12px + offsetX；垂直基准（上 90/中 160/下 280px）+ offsetY
  const offX = Number(labelCfg.offsetX ?? 12);
  const offY = Number(labelCfg.offsetY ?? 0);
  // 文本对齐（原嵌套三元提取为独立语句，Sonar S3358）
  let textAlign = 'left';
  if (labelCfg.hAlign === 'center') textAlign = 'center';
  else if (labelCfg.hAlign === 'right') textAlign = 'right';

  // 组合展示：配置了 标签/数值/单位 字段映射时，渲染「标签：值单位」；否则回退旧「值 / 按 维度 统计」
  //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 文案组装提取
  const row0 = rows.length ? rows[0] : null;
  const { mainText, subText } = composeLabelText(labelCfg, row0, unit, labelDim);

  const labelTitle = chart.title
    ? { text: chart.title, left: 10, top: 8, textStyle: { fontSize: 14, fontWeight: 'bold', color: valueFill } }
    : undefined;

  const useRich = mainText.includes('{v|');
  const richV = useRich
    ? {
        rich: {
          v: { fontSize: valueFontSize, fontWeight: 'bold', fill: valueFill },
          u: { fontSize: 16, fill: dimFill }
        }
      }
    : { fontSize: valueFontSize, fontWeight: 'bold', fill: valueFill };

  return {
    title: labelTitle,
    backgroundColor: attrs.bgImage ? { image: attrs.bgImage } : undefined,
    graphic: [
      //@AI-GEN:2026-10-22 [FIX] by [GLM] ZR（组合模式 style 补 fontSize：此前该分支无 fontSize，graphic 固定 12px 导致字号不生效）
      {
        type: 'text',
        left: offX,
        top: offY,
        style: {
          text: mainText,
          fontSize: valueFontSize,
          fontWeight: 'bold',
          fill: valueFill,
          ...(useRich ? richV : {}),
          textAlign
        }
      },
      { type: 'text', left: offX, top: offY + 46, style: { text: subText, fontSize: 13, fill: dimFill, textAlign } }
    ]
  };
};

/** 饼图/仪表盘/漏斗/雷达/散点 option（自 buildEditorChartOption 拆出，降低圈复杂度） */
const buildPieOptionEditor = ({ type, title, colors, legend, showLabel, dimField, measureFields, rows }) => {
  // 半径（原嵌套三元提取为独立语句，Sonar S3358）
  let radius = '70%';
  if (type === 'pie-donut') radius = ['40%', '70%'];
  else if (type === 'pie-rose') radius = ['10%', '70%'];
  return {
    title,
    color: colors,
    tooltip: { trigger: 'item' },
    legend,
    series: [
      {
      type: 'pie',
      radius,
      roseType: type === 'pie-rose' ? 'radius' : undefined,
      data: rows.map(r => ({ name: r[dimField], value: r[measureFields[0]] })),
      label: { show: showLabel }
      }
    ]
  };
};

const buildGaugeOptionEditor = ({ title, colors, rows }) => {
  const val = rows[0] ? Object.values(rows[0])[0] || 0 : 0;
  return { title, color: colors, series: [{ type: 'gauge', data: [{ value: val }], detail: { fontSize: 20 } }] };
};

const buildFunnelOptionEditor = ({ title, colors, legend, showLabel, dimField, measureFields, rows }) => ({
  title,
  color: colors,
  tooltip: { trigger: 'item' },
  legend,
  series: [
    {
      type: 'funnel',
      data: rows.map(r => ({ name: r[dimField], value: r[measureFields[0]] })),
      label: { show: showLabel, position: 'inside' }
    }
  ]
});

const buildRadarOptionEditor = ({ title, colors, legend, xData, rows, displayNames, axisDimCount, measureFields }) => {
  // Doris 数值列经 JDBC 返回为字符串，radar 需要数值才能绘制数据多边形
  const radarValues = rows.map(r => Number(r[measureFields[0]]) || 0);
  const indicators = xData.map((d, i) => ({
    name: d,
    max: Math.max(radarValues[i] || 0, ...radarValues) * 1.2 || 100
  }));
  return {
    title,
    color: colors,
    tooltip: {},
    legend,
    radar: { indicator: indicators },
    series: [
      {
      type: 'radar',
      data: [{ value: radarValues, name: displayNames[axisDimCount] || measureFields[0] }]
      }
    ]
  };
};

const buildScatterOptionEditor = ({ title, colors, legend, rows, dimField, measureFields, displayNames, axisDimCount, theme }) => {
  const axisLabelColor = theme === 'dark' ? '#ccc' : '#666';
  return {
    title,
    color: colors,
    tooltip: {},
    legend,
    xAxis: { name: displayNames[0] || dimField, axisLabel: { color: axisLabelColor } },
    yAxis: {
      name: displayNames[axisDimCount] || measureFields[0] || '',
      axisLabel: { color: axisLabelColor }
    },
    series: [{ type: 'scatter', data: rows.map(r => [r[dimField], Number(r[measureFields[0]]) || 0]) }]
  };
};

/** 阈值命中色（自 buildAxisChartOptionEditor 拆出） */
const thresholdColor = (advCfg, colors) => params => {
  const val = typeof params.value === 'number' ? params.value : 0;
  for (const th of advCfg.thresholds) {
    let match = false;
    if (th.op === '>') match = val > th.value;
    else if (th.op === '<') match = val < th.value;
    else if (th.op === '>=') match = val >= th.value;
    else if (th.op === '<=') match = val <= th.value;
    else if (th.op === '=') match = val === th.value;
    if (match) return th.color;
  }
  return colors[0];
};

/**
 * 高级配置趋势线/预测线追加（自 buildAxisChartOptionEditor 拆出，降低圈复杂度）。
 * 每个度量系列各一条；趋势线用固定对比色轮换，数值与原线重合（常数序列）时也能靠颜色+虚线分辨 //@AI-GEN:2026-11-06 [MOD] by [GLM] ZR
 */
const appendEditorTrendPrediction = (series, xData, advCfg, colors, formulaLines) => {
  const realCount = series.length;
  const seriesColor = i => colors[i % colors.length];
  const trendPalette = ['#ff9800', '#9c27b0', '#00bcd4', '#ff5722', '#795548'];
  if (advCfg.trendLine?.enabled) {
    series.slice(0, realCount).forEach((s, i) => {
      const nums = (s.data || []).map(v => Number(v) || 0);
      if (nums.length >= 2) {
        const { slope, intercept } = linearRegression(nums);
        if (advCfg.trendLine.showFormula)
          formulaLines.push(
            `趋势·${s.name}：y = ${slope.toFixed(2)}x ${intercept >= 0 ? '+' : '-'} ${Math.abs(intercept).toFixed(2)}`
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
        const window = Math.min(3, nums.length);
        const avg = nums.slice(-window).reduce((a, b) => a + b, 0) / window;
        for (let k = 0; k < periods; k++) predData.push(Number(avg.toFixed(2)));
      } else {
        const { slope, intercept } = linearRegression(nums);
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
      // 扩展 X 轴：预测区类目
      for (let k = 0; k < periods; k++) xData.push('预测' + (k + 1));
      series.push(...predSeries);
    }
  }
};

/** 轴类图表（bar/line/area/bar-horizontal）option：含高级配置辅助线/阈值/趋势/预测（自 buildEditorChartOption 拆出） */
const buildAxisChartOptionEditor = (chart, rows, { type, theme, attrs, colors, legend, title, showLabel, displayNames, axisDimCount, fieldNames }) => {
  const dimField = fieldNames[0] || 'x';
  const measureFields = fieldNames.slice(axisDimCount);
  const xData = rows.map(r => r[dimField]);
  const primaryMeasure = measureFields[0];
  const primaryData = rows.map(r => r[primaryMeasure]);

  // 解析高级配置
  let advCfg = { auxiliaryLines: [], thresholds: [], trendLine: { enabled: false }, prediction: { enabled: false } };
  try {
    advCfg = chart.advancedConfig ? JSON.parse(chart.advancedConfig) : advCfg;
  } catch {}

  // 辅助线 (markLine) //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 系列构建/轴配置提取
  const markLineData = (advCfg.auxiliaryLines || []).map(al => ({
    yAxis: computeAuxLineValue(primaryData, al.type, al.value),
    name: al.label || al.type,
    label: { formatter: al.label || al.type, position: 'end' },
    lineStyle: { color: al.color || '#f56c6c', type: al.lineStyle || 'dashed' }
  }));

  const series = buildAxisSeries({ rows, type, measureFields, displayNames, axisDimCount,
      markLineData, advCfg, colors, showLabel });

  const formulaLines = [];
  appendEditorTrendPrediction(series, xData, advCfg, colors, formulaLines);

  const baseOpt = { title, color: colors, tooltip: { trigger: 'axis' }, legend, series };
  // 显示公式：趋势回归公式以副标题形式展示在图表顶部 //@AI-GEN:2026-11-06 [FIX] by [GLM] ZR（showFormula 此前未实现）
  if (formulaLines.length) {
    baseOpt.title = {
      ...(title || { text: '' }),
      subtext: formulaLines.join('\n'),
      left: 'center',
      top: 2,
      subtextStyle: { color: '#909399', fontSize: 11, lineHeight: 15 }
    };
  }

  applyEditorAxis(baseOpt, type, attrs, theme, xData);

  return baseOpt;
};

/** 轴类图表度量系列构建上下文（S107 参数打包 //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB） */
const buildAxisSeries = ctx =>
  ctx.measureFields.map((mf, mfi) => {
    const s = {
      name: ctx.displayNames[ctx.axisDimCount + mfi] || mf,
      type: mapChartType(ctx.type),
      data: ctx.rows.map(r => r[mf]),
      smooth: ctx.type === 'line' || ctx.type === 'area',
      areaStyle: ctx.type === 'area' ? {} : undefined,
      label: { show: ctx.showLabel, position: ctx.type === 'bar' || ctx.type === 'bar-horizontal' ? 'top' : 'none' }
    };
    // 第一个度量应用辅助线
    if (mfi === 0 && ctx.markLineData.length > 0) {
      s.markLine = { silent: true, data: ctx.markLineData, symbol: 'none' };
    }
    // 阈值配色
    if (mfi === 0 && (ctx.advCfg.thresholds || []).length > 0) {
      s.itemStyle = { color: thresholdColor(ctx.advCfg, ctx.colors) };
    }
    return s;
  });

/** 轴配置装配：横向条形图交换 X/Y 类别轴与数值轴 //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取 */
const applyEditorAxis = (baseOpt, type, attrs, theme, xData) => {
  if (type === 'bar-horizontal') {
    applyHorizontalAxis(baseOpt, attrs, theme, xData);
  } else {
    baseOpt.xAxis = { type: 'category', data: xData, ...buildCommonAxis(attrs, theme, false) };
    baseOpt.yAxis = { type: 'value', ...buildCommonAxis(attrs, theme, true) };
  }
};

/** X/Y 公共轴样式装配（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取）：isY 区分显示默认值方向 */
const buildCommonAxis = (attrs, theme, isY) => {
  const axisLabelColor = theme === 'dark' ? '#ccc' : '#666';
  const cfg = isY ? attrs.yAxisConfig || {} : attrs.xAxisConfig || {};
  const unitSuffix = String(attrs.yAxisConfig?.unitSuffix || ''); //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S6582 可选链
  const formatWithUnit = v => {
    const n = Number(v);
    return (Number.isNaN(n) ? v : n) + unitSuffix;
  };
  const visible = cfg.show !== false;
  const lineStyle = { color: cfg.axisLineColor || (theme === 'dark' ? '#444' : '#cccccc') };
  return {
    axisLabel: {
      rotate: isY ? 0 : attrs.xAxisRotate || 0,
      color: axisLabelColor,
      formatter: unitSuffix ? v => formatWithUnit(v) : undefined
    },
    axisLine: { show: visible, lineStyle },
    splitLine: {
      show: isY ? cfg.splitLineShow !== false : !!cfg.splitLineShow,
      lineStyle: { color: cfg.splitLineColor || (theme === 'dark' ? '#333' : '#e5e5e5') }
    }
  };
};

/** 横向条形图：Y=类别轴（数据维度）、X=数值轴（单位后缀格式化） */
const applyHorizontalAxis = (baseOpt, attrs, theme, xData) => {
  const axisLabelColor = theme === 'dark' ? '#ccc' : '#666';
  const yAxisCfg = attrs.yAxisConfig || {};
  const unitSuffix = String(yAxisCfg.unitSuffix || '');
  const formatWithUnit = v => {
    const n = Number(v);
    return (Number.isNaN(n) ? v : n) + unitSuffix;
  };
  const yAxisVisible = yAxisCfg.show !== false;
  baseOpt.yAxis = {
    type: 'category',
    data: xData,
    axisLabel: { color: axisLabelColor },
    axisLine: {
      show: yAxisVisible,
      lineStyle: { color: yAxisCfg.axisLineColor || (theme === 'dark' ? '#444' : '#cccccc') }
    }
  };
  baseOpt.xAxis = {
    type: 'value',
    axisLabel: { color: axisLabelColor, formatter: unitSuffix ? v => formatWithUnit(v) : undefined },
    splitLine: {
      show: yAxisCfg.splitLineShow !== false,
      lineStyle: { color: yAxisCfg.splitLineColor || (theme === 'dark' ? '#333' : '#e5e5e5') }
    }
  };
};

export const buildEditorChartOption = (chart, fields, rows, { theme, attrs }) => {
  const type = chart.type || 'bar';
  const { fieldNames, displayNames, axisDimCount } = resolveEditorAxisView(chart, fields);
  const colors = COLOR_THEMES[attrs.colorTheme || 0]?.colors || COLOR_THEMES[0].colors;
  const title = chart.title
    ? {
        text: chart.title,
        left: 'center',
        textStyle: { fontSize: 14, color: theme === 'dark' ? '#e0e0e0' : '#303133' }
      }
    : undefined;

  // Legend 配置 //@AI-GEN:2026-10-22 [MOD] by [GLM] ZR（图例文字样式可配，缺省回退现状）
  const legendPos = attrs.legendPos || 'bottom';
  const legendText = attrs.legendText || {};
  const legend =
    legendPos === 'none'
      ? { show: false }
      : {
          [legendPos]: 0,
          textStyle: {
            color: legendText.color || (theme === 'dark' ? '#ccc' : '#666'),
            fontSize: legendText.fontSize || 12
          }
        };
  const showLabel = attrs.showLabel !== false;

  // 表格类型特殊处理
  if (type === 'table-normal') {
    return buildTableOptionEditor(chart, title, displayNames, fieldNames, rows);
  }

  // 指标卡
  if (type === 'label') {
    return buildLabelOptionEditor(chart, fields, rows, { theme, attrs, colors });
  }

  const dimField = fieldNames[0] || 'x';
  const measureFields = fieldNames.slice(axisDimCount);
  const xData = rows.map(r => r[dimField]);

  // 饼图系列
  if (type.startsWith('pie')) {
    return buildPieOptionEditor({ type, title, colors, legend, showLabel, dimField, measureFields, rows });
  }

  // 仪表盘
  if (type === 'gauge') {
    return buildGaugeOptionEditor({ title, colors, rows });
  }

  // 漏斗图
  if (type === 'funnel') {
    return buildFunnelOptionEditor({ title, colors, legend, showLabel, dimField, measureFields, rows });
  }

  // 雷达图
  if (type === 'radar') {
    return buildRadarOptionEditor({ title, colors, legend, xData, rows, displayNames, axisDimCount, measureFields });
  }

  // 散点图
  if (type === 'scatter') {
    return buildScatterOptionEditor({ title, colors, legend, rows, dimField, measureFields, displayNames, axisDimCount, theme });
  }

  // 轴类图表: bar / line / area / bar-horizontal
  return buildAxisChartOptionEditor(chart, rows, {
    type,
    theme,
    attrs,
    colors,
    legend,
    title,
    showLabel,
    displayNames,
    axisDimCount,
    fieldNames
  });
};
