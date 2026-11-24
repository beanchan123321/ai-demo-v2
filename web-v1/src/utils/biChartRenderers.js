//@AI-GEN:2026-11-17 [FIX] by [GLM] CHB - OCR：mixHex 内层参数 hex 遮蔽外层同名参数，改 hexStr 消除遮蔽
//@AI-GEN:2026-11-17 [FIX] by [GLM] CHB - Sonar S9383/S930/S7773：悬空 Promise 加 void；mixHex parse 补 hex 形参；parseInt 改 Number.parseInt
//@AI-GEN:2026-10-22 [MOD] by [GLM] CHB
//@AI-GEN:2026-10-12 [NEW] by [GLM] ZR
//@AI-GEN:2026-10-15 [MOD] by [GLM] ZR（词云改用 @antv/g2plot，与 DataEase 同方案）
/**
 * BI 扩展图表渲染工具 —— 词云（@antv/g2plot WordCloud）与地图（ECharts map + GeoJSON 层级下钻）。
 *
 * 词云参照 DataEase 1.18 做法：G2Plot WordCloud，wordField/weightField/colorField +
 * 固定 random 种子（布局可复现）+ rotation [0,0] 水平排布，构造后需调用 render()。
 * 地图使用阿里云 DataV GeoJSON（按需加载 + 模块级缓存），支持 全国→省→市 层级下钻。
 */
import { WordCloud } from '@antv/g2plot';
// @AI-GEN:2026-11-15 [FIX] by [GLM] CHB 地图 tooltip 动态区域名 escapeHtml 转义，阻断存储型 XSS
import { escapeHtml } from '@/utils/escapeHtml';

// ═══════════════════════════════════════════
// 词云
// ═══════════════════════════════════════════

const WORDCLOUD_COLORS = ['#409eff', '#67c23a', '#e6a23c', '#f56c6c', '#9c27b0', '#00bcd4', '#ff9800', '#7e57c2'];
const WORDCLOUD_DARK_COLORS = ['#79bbff', '#95d475', '#eebe77', '#f89898', '#c39bd3', '#66e0e0', '#ffc069', '#b39ddb'];

/**
 * 把词云渲染进容器（@antv/g2plot，DataEase 同款方案）。
 * 固定 random 种子保证布局可复现；rotation [0,0] 全水平，避免竖排出界。
 * @param {HTMLElement} el 容器（自动清空并设为定位基准）
 * @param {Array<{name:string, value:number}>} words 词与频次
 * @param {Object} opts { minFontSize, maxFontSize, maxWords, dark }
 * @returns {WordCloud} G2Plot 实例（调用方负责 destroy()）
 */
//@AI-GEN:2026-10-15 [MOD] by [GLM] ZR
export const renderWordCloudInto = (el, words = [], opts = {}) => {
  if (!el) return null;
  el.innerHTML = '';
  el.style.position = 'relative';
  el.style.overflow = 'hidden';
  const clean = words.filter(w => String(w.name ?? '').trim());
  if (!clean.length) return null;

  const maxWords = opts.maxWords || 60;
  const height = el.clientHeight || 260;
  const data = [...clean]
    .sort((a, b) => (Number(b.value) || 0) - (Number(a.value) || 0))
    .slice(0, maxWords)
    .map(w => ({ name: String(w.name ?? '').trim(), value: Number(w.value) || 0 }));

  const minFont = opts.minFontSize || 12;
  const maxFont = opts.maxFontSize || opts.maxFont || Math.max(26, Math.min(56, Math.floor(height / 4)));
  const palette = opts.dark ? WORDCLOUD_DARK_COLORS : WORDCLOUD_COLORS;

  const plot = new WordCloud(el, {
    data,
    wordField: 'name',
    weightField: 'value',
    colorField: 'name',
    color: palette,
    wordStyle: {
      fontFamily: 'Verdana, "PingFang SC", "Microsoft YaHei", sans-serif',
      fontSize: [minFont, maxFont],
      rotation: [0, 0],
      padding: 6
    },
    random: () => 0.5,
    legend: false,
    tooltip: { showTitle: false }
  });
  void plot.render();
  return plot;
};

/** 从查询结果行构建词云数据（第一个维度为词、第一个度量为频次） */
export const buildWordCloudData = (fields = [], rows = []) => {
  const dim = fields[0]?.name || 'x';
  const metric = fields[1]?.name;
  return rows.map(r => ({ name: r[dim], value: Number(metric ? r[metric] : 1) || 1 }));
};

/**
 * 渲染词云图表（展示层统一入口）：rows → 词数据 → renderWordCloudInto。
 * @returns {WordCloud|null} G2Plot 实例（调用方负责 destroy()）
 */
export const renderWordCloudChart = (el, fields = [], rows = [], dark = false) => {
  return renderWordCloudInto(el, buildWordCloudData(fields, rows), { dark });
};

/** 销毁词云/echarts 混存实例（G2Plot 用 destroy，ECharts 用 dispose） */
//@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
export const disposeChartInstance = instance => {
  if (!instance) return;
  if (typeof instance.destroy === 'function') instance.destroy();
  else if (typeof instance.dispose === 'function') instance.dispose();
};

// ═══════════════════════════════════════════
// 地图
// ═══════════════════════════════════════════

const GEO_BASE = '/geo/areas_v3/bound';
const geoCache = new Map(); // adcode -> { name, adcode, geoJson, children: [{name, adcode}] }
// 顶层 GeoJSON 自带 name 字段不完整，此处补齐常用层级名称（用于返回按钮文案）
const REGION_NAMES = { 100000: '全国' };

/**
 * 加载并注册区域 GeoJSON（含子区域信息，用于下钻）。
 * @param {string} adcode 区域 adcode，全国为 100000
 * @returns {{ mapName:string, adcode:string, name:string, children:Array }}
 */
export const loadRegionGeo = async (adcode = '100000') => {
  if (geoCache.has(adcode)) return geoCache.get(adcode);
  const url = `${GEO_BASE}/${adcode}_full.json`;
  const res = await fetch(url);
  if (!res.ok) throw new Error(`GeoJSON 加载失败 (${res.status})`);
  const geoJson = await res.json();
  const children = (geoJson.features || [])
    .map(f => ({ name: f.properties?.name, adcode: String(f.properties?.adcode || '') }))
    .filter(c => c.name);
  const entry = {
    adcode: String(adcode),
    name: geoJson.name || REGION_NAMES[String(adcode)] || '',
    geoJson,
    children,
    mapName: `bi-map-${adcode}`
  };
  geoCache.set(adcode, entry);
  return entry;
};

/** 按区域名从当前层级的子区域中找 adcode（用于点击下钻） */
export const findChildAdcode = (region, childAdcodes) => {
  if (!region) return null;
  const hit = childAdcodes.find(c => c.name === region);
  return hit ? hit.adcode : null;
};

/**
 * 构建地图 ECharts option。
 * @param {Array<{name:string, value:number}>} data 区域数据
 * @param {Object} opts { mapName, dark, max, colors, areaColor, borderColor, borderWidth, labelColor, labelShow }
 *   样式键（问题32）缺省时保持原硬编码/默认视觉：colors=默认蓝色系色带；itemStyle 仅在任一区域样式键
 *   提供时下发（原实现不下发 itemStyle，由 ECharts 默认区域样式渲染）；label 默认显示、颜色随明暗主题。
 */
export const buildMapOption = (data = [], opts = {}) => {
  // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题32）区域样式键：任一提供才下发 itemStyle，避免改变存量默认视觉
  const hasAreaStyle = opts.areaColor != null || opts.borderColor != null || opts.borderWidth != null;
  const itemStyle = hasAreaStyle
    ? {
        ...(opts.areaColor != null ? { areaColor: opts.areaColor } : {}),
        ...(opts.borderColor != null ? { borderColor: opts.borderColor } : {}),
        ...(opts.borderWidth != null ? { borderWidth: opts.borderWidth } : {})
      }
    : undefined;
  return {
    tooltip: {
      trigger: 'item',
      formatter: params =>
        `${escapeHtml(params.name)}<br/>${escapeHtml(opts.metricName || '数值')}: ${params.value ?? '-'}`
    },
    visualMap: {
      min: opts.min ?? 0,
      max: opts.max ?? Math.max(...data.map(d => Number(d.value) || 0), 1),
      left: 'left',
      top: 'bottom',
      calculable: true,
      textStyle: { color: opts.dark ? '#ccc' : '#666' },
      // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题32）色带可配：缺省保持原硬编码蓝色系
      inRange: { color: opts.colors || ['#e0f3ff', '#409eff', '#1d5fbf'] }
    },
    series: [
      {
        type: 'map',
        map: opts.mapName,
        roam: true,
        zoom: 1,
        data,
        ...(itemStyle ? { itemStyle } : {}),
        // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题32）标签显隐/颜色可配：缺省保持原默认（显示，明暗主题色）
        label: {
          show: opts.labelShow !== false,
          fontSize: 10,
          color: opts.labelColor || (opts.dark ? '#ddd' : '#333')
        },
        emphasis: { label: { show: true, fontWeight: 'bold' }, itemStyle: { areaColor: '#f9c74f' } },
        select: { disabled: true }
      }
    ]
  };
};

/**
 * 把查询结果行构建为地图区域数据（第一个维度为区域名、第一个度量为数值）。
 * 自动兼容"省/市"后缀：GeoJSON 名称一般不带后缀。
 */
export const buildMapData = (fields = [], rows = []) => {
  const dim = fields[0]?.name || 'x';
  const metric = fields[1]?.name;
  const normalize = name => String(name ?? '').replace(/(省|市|自治区|特别行政区|壮族|回族|维吾尔)/g, '');
  const byRegion = new Map();
  rows.forEach(r => {
    const key = normalize(r[dim]);
    if (!key) return;
    const value = Number(metric ? r[metric] : 1) || 0;
    byRegion.set(key, (byRegion.get(key) || 0) + value);
  });
  // 数据区域名保留原值用于 tooltip，同时提供归一化键匹配
  return rows
    .map(r => ({
      name: String(r[dim] ?? ''),
      normName: normalize(r[dim]),
      value: Number(metric ? r[metric] : 1) || 0
    }))
    .map(d => ({ ...d, value: byRegion.get(d.normName) ?? d.value }));
};

/** 地图数据匹配 GeoJSON 区域名（去掉行政区后缀后匹配） */
export const matchMapData = (data = [], children = []) => {
  if (!children.length) return data;
  const nameSet = new Set(children.map(c => c.name));
  return data.map(d => {
    if (nameSet.has(d.name)) return { name: d.name, value: d.value };
    // 归一化匹配：如 "浙江省" → "浙江"
    const hit = children.find(c => c.name.startsWith(d.name) || d.name.startsWith(c.name));
    return hit ? { name: hit.name, value: d.value } : { name: d.name, value: d.value };
  });
};

// ── 地图配色主题（问题32）────────────────────────────────
// customAttr.colorTheme 是配色方案索引（与 Editor.vue colorThemes 10 套同序：0 默认/1 科技/2 商务/3 暗夜/
// 4 清爽/5 复古/6 活力/7 海洋/8 暖阳/9 石墨），其它图表用整组 palette 着色系列；地图是单值填色，映射为
// 「浅→主→深」三段色带（visualMap.inRange），主色取各主题 palette 首色，主题 0 保持原硬编码默认色带不变。
// @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题32）
const MAP_THEME_MAIN_COLORS = [
  '#5470c6',
  '#409eff',
  '#2563eb',
  '#818cf8',
  '#06b6d4',
  '#d97706',
  '#f43f5e',
  '#0369a1',
  '#dc2626',
  '#f8fafc'
];
const MAP_DEFAULT_RAMP = ['#e0f3ff', '#409eff', '#1d5fbf'];

/** hex 颜色与白色/黑色按比例混合（t=0 原色，t=1 纯白/黑） */
const mixHex = (hex, other, t) => {
  const m = /^#?([0-9a-f]{6})$/i.exec(String(hex || '').trim());
  if (!m) return hex;
  const parse = hexStr => [0, 2, 4].map(i => Number.parseInt(hexStr.slice(i, i + 2), 16));
  const [r1, g1, b1] = parse(m[1]);
  const [r2, g2, b2] = other === 'white' ? [255, 255, 255] : [0, 0, 0];
  const ch = (a, b) =>
    Math.round(a + (b - a) * t)
      .toString(16)
      .padStart(2, '0');
  return `#${ch(r1, r2)}${ch(g1, g2)}${ch(b1, b2)}`;
};

/** 按配色主题索引取地图三段色带：浅(掺白 82%)→主色→深(掺黑 35%)；索引 0 保持旧默认色带（存量看板视觉不变） */
export const mapColorRamp = themeIndex => {
  const main = MAP_THEME_MAIN_COLORS[Number(themeIndex) || 0];
  if (!main) return MAP_DEFAULT_RAMP;
  if (Number(themeIndex) === 0) return MAP_DEFAULT_RAMP;
  return [mixHex(main, 'white', 0.82), main, mixHex(main, 'black', 0.35)];
};

/**
 * 渲染地图图表到 ECharts 实例（含区域点击逐级下钻）。
 * 返回上一级使用地图右上角的「返回上一级」按钮（栈大于 1 层时出现）——
 * 不用双击返回：双击会先触发两次单击下钻再弹回一层，形成永远回不去的层级陷阱。
 * 各页面共用：stack 保存在图表对象上（chart._mapStack），跨渲染保持下钻状态。
 * @param {Object} args { echarts, instance, fields, rows, dark, stack, customAttr, onError }
 *   customAttr（问题32）：图表 customAttr 解析结果（对象或 JSON 字符串均可），消费
 *   colorTheme（配色方案索引→色带）与 mapStyle（{areaColor,borderColor,borderWidth,labelColor,labelShow}）。
 */
export const renderMapChart = async args => {
  const { echarts, instance, fields = [], rows = [], dark = false, stack = [], customAttr, onError } = args;
  try {
    if (!stack.length) stack.push(await loadRegionGeo('100000'));
    const level = stack[stack.length - 1];
    echarts.registerMap(level.mapName, level.geoJson);

    // 数据下钻：xAxis 配置 ≥2 个维度字段时，全国层按第 0 维（省份）聚合，
    // 下钻到省级后按点击的省份过滤行、切到第 1 维（城市）作为区域名 //@AI-GEN:2026-11-09 [NEW] by [GLM] ZR
    let activeRows = rows;
    let activeFields = fields;
    if (fields.length >= 2 && stack.length > 1) {
      const clickedName = stack[stack.length - 1].clickedName;
      const provinceField = fields[0]?.name;
      if (clickedName && provinceField) {
        const norm = s => String(s ?? '').replace(/(省|市|自治区|特别行政区|壮族|回族|维吾尔)/g, '');
        activeRows = rows.filter(
          r => norm(r[provinceField]) === norm(clickedName) || norm(r[provinceField]).startsWith(norm(clickedName))
        );
      }
      activeFields = [{ name: fields[1].name }, ...fields.slice(2)];
    }

    const mapData = matchMapData(buildMapData(activeFields, activeRows), level.children);
    // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题32）地图样式接入：colorTheme→色带 + mapStyle→区域/标签样式，
    // 未配置任何样式键时 buildMapOption 缺省值与原硬编码完全一致
    let mapAttrs = {};
    if (customAttr != null) {
      mapAttrs =
        typeof customAttr === 'string'
          ? (() => {
              try {
                return JSON.parse(customAttr) || {};
              } catch {
                return {};
              }
            })()
          : customAttr;
    }
    const mapStyle = mapAttrs.mapStyle || {};
    instance.setOption(
      buildMapOption(mapData, {
        mapName: level.mapName,
        dark,
        metricName: activeFields[1]?.name || fields[1]?.name || '数值',
        colors: mapAttrs.colorTheme != null ? mapColorRamp(mapAttrs.colorTheme) : undefined,
        areaColor: mapStyle.areaColor,
        borderColor: mapStyle.borderColor,
        borderWidth: mapStyle.borderWidth,
        labelColor: mapStyle.labelColor,
        labelShow: mapStyle.labelShow
      }),
      true
    );

    // 重新渲染：单区域点击下钻（记录点击名供数据过滤）
    instance.off('click');
    instance.on('click', async params => {
      const childAdcode = findChildAdcode(params.name, level.children);
      if (!childAdcode) return; // 无子区域（市级），不下钻
      try {
        const child = await loadRegionGeo(childAdcode);
        child.clickedName = params.name; //@AI-GEN:2026-11-09 [NEW] 记录点击区域名供数据下钻过滤
        stack.push(child);
        await renderMapChart(args);
      } catch (e) {
        onError?.(e);
      }
    });

    // 「返回上一级」按钮：仅在下钻后（栈 > 1 层）显示。
    // 注意：group 内子元素不支持 left/top 百分比定位（会相对容器而非组内定位，
    // 导致背景框与文字错位），必须用组内 x/y 坐标 + 文字对齐属性。
    if (stack.length > 1) {
      const parentName = stack[stack.length - 2].name || '上一级';
      instance.setOption({
        graphic: [
          {
            id: 'biMapBackBtn',
            type: 'group',
            x: Math.max(10, instance.getWidth() - 124),
            y: 12,
            z: 200,
            cursor: 'pointer',
            onclick: () => {
              stack.pop();
              void renderMapChart(args);
            },
            children: [
              {
                type: 'rect',
                shape: { width: 104, height: 28, r: 14 },
                style: { fill: dark ? '#1e2d4a' : '#ecf5ff', stroke: '#409eff', lineWidth: 1 }
              },
              {
                type: 'text',
                x: 52,
                y: 15,
                style: {
                  text: `⬅ ${parentName}`,
                  fill: '#409eff',
                  fontSize: 12,
                  fontWeight: 'bold',
                  align: 'center',
                  verticalAlign: 'middle'
                },
                cursor: 'pointer'
              }
            ]
          }
        ]
      });
    } else {
      instance.setOption({ graphic: [{ id: 'biMapBackBtn', $action: 'remove' }] });
    }
  } catch (e) {
    instance.setOption({
      title: {
        text: '地图数据加载失败（需访问 geo.datav.aliyun.com）',
        left: 'center',
        top: 'center',
        textStyle: { color: '#909399', fontSize: 13 }
      }
    });
    onError?.(e);
  }
};
