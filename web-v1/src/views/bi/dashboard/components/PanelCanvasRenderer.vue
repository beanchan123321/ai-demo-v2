<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S3863 合并导入、S3358、S3776 拆取数函数、S9382 串行注明、S9423/S7924；S7924 不可用占位文字改 --ai-text-primary、底色改不透明 --ai-bg-subtle（对比度 >4.5:1）-->
<!--@AI-GEN:2026-11-17 [FIX] by [GLM] CHB Sonar S7773：parseInt 改 Number.parseInt-->
<!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 下钻面包屑链接蓝色改绿色，对齐全站主色-->
<!--AI-GEN:2026-10-22 [MOD] by [GLM] CHB-->
<!--AI-GEN:2026-10-12 [NEW] by [GLM] ZR-->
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
          <!--AI-GEN:2026-10-23 [MOD] by [Kimi] CHB（指标卡无系统表头，标题由 MetricCard 按设计图渲染在卡片内左上角）-->
          <div v-if="chart.type !== 'label'" class="chart-card-header" :style="chartHeaderStyle">
            <!--AI-GEN:2026-10-22 [MOD] by [GLM] ZR（标题样式消费 customAttr.titleStyle）-->
            <span :style="chartTitleTextStyle(chart)">{{ chart.title || chart.name }}</span>
            <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（下钻面包屑：仅 fit 模式且配置了下钻层级时显示）-->
            <span v-if="mode === 'fit' && (chart._drillPath || []).length" class="renderer-drill-crumb">
              <a @click="drillBack(chart, 0)">根层级</a>
              <template v-for="(dp, di) in chart._drillPath" :key="di">
                <span class="drill-sep">›</span>
                <a @click="drillBack(chart, di + 1)">{{ dp.label }}: {{ dp.value }}</a>
              </template>
            </span>
            <!--AI-GEN:2026-11-10 [NEW] by [GLM] ZR（联动过滤 chip：显示并支持一键恢复原口径）-->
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
            <!-- @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题44 渲染兜底）数据集不可用（模板数据集未绑定）灰色占位 -->
            <div v-if="chart._unavailable" class="renderer-unavailable">数据集不可用（模板数据集未绑定）</div>
            <div v-else-if="chart.type === 'table-normal' && chart._data" class="table-container">
              <!-- //@AI-GEN:2026-10-28 [FIX] by [GLM] ZR 明细表自适应面板：表格填满卡片容器（原 max-height=260 钉死高度、列宽溢出无适配） -->
              <!-- @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题26）改用 TableChart：支持列样式配置与行轮播 -->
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
            //@AI-GEN:2026-10-22 [MOD] by [GLM] ZR（rotation/boxStyle 消费）
            transform: `rotate(${comp._layout?.rotation || 0}deg)`,
            background: (comp.props?.boxStyle || {}).bgColor
              ? hexWithAlpha(comp.props.boxStyle.bgColor, ((comp.props?.boxStyle || {}).bgOpacity ?? 100) / 100)
              : comp.props?.boxStyle?.bgImage
                ? `url(${JSON.stringify(comp.props.boxStyle.bgImage)}) center/100% 100% no-repeat`
                : 'transparent',
            border: (comp.props?.boxStyle || {}).borderWidth
              ? `${comp.props.boxStyle.borderWidth}px ${comp.props.boxStyle.borderStyle || 'solid'} ${comp.props.boxStyle.borderColor || '#303133'}`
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
import { ElMessage } from 'element-plus';
import echarts from '@/utils/echarts';
import html2canvas from 'html2canvas';
import { getChartData } from '@/api/bi';
import { renderWordCloudChart, renderMapChart, disposeChartInstance } from '@/utils/biChartRenderers';
import ComponentBlock from './ComponentBlock.vue';
// @AI-GEN:2026-11-11 [FIX] by [GLM] ZR 修正 MetricCard 相对路径：本文件已位于 components/ 内，
// './components/MetricCard.vue'（另一并行改动引入）解析到不存在的 components/components/，回退同目录导入
import MetricCard from './MetricCard.vue'; //@AI-GEN:2026-10-23 [NEW] by [Kimi] CHB（指标卡 DOM 渲染）
// @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题26）列表组件统一渲染器：列样式 + 行轮播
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
} from '@/utils/biDashboardLayout'; // @AI-GEN:2026-11-18 [FIX] Sonar S3863 两处重复导入合并（Tab 容器工具原单独导入）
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
} from '../chartShared';

const props = defineProps({
  /** 大屏数据：需含 id/name/panelStyle/panelData/charts */
  panel: { type: Object, required: true },
  /** fit=按容器宽度缩放；offscreen=固定尺寸离屏渲染（用于截图） */
  mode: { type: String, default: 'fit' },
  /** 是否请求图表真实数据；false 时仅渲染空图表框架 */
  fetchData: { type: Boolean, default: true }
});

const emit = defineEmits(['rendered', 'load-error', 'drill-state-change']); //@AI-GEN:2026-10-22 [MOD] by [GLM] ZR

const router = useRouter(); //@AI-GEN:2026-11-10 [NEW] by [GLM] ZR（跳转大屏路由，嵌入场景跳编辑器路由）

const wrapElement = ref(null);
const canvasElement = ref(null);
const loading = ref(false);
const charts = ref([]);
const components = ref([]);
// @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器激活页签映射
const tabActiveMap = reactive({});
const isChartVisible = chart => chartVisibleInTab(chart, tabActiveMap);
const globalStyle = reactive({ width: 1920, height: 1080, backgroundColor: '#131e3a', theme: 'dark' });
const wrapWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1920);
const chartInstances = {};
const chartRefs = {};
let resizeObserver = null;
let widthGuardTimer = null; //@AI-GEN:2026-10-30 [NEW] by [GLM] ZR wrapWidth 周期兜底校验定时器

const setRef = (id, el) => {
  if (el) chartRefs[String(id)] = el;
};

// ── 列表组件（table-normal）列配置/轮播读取（问题26）──────────────────────
// 解析逻辑见 ../chartShared.js（与 ViewPanel 共用），此处仅做本地导出引用

// @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题44 前端）SQL 数据集 editor 参数透传：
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

const canvasBg = computed(() => (globalStyle.theme === 'dark' ? globalStyle.backgroundColor : '#f5f7fa'));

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

const chartHeaderStyle = computed(() => ({
  background: globalStyle.theme === 'dark' ? '#16243d' : '#fafafa',
  color: globalStyle.theme === 'dark' ? '#e0e0e0' : '#303133',
  borderBottomColor: globalStyle.theme === 'dark' ? '#2a3f5f' : '#ebeef5'
}));

const getCardStyle = (chart, index) => {
  if (!chart._layout) chart._layout = createDefaultChartLayout(index, globalStyle.width, globalStyle.height);
  // @AI-GEN:2026-11-12 [MOD] by [GLM] ZR Tab 容器：绝对布局换算 + 非激活页签隐藏 + 容器内透明
  const layout = chartAbsoluteLayout(chart, components.value, globalStyle.width, globalStyle.height);
  const inContainer = !!(chart._layout && chart._layout.containerId);
  // 嵌套三元提取为独立语句（Sonar S3358）
  const darkBg = globalStyle.theme === 'dark' ? '#1e2d4a' : '#fff';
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
  // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器激活页签初始化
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

//@AI-GEN:2026-11-10 [MOD] by [GLM] ZR（取数合并联动过滤并支持附加条件：联动刷新/清除、下钻均保持联动口径）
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
      // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题44 渲染兜底）SQL 数据集 editor 参数透传：customAttr.sqlParams → 请求体 params
      params: chartParamsOf(chart)
    },
    {
      // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题44 渲染兜底）静默请求：模板未绑定数据集的图表查询必失败，
      // 拦截器 toast 改由调用方在 catch 内区分——数据集不可用渲染占位不弹错，其余错误手动补 toast 维持原反馈
      silent: true
    }
  );
  chart._data = res.data;
};

//@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（hex 转 rgba + 图表标题样式消费，缺省回退主题）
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

//@AI-GEN:2026-11-10 [MOD] by [GLM] ZR（原 bindDrillEvent 扩展：联动/跳转/下钻统一绑定，语义与查看页一致）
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

/** 同屏联动刷新目标图表 / 跨面板联动写入待应用过滤 //@AI-GEN:2026-11-10 [NEW] by [GLM] ZR */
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
  if (crossApplied) ElMessage.success('已设置联动过滤，跳转后将自动应用');
};

/** 跳转：URL 占位符/传参新窗口打开；大屏跳编辑器路由（嵌入场景位于登录态布局内） //@AI-GEN:2026-11-10 [NEW] by [GLM] ZR */
const handleJumpClick = (params, jConfig, chartLinkages = []) => {
  performJump({
    params,
    jumpConfig: jConfig,
    chartLinkages,
    router,
    panelRoute: id => `/bi/dashboard/editor/${id}`
  });
};

/** 清除图表联动过滤（chip ✕）并按原口径重查 //@AI-GEN:2026-11-10 [NEW] by [GLM] ZR */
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
  //@AI-GEN:2026-10-23 [NEW] by [Kimi] CHB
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
  //@AI-GEN:2026-10-15 [MOD] by [GLM] ZR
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
    instance.setOption({ title: { text: '暂无数据', left: 'center', top: 'center', textStyle: { color: '#909399' } } });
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
      // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题32）地图样式：colorTheme/mapStyle 经 customAttr 透传（解析方式与本文件 chartTitleTextStyle 一致）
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
  bindChartEvents(chart); //@AI-GEN:2026-11-10 [MOD] by [GLM] ZR（联动/跳转/下钻统一绑定）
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

// @AI-GEN:2026-11-18 [FIX] Sonar S3776 onMounted 认知复杂度超限：逐图取数循环拆 fetchAllChartData（行为不变）
/**
 * 逐图拉取面板数据（自 onMounted 拆出）。
 * 刻意串行（Sonar S9382）：图表取数为重查询，逐图加载保护后端并让画布渐进出数；单图失败降级为灰色占位。
 */
const fetchAllChartData = async () => {
  for (const chart of charts.value) {
    if (chart.tableId && chart.xAxis) {
      // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题44 渲染兜底）模板未绑定数据集（customAttr.unbound）
      // 直接跳过取数渲染灰色占位，不发必然失败的请求也不弹错误 toast
      if (parseChartAttr(chart).unbound === true) {
        chart._data = null;
        chart._unavailable = true;
        continue;
      }
      try {
        await fetchChart(chart); // NOSONAR S9382 串行取数保护后端
      } catch (e) {
        // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题44 渲染兜底）数据集不存在（模板数据集未绑定）时
        // 面板内渲染灰色占位、不弹错误；其余错误保持原有 toast 反馈（请求已 silent，此处手动补）
        const errMsg = String(e?.response?.data?.message || e?.message || '');
        if (errMsg.includes('数据集不存在')) {
          chart._data = null;
          chart._unavailable = true;
        } else {
          console.error('[PanelCanvasRenderer] 图表数据加载失败:', chart.name, e);
          ElMessage.error(`${chart.title || chart.name || '图表'}：${errMsg || '数据加载失败'}`);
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
    // //@AI-GEN:2026-10-30 [FIX] by [GLM] ZR 数据拉取前先测一次容器宽：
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
    // //@AI-GEN:2026-10-30 [FIX] by [GLM] ZR 兜底双保险：RO 在个别宿主/时序下不触发时，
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
/* @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器内图表：透明卡片 + 隐藏系统表头 */
/* @AI-GEN:2026-11-18 [FIX] Sonar S9423：!important 改双类特异性提升（覆盖后文 .renderer-chart-card 阴影，覆盖关系不变） */
.renderer-chart-card.chart-in-container {
  border: none;
  box-shadow: none;
}
.chart-in-container .chart-card-header {
  display: none;
}
/* //@AI-GEN:2026-10-30 [FIX] by [GLM] ZR min-width:0 防溢出内容反向撑宽容器（缩放基准锁死） */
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
  border-radius: 8px;
  overflow: hidden;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.15);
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
  color: #909399;
}
/* //@AI-GEN:2026-11-10 [NEW] by [GLM] ZR（联动过滤 chip） */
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
/* @AI-GEN:2026-11-18 [FIX] Sonar S9423 豁免说明：EP el-table 以内联样式写入尺寸，必须 !important 才能强制表格铺满容器 */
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
  color: #909399;
  font-size: 16px;
}
/* @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题44 渲染兜底）数据集不可用灰色占位 */
/* @AI-GEN:2026-11-18 [FIX] Sonar S7924：占位文字改既有 --ai-text-primary、底色改不透明 --ai-bg-subtle（alpha 底色无法参与对比度计算），对比度 >4.5:1 */
.renderer-unavailable {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
  min-height: 60px;
  color: var(--ai-text-primary);
  font-size: 13px;
  background: var(--ai-bg-subtle);
  border: 1px dashed #c0c4cc;
  border-radius: 4px;
}
</style>
