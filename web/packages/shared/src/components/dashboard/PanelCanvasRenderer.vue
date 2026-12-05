<template>
  <div :class="['renderer-wrap', mode === 'offscreen' ? 'renderer-offscreen' : 'renderer-fit']" ref="wrapElement">
    <div class="renderer-viewport" :style="viewportStyle">
      <div class="renderer-canvas" ref="canvasElement" :style="canvasStyle" :data-snapshot-canvas="true">
        <div
          v-for="(chart, index) in charts"
          :key="String(chart.id)"
          class="renderer-chart-card"
          :class="{ 'chart-in-container': !!(chart._layout && chart._layout.containerId) }"
          :style="getCardStyle(chart, index)"
        >
          
          <div v-if="chart.type !== 'label'" class="chart-card-header" :style="chartHeaderStyle">
            
            <span :style="chartTitleTextStyle(chart)">{{ chart.title || chart.name }}</span>
            
            <span v-if="mode === 'fit' && (chart._drillPath || []).length" class="renderer-drill-crumb">
              <a @click="drillBack(chart, 0)">根层级</a>
              <template v-for="(dp, di) in chart._drillPath" :key="di">
                <span class="drill-sep">›</span>
                <a @click="drillBack(chart, di + 1)">{{ dp.label }}: {{ dp.value }}</a>
              </template>
            </span>
            
            <span v-if="mode === 'fit' && (chart._linkageFilters || []).length" class="renderer-linkage-chips">
              <el-tag
                v-for="(lf, li) in chart._linkageFilters"
                :key="li"
                size="small"
                type="warning"
                closable
                @close="clearLinkageFilter(chart, li)"
                >联动: {{ lf.field }}={{ lf.value }}</el-tag
              >
            </span>
          </div>
          <div v-if="chart.type === 'label'" class="chart-card-body">
            <MetricCard v-if="chart._data" :chart="chart" :theme="globalStyle.theme" />
          </div>
          <div
            v-else
            class="chart-card-body"
            :class="{ 'table-body': chart.type === 'table-normal' }"
            :ref="el => setRef(chart.id, el)"
          >
            
            <div v-if="chart._unavailable" class="renderer-unavailable">数据集不可用（模板数据集未绑定）</div>
            <div v-else-if="chart.type === 'table-normal' && chart._data" class="table-container">
              
              
              <TableChart
                :fields="chart._data.fields"
                :rows="chart._data.rows"
                :columns-config="getChartTableColumns(chart)"
                :carousel="getChartTableCarousel(chart)"
                :palette="getChartTablePalette(chart)"
              />
            </div>
          </div>
        </div>
        <!-- 画布组件（文字/图片/按钮/终端组件/MCU组件） -->
        <div
          v-for="comp in components"
          :key="comp.componentId"
          class="renderer-chart-card component-card"
          :style="{
            left: (comp._layout?.x ?? 24) + 'px',
            top: (comp._layout?.y ?? 24) + 'px',
            width: (comp._layout?.width ?? 320) + 'px',
            height: (comp._layout?.height ?? 120) + 'px',
            transform: `rotate(${comp._layout?.rotation || 0}deg)`,
            background: (comp.props?.boxStyle || {}).bgColor
              ? hexWithAlpha(comp.props.boxStyle.bgColor, ((comp.props?.boxStyle || {}).bgOpacity ?? 100) / 100)
              : comp.props?.boxStyle?.bgImage
                ? `url(${JSON.stringify(comp.props.boxStyle.bgImage)}) center/100% 100% no-repeat`
                : 'transparent',
            border: (comp.props?.boxStyle || {}).borderWidth
              ? `${comp.props.boxStyle.borderWidth}px ${comp.props.boxStyle.borderStyle || 'solid'} ${comp.props.boxStyle.borderColor || BI_DEFAULT_BORDER_COLOR}`
              : 'none',
            borderRadius: ((comp.props?.boxStyle || {}).radius || 0) + 'px',
            boxShadow: 'none',
            zIndex: comp.type === 'tab' ? 0 : 1
          }"
        >
          <component-block
            :comp="comp"
            :panel-id="panel.id"
            :tab-active-key="tabActiveMap[comp.componentId] || ''"
            @tab-change="
              k => {
                tabActiveMap[comp.componentId] = k;
              }
            "
          />
        </div>
        <div v-if="charts.length === 0 && components.length === 0 && mode === 'fit'" class="renderer-empty-hint">
          该大屏暂无图表
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * 大屏画布渲染组件 —— 供首页驾驶舱展示与大屏详情"更新快照"复用。
 *
 * - mode='fit':       画布按容器宽度等比缩放（首页驾驶舱全屏展示）
 * - mode='offscreen': 固定尺寸移出视口渲染，配合 captureSnapshot() 截图（更新快照）
 *
 * 图表渲染与已发布查看页（ViewPanel.vue）保持同一套视觉与取数逻辑：
 * 通过 POST /bi/chart/data 取数，草稿与已发布大屏均可用。
 */
import { ref, reactive, computed, onMounted, onBeforeUnmount, nextTick } from 'vue';
import { useRouter } from 'vue-router';
import { notifySuccess, notifyError } from '@web/shared/utils/notify';
import echarts from '@web/shared/src/utils/echarts';
import html2canvas from 'html2canvas';
import { getChartData } from '@web/shared/src/api/bi';
import { renderWordCloudChart, renderMapChart, disposeChartInstance } from '@web/shared/src/utils/biChartRenderers';
import ComponentBlock from './ComponentBlock.vue';
// './components/MetricCard.vue'（另一并行改动引入）解析到不存在的 components/components/，回退同目录导入
import MetricCard from './MetricCard.vue';
import TableChart from './TableChart.vue';
import {
  createDefaultChartLayout,
  fitCanvasHeightToLayouts,
  normalizeChartLayout,
  parsePanelLayout,
  placeChartWithoutOverlap,
  chartAbsoluteLayout,
  chartVisibleInTab,
  buildTabActiveMap
} from '@web/shared/src/utils/biDashboardLayout';
import {
  parseChartAttr,
  getChartTableColumns,
  getChartTableCarousel,
  getChartTablePalette,
  getDrillConfig,
  bindChartEvents as bindSharedChartEvents,
  performJump,
  applyLinkageClick,
  advanceDrill,
  buildDrillQuery,
  buildChartOption
} from './chartShared';
import { BI_CANVAS_THEMES, BI_DEFAULT_BORDER_COLOR, BI_DEFAULT_THEME, biCanvasTheme } from './biCanvasTheme';

const props = defineProps({
  /** 大屏数据：需含 id/name/panelStyle/panelData/charts */
  panel: { type: Object, required: true },
  /** fit=按容器宽度缩放；offscreen=固定尺寸离屏渲染（用于截图） */
  mode: { type: String, default: 'fit' },
  /** 是否请求图表真实数据；false 时仅渲染空图表框架 */
  fetchData: { type: Boolean, default: true }
});

const emit = defineEmits(['rendered', 'load-error', 'drill-state-change']);

const router = useRouter();

const wrapElement = ref(null);
const canvasElement = ref(null);
const loading = ref(false);
const charts = ref([]);
const components = ref([]);
const tabActiveMap = reactive({});
const isChartVisible = chart => chartVisibleInTab(chart, tabActiveMap);
const globalStyle = reactive({
  width: 1920,
  height: 1080,
  backgroundColor: BI_CANVAS_THEMES[BI_DEFAULT_THEME].canvasBg,
  theme: BI_DEFAULT_THEME
});
const wrapWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1920);
const chartInstances = {};
const chartRefs = {};
let resizeObserver = null;
let widthGuardTimer = null;

const setRef = (id, el) => {
  if (el) chartRefs[String(id)] = el;
};

// ── 列表组件（table-normal）列配置/轮播读取（问题26）──────────────────────
// 解析逻辑见 ./chartShared.js（与 ViewPanel 共用），此处仅做本地导出引用

// 图表 customAttr.sqlParams（[{name,value}]）→ 请求体 params 对象；未配置/全空返回 undefined 不传该键
const chartParamsOf = chart => {
  const arr = parseChartAttr(chart).sqlParams;
  if (!Array.isArray(arr) || !arr.length) return undefined;
  const obj = {};
  arr.forEach(p => {
    if (p && p.name && p.value !== '' && p.value != null) obj[p.name] = p.value;
  });
  return Object.keys(obj).length ? obj : undefined;
};

const canvasBg = computed(() =>
  globalStyle.theme === 'dark' ? globalStyle.backgroundColor : BI_CANVAS_THEMES.light.canvasBg
);

const scale = computed(() => {
  if (props.mode === 'offscreen') return 1;
  // fit 模式宽度自适应：容器宽于画布时等比放大铺满（超宽屏不留黑边），窄屏等比缩小
  return Math.max(0.01, Math.max(1, wrapWidth.value) / Math.max(1, globalStyle.width));
});

const viewportStyle = computed(() => ({
  width: `${globalStyle.width * scale.value}px`,
  height: `${globalStyle.height * scale.value}px`
}));

const canvasStyle = computed(() => ({
  width: `${globalStyle.width}px`,
  height: `${globalStyle.height}px`,
  transform: `scale(${scale.value})`,
  backgroundColor: canvasBg.value
}));

const chartHeaderStyle = computed(() => {
  const theme = biCanvasTheme(globalStyle.theme);
  return {
    background: theme.headerBg,
    color: theme.headerText,
    borderBottomColor: theme.headerBorder
  };
});

const getCardStyle = (chart, index) => {
  if (!chart._layout) chart._layout = createDefaultChartLayout(index, globalStyle.width, globalStyle.height);
  const layout = chartAbsoluteLayout(chart, components.value, globalStyle.width, globalStyle.height);
  const inContainer = !!(chart._layout && chart._layout.containerId);
  // 嵌套三元提取为独立语句（Sonar S3358）
  const darkBg = biCanvasTheme(globalStyle.theme).cardBg;
  return {
    left: `${layout.x}px`,
    top: `${layout.y}px`,
    width: `${layout.width}px`,
    height: `${layout.height}px`,
    background: inContainer ? 'transparent' : darkBg,
    zIndex: inContainer ? 2 : 1,
    display: isChartVisible(chart) ? '' : 'none'
  };
};

const updateWrapWidth = () => {
  if (wrapElement.value) wrapWidth.value = wrapElement.value.clientWidth;
};

/** 解析大屏样式与布局，按 panelData 顺序还原图表卡片与画布组件 */
const prepareLayout = () => {
  const panel = props.panel || {};
  if (panel.panelStyle) {
    try {
      Object.assign(globalStyle, JSON.parse(panel.panelStyle));
    } catch {
      /* 保持默认样式 */
    }
  }
  const savedLayout = parsePanelLayout(panel.panelData);
  // 画布组件（文字/图片/按钮）
  components.value = (savedLayout.components || []).map(comp => ({
    ...comp,
    _layout: comp.layout || { x: 24, y: 24, width: 320, height: 120 }
  }));
  Object.assign(tabActiveMap, buildTabActiveMap(components.value));
  const source = Array.isArray(panel.charts) ? [...panel.charts] : [];
  const ordered = [];
  for (const id of savedLayout.order) {
    const index = source.findIndex(chart => String(chart.id) === String(id));
    if (index >= 0) ordered.push(source.splice(index, 1)[0]);
  }
  charts.value = [...ordered, ...source];
  const placed = components.value.map(comp => ({
    x: Number(comp._layout?.x) || 0,
    y: Number(comp._layout?.y) || 0,
    width: Number(comp._layout?.width) || 320,
    height: Number(comp._layout?.height) || 120
  }));
  charts.value.forEach((chart, index) => {
    const layout = savedLayout.layouts[String(chart.id)] || savedLayout.orderedLayouts?.[index];
    const layoutCanvasHeight = layout
      ? Math.max(globalStyle.height, (Number(layout.y) || 0) + (Number(layout.height) || 340))
      : globalStyle.height;
    const normalized = layout
      ? normalizeChartLayout(layout, globalStyle.width, layoutCanvasHeight)
      : createDefaultChartLayout(index, globalStyle.width, globalStyle.height);
    chart._layout = placeChartWithoutOverlap(normalized, placed);
    placed.push(chart._layout);
  });
  globalStyle.height = fitCanvasHeightToLayouts(
    [
      ...charts.value.map(chart => chart._layout),
      ...components.value.map(comp => ({
        y: Number(comp._layout?.y) || 0,
        height: Number(comp._layout?.height) || 120
      }))
    ],
    globalStyle.height
  );
};

const fetchChart = async (chart, extraFilters = []) => {
  let baseFilter = [];
  if (chart.customFilter) {
    try {
      const parsed = JSON.parse(chart.customFilter);
      baseFilter = Array.isArray(parsed) ? parsed : [];
    } catch {
      baseFilter = [];
    }
  }
  const linkageFilters = Array.isArray(chart._linkageFilters) ? chart._linkageFilters : [];
  const all = [...baseFilter, ...linkageFilters, ...extraFilters];
  const res = await getChartData(
    {
      panelId: props.panel.id,
      chartId: chart.id,
      datasetId: chart.tableId,
      type: chart.type,
      xAxis: chart.xAxis || '[]',
      yAxis: chart.yAxis || '[]',
      customFilter: all.length > 0 ? JSON.stringify(all) : undefined,
      resultCount: chart.resultCount || 1000,
      params: chartParamsOf(chart)
    },
    {
      // 拦截器 toast 改由调用方在 catch 内区分——数据集不可用渲染占位不弹错，其余错误手动补 toast 维持原反馈
      silent: true
    }
  );
  chart._data = res.data;
};

const hexWithAlpha = (hex, alpha) => {
  const m = /^#?([0-9a-f]{6})$/i.exec(String(hex || '').trim());
  if (!m) return hex;
  const r = Number.parseInt(m[1].slice(0, 2), 16),
    g = Number.parseInt(m[1].slice(2, 4), 16),
    b = Number.parseInt(m[1].slice(4, 6), 16);
  return `rgba(${r},${g},${b},${alpha})`;
};
const chartTitleTextStyle = chart => {
  const ts =
    (() => {
      try {
        return (JSON.parse(chart.customAttr || '{}') || {}).titleStyle;
      } catch {
        return null;
      }
    })() || {};
  return {
    fontSize: ts.fontSize ? ts.fontSize + 'px' : undefined,
    color: ts.color || undefined,
    fontWeight: ts.bold ? 'bold' : undefined
  };
};

const bindChartEvents = chart => {
  const inst = chartInstances[chart.id];
  if (!inst || props.mode !== 'fit') return;
  // 地图已有行政区下钻、词云为 G2Plot 实例、表格为 DOM 渲染，均不叠加配置交互
  if (chart.type === 'map' || chart.type === 'wordcloud' || chart.type === 'table-normal') return;
  bindSharedChartEvents(inst, chart, {
    onLinkage: handleLinkageClick,
    onJump: handleJumpClick,
    onDrill: handleDrillClick
  });
};

const handleLinkageClick = async (sourceChart, params, linkages) => {
  const crossApplied = await applyLinkageClick({
    params,
    linkages,
    charts: charts.value,
    refetchTarget: async targetChart => {
      await fetchChart(targetChart);
      await nextTick();
      renderChart(targetChart);
    },
    logTag: '[PanelCanvasRenderer]'
  });
  if (crossApplied) notifySuccess('已设置联动过滤，跳转后将自动应用');
};

const handleJumpClick = (params, jConfig, chartLinkages = []) => {
  performJump({
    params,
    jumpConfig: jConfig,
    chartLinkages,
    router,
    panelRoute: id => `/bi/dashboard/editor/${id}`
  });
};

const clearLinkageFilter = (chart, index) => {
  if (!Array.isArray(chart._linkageFilters)) return;
  chart._linkageFilters.splice(index, 1);
  fetchChart(chart)
    .then(() => {
      nextTick(() => renderChart(chart));
    })
    .catch(e => console.error('[PanelCanvasRenderer] linkage clear failed', e));
};

const handleDrillClick = async (chart, params) => {
  const step = advanceDrill(chart, params, () => {
    emit('drill-state-change', { chartId: chart.id, level: (chart._drillPath || []).length, atMax: true });
  });
  if (!step) return;
  emit('drill-state-change', { chartId: chart.id, level: step.path.length, atMax: false });
  await queryDrillLevel(chart, step.drills);
};

const queryDrillLevel = async (chart, drills) => {
  const { dim, filters } = buildDrillQuery(chart, drills);
  try {
    const res = await getChartData({
      panelId: props.panel.id,
      chartId: chart.id,
      datasetId: chart.tableId,
      type: chart.type,
      xAxis: JSON.stringify([dim]),
      yAxis: chart.yAxis || '[]',
      customFilter: JSON.stringify(filters),
      resultCount: chart.resultCount || 1000
    });
    chart._data = res.data;
    await nextTick();
    renderChart(chart);
  } catch (e) {
    console.error('[PanelCanvasRenderer] drill failed', e);
  }
};

const drillBack = (chart, level) => {
  if (!chart._drillPath) return;
  chart._drillPath = chart._drillPath.slice(0, level);
  emit('drill-state-change', { chartId: chart.id, level, atMax: false });
  queryDrillLevel(chart, getDrillConfig(chart));
};

const renderChart = chart => {
  if (chart.type === 'table-normal') return;

  // 指标卡改由 MetricCard 组件 DOM 渲染：仅需清理可能残留的 ECharts 实例
  if (chart.type === 'label') {
    if (chartInstances[chart.id]) {
      disposeChartInstance(chartInstances[chart.id]);
      delete chartInstances[chart.id];
    }
    return;
  }

  if (!chart._data || !chartRefs[String(chart.id)]) return;
  const el = chartRefs[String(chart.id)];
  if (el.clientWidth === 0 || el.clientHeight === 0) return;

  // 词云：G2Plot WordCloud（DataEase 同款方案），实例与 echarts 混存需按类型销毁
  if (chart.type === 'wordcloud') {
    disposeChartInstance(chartInstances[chart.id]);
    delete chartInstances[chart.id];
    el.innerHTML = '';
    chartInstances[chart.id] = renderWordCloudChart(
      el,
      chart._data.fields || [],
      chart._data.rows || [],
      globalStyle.theme === 'dark'
    );
    return;
  }

  disposeChartInstance(chartInstances[chart.id]);
  delete chartInstances[chart.id];
  const instance = echarts.init(el, globalStyle.theme === 'dark' ? 'dark' : undefined);
  chartInstances[chart.id] = instance;
  const { fields, rows } = chart._data;
  if (!rows?.length) {
    instance.setOption({
      title: {
        text: '暂无数据',
        left: 'center',
        top: 'center',
        textStyle: { color: biCanvasTheme(globalStyle.theme).emptyText }
      }
    });
    return;
  }

  // 地图：GeoJSON 按需加载 + 点击下钻（下钻栈保存在图表对象上）
  if (chart.type === 'map') {
    if (!chart._mapStack) chart._mapStack = [];
    renderMapChart({
      echarts,
      instance,
      fields: fields || [],
      rows: rows || [],
      dark: globalStyle.theme === 'dark',
      stack: chart._mapStack,
      customAttr: (() => {
        try {
          return JSON.parse(chart.customAttr || '{}') || {};
        } catch {
          return {};
        }
      })()
    });
    return;
  }

  instance.setOption(buildChartOption(chart, fields, rows));
  bindChartEvents(chart);
};

/**
 * 截取当前画布为快照（jpeg dataURL），参数与设计器保存时的 createPanelSnapshot 一致。
 */
const captureSnapshot = async () => {
  if (!canvasElement.value) return null;
  const scaleRatio = Math.min(0.5, 480 / globalStyle.width, 320 / globalStyle.height);
  const canvas = await html2canvas(canvasElement.value, {
    scale: scaleRatio,
    useCORS: true,
    backgroundColor: canvasBg.value,
    onclone: clonedDoc => {
      const cloned = clonedDoc.querySelector('[data-snapshot-canvas]');
      if (cloned) {
        cloned.style.transform = 'none';
        cloned.style.boxShadow = 'none';
        cloned.style.borderRadius = '0';
      }
    }
  });
  return canvas.toDataURL('image/jpeg', 0.72);
};

defineExpose({ captureSnapshot });

/**
 * 逐图拉取面板数据（自 onMounted 拆出）。
 * 刻意串行（Sonar S9382）：图表取数为重查询，逐图加载保护后端并让画布渐进出数；单图失败降级为灰色占位。
 */
const fetchAllChartData = async () => {
  for (const chart of charts.value) {
    if (chart.tableId && chart.xAxis) {
      // 直接跳过取数渲染灰色占位，不发必然失败的请求也不弹错误 toast
      if (parseChartAttr(chart).unbound === true) {
        chart._data = null;
        chart._unavailable = true;
        continue;
      }
      try {
        await fetchChart(chart); // NOSONAR S9382 串行取数保护后端
      } catch (e) {
        // 面板内渲染灰色占位、不弹错误；其余错误保持原有 toast 反馈（请求已 silent，此处手动补）
        const errMsg = String(e?.response?.data?.message || e?.message || '');
        if (errMsg.includes('数据集不存在')) {
          chart._data = null;
          chart._unavailable = true;
        } else {
          console.error('[PanelCanvasRenderer] 图表数据加载失败:', chart.name, e);
          notifyError(`${chart.title || chart.name || '图表'}：${errMsg || '数据加载失败'}`);
        }
      }
    }
  }
};

onMounted(async () => {
  try {
    loading.value = true;
    prepareLayout();
    await nextTick();
    //
    // 初始 wrapWidth=window.innerWidth（未扣侧栏/边距），偶发按偏大宽度缩放导致右侧裁切
    updateWrapWidth();
    if (props.fetchData) {
      await fetchAllChartData();
    }
    await nextTick();
    charts.value.forEach(renderChart);
  } catch (e) {
    console.error('[PanelCanvasRenderer] 渲染失败:', e);
    emit('load-error', e);
  } finally {
    loading.value = false;
  }
  // 数据加载与图表渲染全部完成后通知父组件（截图需在 rendered 之后进行）
  await nextTick();
  emit('rendered', charts.value);
  await nextTick();
  updateWrapWidth();
  if (props.mode === 'fit' && wrapElement.value) {
    resizeObserver = new ResizeObserver(() => {
      updateWrapWidth();
      Object.values(chartInstances).forEach(instance => instance.resize());
    });
    resizeObserver.observe(wrapElement.value);
    //
    // window resize 监听 + 周期校验仍能纠正 wrapWidth，避免缩放基准锁死、右侧裁切
    window.addEventListener('resize', updateWrapWidth);
    widthGuardTimer = window.setInterval(() => {
      if (wrapElement.value && wrapElement.value.clientWidth !== wrapWidth.value) {
        updateWrapWidth();
        Object.values(chartInstances).forEach(instance => instance.resize());
      }
    }, 2000);
  }
});

onBeforeUnmount(() => {
  resizeObserver?.disconnect();
  window.removeEventListener('resize', updateWrapWidth);
  if (widthGuardTimer) {
    window.clearInterval(widthGuardTimer);
    widthGuardTimer = null;
  }
  // 词云(G2Plot destroy)与 echarts(dispose) 混存，按实例类型销毁
  Object.values(chartInstances).forEach(instance => disposeChartInstance(instance));
});
</script>

<style scoped>

.renderer-chart-card.chart-in-container {
  border: none;
  box-shadow: none;
}
.chart-in-container .chart-card-header {
  display: none;
}

.renderer-wrap {
  width: 100%;
  min-width: 0;
}
.renderer-offscreen {
  position: fixed;
  left: -99999px;
  top: 0;
  width: 1920px;
  z-index: -1;
  pointer-events: none;
}
.renderer-viewport {
  position: relative;
  margin: 0 auto;
}
.renderer-canvas {
  position: absolute;
  left: 0;
  top: 0;
  transform-origin: top left;
  overflow: hidden;
}
.renderer-chart-card {
  position: absolute;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  border-radius: var(--ai-radius-md);
  overflow: hidden;
  box-shadow: var(--ai-shadow-pop-sm);
}
.renderer-drill-crumb {
  margin-left: auto;
  font-size: 12px;
  font-weight: 400;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  overflow: hidden;
  white-space: nowrap;
}
.renderer-drill-crumb a {
  color: var(--ai-color-primary);
  cursor: pointer;
  text-decoration: none;
}
.drill-sep {
  color: var(--ai-text-secondary);
}

.renderer-linkage-chips {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.chart-card-header {
  box-sizing: border-box;
  min-height: 38px;
  padding: 8px 12px;
  border-bottom: 1px solid;
  font-size: 14px;
  font-weight: 500;
}
.chart-card-body {
  flex: 1;
  min-height: 0;
  height: auto;
  overflow: hidden;
}
.chart-card-body.table-body {
  flex: 1;
  min-height: 0;
  padding: 8px;
}
.table-container {
  width: 100%;
  height: 100%;
  overflow: auto;
}

.renderer-table {
  width: 100% !important; /* NOSONAR S9423 EP 组件以内联样式写入该属性，类选择器仅 !important 可覆盖（见上方豁免说明） */
  height: 100% !important; /* NOSONAR S9423 EP 组件以内联样式写入该属性，类选择器仅 !important 可覆盖（见上方豁免说明） */
}
.renderer-table .el-table__inner-wrapper {
  height: 100%;
}
.renderer-empty-hint {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
  color: var(--ai-text-secondary);
  font-size: var(--ai-font-size-lg);
}

.renderer-unavailable {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
  min-height: 60px;
  color: var(--ai-text-primary);
  font-size: 13px;
  background: var(--ai-bg-subtle);
  border: 1px dashed var(--ai-border-strong);
  border-radius: 4px;
}
</style>
