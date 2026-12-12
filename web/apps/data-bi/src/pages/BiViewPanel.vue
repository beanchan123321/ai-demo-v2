<template>
  
  <div class="view-container" :style="canvasBgStyle" v-loading="pageLoading">
    <div class="view-header" v-if="panel">
      <h2 class="view-title" :style="{ color: biCanvasTheme(globalStyle.theme).headerText }">
        {{ panel.name }}
      </h2>
      <el-button
        @click="toggleFullscreen"
        size="small"
        type="info"
        :title="isFullscreen ? '退出全屏 (ESC)' : '全屏展示'"
      >
        <el-icon><FullScreen v-if="!isFullscreen" /><Expand v-else /></el-icon>
        {{ isFullscreen ? '退出全屏' : '全屏' }}
      </el-button>
    </div>
    <div ref="viewBodyElement" class="view-body" v-if="panel">
      <div class="view-canvas-viewport" :style="viewViewportStyle" v-if="charts.length > 0 || components.length > 0">
        <div class="view-canvas" :style="viewCanvasStyle">
          <div
            v-for="(chart, index) in charts"
            :key="chart.id"
            class="view-chart-card"
            :class="{ 'chart-in-container': !!(chart._layout && chart._layout.containerId) }"
            :style="getViewerCardStyle(chart, index)"
          >
            
            <div v-if="chart.type !== 'label'" class="chart-card-header" :style="chartHeaderStyle">
              <span>{{ chart.title || chart.name }}</span>
              <el-tag
                size="small"
                effect="plain"
                :type="isSemanticChart(chart) ? 'success' : 'info'"
                style="margin-left: 8px"
              >
                {{ isSemanticChart(chart) ? '语义层·免AI刷新' : '数据集·直连' }}
              </el-tag>
              
              <span v-if="(chart._linkageFilters || []).length" class="linkage-chips">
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
              
              <span v-if="(chart._drillPath || []).length" class="drill-crumb">
                <a @click="drillBack(chart, 0)">根层级</a>
                <template v-for="(dp, di) in chart._drillPath" :key="di">
                  <span class="drill-sep">›</span>
                  <a @click="drillBack(chart, di + 1)">{{ dp.label }}: {{ dp.value }}</a>
                </template>
              </span>
              <el-tooltip
                v-if="chart._data?.entityResolution?.applied"
                :content="formatEntityResolutionTip(chart._data.entityResolution)"
                placement="top"
              >
                <el-tag
                  size="small"
                  type="success"
                  effect="plain"
                  class="entity-merged-badge"
                  style="margin-left: auto"
                >
                  已合并口径
                </el-tag>
              </el-tooltip>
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
              <div v-if="chart.type === 'table-normal' && chart._data" class="table-container">
                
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
          <div
            v-for="(comp, index) in components"
            :key="comp.componentId || `view-comp-${index}`"
            class="view-chart-card view-component-card"
            :style="getComponentStyle(comp)"
          >
            <ComponentBlock
              :comp="comp"
              :panel-id="panel?.id"
              :tab-active-key="tabActiveMap[comp.componentId] || ''"
              @tab-change="
                k => {
                  tabActiveMap[comp.componentId] = k;
                }
              "
              @filter-value="
                e => {
                  e.comp._filterValue = e.value;
                }
              "
              @filter-change="e => applyComponentFilterChange(comp, e)"
            />
          </div>
        </div>
      </div>
      <AiEmptyState v-else description="该大屏暂无图表" />
    </div>
    <!-- 密码输入弹窗 -->
    <el-drawer
      v-model="showPwdDialog"
      title="请输入访问密码" size="min(92vw, 360px)"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      :show-close="false"
     class="ai-drawer">
      <el-input v-model="password" type="password" placeholder="输入密码" show-password @keyup.enter="loadByLink" />
      <template #footer>
        <el-button type="primary" @click="loadByLink">确认</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onBeforeUnmount, nextTick } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { notifySuccess, notifyError, notifyInfo } from '@web/shared/utils/notify';
import echarts from '@web/shared/src/utils/echarts';
import { BI_DEFAULT_CANVAS_SIZE, biCanvasTheme } from '@web/shared/src/components/dashboard/biCanvasTheme';
import {
  getLinkedChartData,
  getPublishedChartData,
  getPublishedPanel,
  viewPanelByLink,
  publishedChartDrill,
  linkedChartDrill,
  getLinkedPanelFilters,
  getFilterList
} from '@web/shared/src/api/bi';
import { takePendingLinkageFilters, chartHasDimField } from '@web/shared/src/utils/biLinkageFilter';
import { initFilterValues, buildFiltersForDataset, mergeChartCustomFilter } from '@web/shared/src/utils/panelFilterUtils';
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
import { renderWordCloudChart, renderMapChart, disposeChartInstance } from '@web/shared/src/utils/biChartRenderers';
import ComponentBlock from '@web/shared/src/components/dashboard/ComponentBlock.vue';
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';
import MetricCard from '@web/shared/src/components/dashboard/MetricCard.vue';
import TableChart from '@web/shared/src/components/dashboard/TableChart.vue';
import {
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
} from '@web/shared/src/components/dashboard/chartShared';

const route = useRoute();
const router = useRouter();
const linkId = computed(() => route.params.linkId);
const panel = ref(null);
const pageLoading = ref(false);
const charts = ref([]);
const components = ref([]);
const tabActiveMap = reactive({});
const isChartVisible = chart => chartVisibleInTab(chart, tabActiveMap);
const globalStyle = reactive({
  width: BI_DEFAULT_CANVAS_SIZE.width,
  height: BI_DEFAULT_CANVAS_SIZE.height,
  backgroundColor: biCanvasTheme('dark').canvasBg,
  backgroundImage: '',
  theme: 'dark'
});
const chartInstances = {};
const chartRefs = {};
const showPwdDialog = ref(false);
const password = ref('');
const isFullscreen = ref(false);
const viewBodyElement = ref(null);
const viewBodyWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1920);
let viewResizeObserver = null;

// 面板过滤组件定义 + 默认值表：加载后应用到媒体组件（_panelFilters）与图表（customFilter 合并参数）
const panelFilters = ref([]);
let filterValues = {};
const filtersForDataset = datasetId => buildFiltersForDataset(panelFilters.value, filterValues, datasetId);
const chartCustomFilter = chart => mergeChartCustomFilter(chart.customFilter, filtersForDataset(chart.tableId));

const loadViewFilters = async () => {
  try {
    const res = route.params.panelId
      ? await getFilterList(route.params.panelId)
      : await getLinkedPanelFilters(linkId.value, password.value);
    panelFilters.value = res.data || [];
    filterValues = initFilterValues(panelFilters.value);
  } catch (e) {
    console.error('[ViewPanel] 加载过滤组件失败', e);
  }
};

const setRef = (id, el) => {
  if (el) chartRefs[id] = el;
};

// ── 列表组件（table-normal）列配置/轮播读取（问题26）──────────────────────
// 解析逻辑见 @web/shared/src/components/dashboard/chartShared.js（与 PanelCanvasRenderer 共用）

const canvasBgStyle = computed(() => ({
  backgroundColor: globalStyle.theme === 'dark' ? globalStyle.backgroundColor : biCanvasTheme('light').canvasBg,
  backgroundImage: globalStyle.backgroundImage ? `url(${JSON.stringify(globalStyle.backgroundImage)})` : 'none',
  backgroundSize: '100% auto',
  backgroundPosition: 'center',
  backgroundRepeat: 'no-repeat',
  minHeight: '100vh'
}));
// 宽度自适应：容器宽于画布时等比放大铺满（超宽屏不留黑边），窄屏等比缩小
const viewScale = computed(() => Math.max(0.01, Math.max(1, viewBodyWidth.value) / Math.max(1, globalStyle.width)));
const viewViewportStyle = computed(() => ({
  width: `${globalStyle.width * viewScale.value}px`,
  height: `${globalStyle.height * viewScale.value}px`
}));
const viewCanvasStyle = computed(() => ({
  width: `${globalStyle.width}px`,
  height: `${globalStyle.height}px`,
  transform: `scale(${viewScale.value})`,
  backgroundColor: globalStyle.theme === 'dark' ? globalStyle.backgroundColor : biCanvasTheme('light').canvasBg,
  backgroundImage: globalStyle.backgroundImage ? `url(${JSON.stringify(globalStyle.backgroundImage)})` : 'none',
  backgroundSize: '100% auto',
  backgroundPosition: 'center',
  backgroundRepeat: 'no-repeat'
}));
const getViewerCardStyle = (chart, index) => {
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
const getComponentStyle = comp => ({
  left: `${Number(comp.layout?.x) || 0}px`,
  top: `${Number(comp.layout?.y) || 0}px`,
  width: `${Number(comp.layout?.width) || 320}px`,
  height: `${Number(comp.layout?.height) || 120}px`,
  background: 'transparent',
  boxShadow: 'none',
  zIndex: comp.type === 'tab' ? 0 : 1
});
const updateViewBodyWidth = () => {
  if (viewBodyElement.value) viewBodyWidth.value = viewBodyElement.value.clientWidth;
};
const chartHeaderStyle = computed(() => {
  const theme = biCanvasTheme(globalStyle.theme);
  return {
    background: theme.headerBg,
    color: theme.headerText,
    borderBottomColor: theme.headerBorder
  };
});

/** 恢复图表顺序/布局并适配画布高度（自 loadByLink 拆出） */
const restoreViewerCharts = (panelData, savedLayout) => {
  const remainingCharts = [...panelData.charts];
  const orderedCharts = [];
  for (const id of savedLayout.order) {
    const index = remainingCharts.findIndex(chart => String(chart.id) === id);
    if (index >= 0) orderedCharts.push(remainingCharts.splice(index, 1)[0]);
  }
  charts.value = [...orderedCharts, ...remainingCharts];
  const placedLayouts = [];
  charts.value.forEach((chart, index) => {
    const layout = savedLayout.layouts[String(chart.id)] || savedLayout.orderedLayouts?.[index];
    const layoutCanvasHeight = layout
      ? Math.max(globalStyle.height, (Number(layout.y) || 0) + (Number(layout.height) || 340))
      : globalStyle.height;
    const normalizedLayout = layout
      ? normalizeChartLayout(layout, globalStyle.width, layoutCanvasHeight)
      : createDefaultChartLayout(index, globalStyle.width, globalStyle.height);
    chart._layout = placeChartWithoutOverlap(normalizedLayout, placedLayouts);
    placedLayouts.push(chart._layout);
  });
  globalStyle.height = fitCanvasHeightToLayouts(
    [
      ...charts.value.map(chart => chart._layout),
      ...components.value.map(comp => ({
        y: Number(comp.layout?.y) || 0,
        height: Number(comp.layout?.height) || 120
      }))
    ],
    globalStyle.height
  );
};

/**
 * 首屏逐图取数：合并面板过滤/联动/组件过滤（自 loadByLink 拆出）。
 * 刻意串行（Sonar S9382）：图表取数为重查询，逐图加载保护后端并让画布渐进出数。
 */
const fetchChartsInitialData = async pendingLinkage => {
  await nextTick();
  let linkageMatched = false;
  for (const chart of charts.value) {
    if (chart.tableId && chart.xAxis) {
      try {
        const linkageHits = pendingLinkage
          .filter(pf => chartHasDimField(chart, pf.targetField))
          .map(pf => ({ field: pf.targetField, op: '=', value: pf.filterValue }));
        if (linkageHits.length > 0) {
          chart._linkageFilters = linkageHits;
          linkageMatched = true;
        }
        const filterParam = mergeChartCustomFilter(chart.customFilter, [
          ...filtersForDataset(chart.tableId),
          ...linkageHits,
          ...componentCondsFor(chart.tableId)
        ]);
        // 刻意串行（Sonar S9382）：逐图取数/渲染，避免并发重查询打爆后端
        const dataRes = route.params.panelId
          ? await getPublishedChartData(route.params.panelId, chart.id, filterParam) // NOSONAR S9382 串行取数
          : await getLinkedChartData(linkId.value, chart.id, password.value, filterParam); // NOSONAR S9382 串行取数
        chart._data = dataRes.data;
        await nextTick(); // NOSONAR S9382 渲染节流，随取数串行
        renderChart(chart);
      } catch {
        // 单图取数失败：保留上次渲染结果，由拦截器统一提示
      }
    }
  }
  if (pendingLinkage.length > 0 && !linkageMatched) {
    notifyInfo('联动过滤未命中本面板任何图表的维度字段');
  }
};

const loadByLink = async () => {
  pageLoading.value = true;
  try {
    const res = route.params.panelId
      ? await getPublishedPanel(route.params.panelId)
      : await viewPanelByLink(linkId.value, password.value);
    panel.value = res.data;
    showPwdDialog.value = false;

    if (res.data.panelStyle) {
      try {
        const s = JSON.parse(res.data.panelStyle);
        Object.assign(globalStyle, s);
      } catch {
        // 大屏样式不是合法 JSON：沿用默认样式
      }
    }

    await loadViewFilters();
    const pendingLinkage = takePendingLinkageFilters();
    const savedLayout = parsePanelLayout(res.data.panelData);
    components.value = (savedLayout.components || []).map(comp => ({
      ...comp,
      _panelFilters: comp.props?.datasetId ? filtersForDataset(comp.props.datasetId) : undefined,
      layout: comp.layout || { x: 24, y: 24, width: 320, height: 120 }
    }));
    Object.assign(tabActiveMap, buildTabActiveMap(components.value));
    if (res.data.charts) {
      restoreViewerCharts(res.data, savedLayout);
      await fetchChartsInitialData(pendingLinkage);
    }
  } catch (e) {
    if (!route.params.panelId && e?.response?.data?.message?.includes('密码')) {
      if (!showPwdDialog.value) {
        showPwdDialog.value = true;
      } else {
        notifyError('密码错误');
      }
    } else {
      notifyError('加载失败: ' + (e?.response?.data?.message || e.message));
    }
  } finally {
    pageLoading.value = false;
  }
};

const renderMediaChart = (chart, el) => {
  disposeChartInstance(chartInstances[chart.id]);
  delete chartInstances[chart.id];
  el.innerHTML = '';
  if (chart.type === 'wordcloud') {
    chartInstances[chart.id] = renderWordCloudChart(
      el,
      chart._data.fields || [],
      chart._data.rows || [],
      globalStyle.theme === 'dark'
    );
  } else {
    if (!chart._mapStack) chart._mapStack = [];
    const instance = echarts.init(el, globalStyle.theme === 'dark' ? 'dark' : undefined);
    chartInstances[chart.id] = instance;
    renderMapChart({
      echarts,
      instance,
      fields: chart._data.fields || [],
      rows: chart._data.rows || [],
      dark: globalStyle.theme === 'dark',
      stack: chart._mapStack,
      customAttr: (() => {
        try {
          return JSON.parse(chart.customAttr || '{}') || {};
        } catch {
          return {};
        }
      })(),
      onError: e => console.error('地图渲染失败:', e)
    });
  }
};

const formatEntityResolutionTip = info => {
  if (!info) return '';
  const parts = (info.fields || []).map(
    f => `${f.field}（${f.entityType}，${f.aliasCount} 个别名）`
  );
  const lines = [];
  if (parts.length) lines.push(`已合并字段：${parts.join('、')}`);
  if (Array.isArray(info.warnings) && info.warnings.length) {
    lines.push(`提示：${info.warnings.join('；')}`);
  }
  return lines.join(' | ') || '已按标准实体合并口径';
};

const renderChart = chart => {
  // 表格类型使用 HTML 表格渲染，不需要 ECharts
  if (chart.type === 'table-normal') return;

  // 指标卡改由 MetricCard 组件 DOM 渲染：仅需清理可能残留的 ECharts 实例
  if (chart.type === 'label') {
    if (chartInstances[chart.id]) {
      disposeChartInstance(chartInstances[chart.id]);
      delete chartInstances[chart.id];
    }
    return;
  }

  if (!chart._data || !chartRefs[chart.id]) return;
  const el = chartRefs[chart.id];
  if (el.clientWidth === 0 || el.clientHeight === 0) return;

  // 词云：G2Plot WordCloud（DataEase 同款方案）；地图：GeoJSON 下钻渲染
  if (chart.type === 'wordcloud' || chart.type === 'map') {
    renderMediaChart(chart, el);
    return;
  }

  if (chartInstances[chart.id]) chartInstances[chart.id].dispose();
  const instance = echarts.init(el, globalStyle.theme === 'dark' ? 'dark' : undefined);
  chartInstances[chart.id] = instance;

  const { fields, rows } = chart._data;
  if (!rows?.length) {
    instance.setOption({
      title: { text: '暂无数据', left: 'center', top: 'center', textStyle: { color: biCanvasTheme(globalStyle.theme).emptyText } }
    });
    return;
  }
  instance.setOption(buildChartOption(chart, fields, rows));
  bindChartEvents(chart);
};

const bindChartEvents = chart => {
  const inst = chartInstances[chart.id];
  if (!inst || chart.type === 'table-normal') return;
  bindSharedChartEvents(inst, chart, {
    onLinkage: handleLinkageClick,
    onJump: handleJumpClick,
    onDrill: handleDrillClick
  });
};

const componentCondsFor = datasetId =>
  components.value
    .filter(
      pc =>
        String(pc.props?.datasetId) === String(datasetId) &&
        Array.isArray(pc._canvasFilters) &&
        pc._canvasFilters.length > 0
    )
    .flatMap(pc => pc._canvasFilters.map(c => ({ field: c.field, op: c.op, value: c.value })));

const applyComponentFilterChange = (comp, evt) => {
  if (!evt || !evt.datasetId || !evt.fieldName) return;
  const value = Array.isArray(evt.value) ? evt.value.filter(v => v !== '') : evt.value;
  const empty = Array.isArray(value) ? value.length === 0 : value === '' || value == null;
  comp._canvasFilters = empty ? [] : [{ field: evt.fieldName, op: evt.operator, value }];
  charts.value
    .filter(c => String(c.tableId) === String(evt.datasetId))
    .forEach(c => {
      refetchChart(c).catch(e => console.error('[ViewPanel] component filter refresh failed', e));
    });
};

const refetchChart = async (chart, extraFilters = []) => {
  const base = chartCustomFilter(chart);
  let merged;
  try {
    merged = base ? JSON.parse(base) : [];
  } catch {
    // 自定义过滤不是合法 JSON：按无过滤处理
    merged = [];
  }
  const linkageFilters = Array.isArray(chart._linkageFilters) ? chart._linkageFilters : [];
  const all = [...merged, ...linkageFilters, ...componentCondsFor(chart.tableId), ...extraFilters];
  const filterParam = all.length > 0 ? JSON.stringify(all) : undefined;
  const res = route.params.panelId
    ? await getPublishedChartData(route.params.panelId, chart.id, filterParam)
    : await getLinkedChartData(linkId.value, chart.id, password.value, filterParam);
  chart._data = res.data;
  await nextTick();
  renderChart(chart);
};

const handleLinkageClick = async (sourceChart, params, linkages) => {
  const crossApplied = await applyLinkageClick({
    params,
    linkages,
    charts: charts.value,
    refetchTarget: refetchChart,
    logTag: '[ViewPanel]'
  });
  if (crossApplied) notifySuccess('已设置联动过滤，跳转后将自动应用');
};

const handleJumpClick = (params, jConfig, chartLinkages = []) => {
  performJump({
    params,
    jumpConfig: jConfig,
    chartLinkages,
    router,
    panelRoute: id => `/bi/published/${id}`
  });
};

const clearLinkageFilter = (chart, index) => {
  if (!Array.isArray(chart._linkageFilters)) return;
  chart._linkageFilters.splice(index, 1);
  refetchChart(chart).catch(e => console.error('[ViewPanel] linkage clear failed', e));
};

const isSemanticChart = (chart) => {
  if (!chart?.advancedConfig) return false;
  try {
    const cfg = typeof chart.advancedConfig === 'string'
      ? JSON.parse(chart.advancedConfig)
      : chart.advancedConfig;
    return cfg?.queryMode === 'SEMANTIC_MQL';
  } catch {
    return false;
  }
};

const handleDrillClick = async (chart, params) => {
  const step = advanceDrill(chart, params, () => notifyInfo('已到达最深层级'));
  if (!step) return;
  await queryDrillLevel(chart, step.drills);
};

const queryDrillLevel = async (chart, drills) => {
  // 下钻请求合并面板过滤，保持面板口径
  const { dim, filters } = buildDrillQuery(chart, drills, filtersForDataset(chart.tableId));
  try {
    const drillRequest = {
      xAxis: JSON.stringify([dim]),
      customFilter: JSON.stringify(filters),
      resultCount: chart.resultCount || 1000
    };
    const res = route.params.panelId
      ? await publishedChartDrill(route.params.panelId, chart.id, drillRequest)
      : await linkedChartDrill(linkId.value, chart.id, drillRequest, password.value);
    chart._data = res.data;
    await nextTick();
    renderChart(chart);
  } catch (e) {
    console.error('[ViewPanel] drill failed', e);
    notifyError('下钻查询失败');
  }
};

const drillBack = async (chart, level) => {
  if (!chart._drillPath) return;
  chart._drillPath = chart._drillPath.slice(0, level);
  if (level === 0) {
    // 回根层级：恢复图表原始查询
    try {
      await refetchChart(chart);
    } catch (e) {
      console.error(e);
    }
    return;
  }
  await queryDrillLevel(chart, getDrillConfig(chart));
};

const toggleFullscreen = async () => {
  try {
    if (!document.fullscreenElement) {
      await document.documentElement.requestFullscreen();
    } else {
      await document.exitFullscreen();
    }
  } catch (err) {
    console.error('Fullscreen error:', err);
    notifyError('全屏模式不支持或已被拒绝');
  }
};

const handleFullscreenChange = () => {
  isFullscreen.value = !!document.fullscreenElement;
  nextTick(() => Object.values(chartInstances).forEach(i => i.resize()));
};

const handleResize = () => Object.values(chartInstances).forEach(i => i.resize());

onMounted(async () => {
  // SEC-024/N8（渗透用例 366/383/416）：密码不再从 URL query 读取——带密码的链接若把 pwd 拼进
  // 地址会落入浏览器历史/访问日志，现已统一改为页面内输入 + 请求体（POST data）传递。
  await loadByLink();
  await nextTick();
  updateViewBodyWidth();
  if (viewBodyElement.value) {
    viewResizeObserver = new ResizeObserver(updateViewBodyWidth);
    viewResizeObserver.observe(viewBodyElement.value);
  }
  window.addEventListener('resize', handleResize);
  document.addEventListener('fullscreenchange', handleFullscreenChange);
});

onBeforeUnmount(() => {
  viewResizeObserver?.disconnect();
  window.removeEventListener('resize', handleResize);
  document.removeEventListener('fullscreenchange', handleFullscreenChange);
  // 词云(G2Plot destroy)与 echarts(dispose) 混存，按实例类型销毁
  Object.values(chartInstances).forEach(i => disposeChartInstance(i));
});
</script>

<style scoped>

.view-chart-card.chart-in-container {
  border: none;
  box-shadow: none;
}
.chart-in-container .chart-card-header {
  display: none;
}
.view-container {
  padding: 16px 0;
}
.view-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
  padding: 0 16px;
}
.view-title {
  font-size: 20px;
  font-weight: 600;
  margin: 0;
}
.view-body {
  width: 100%;
  overflow: auto;
}
.view-canvas-viewport {
  position: relative;
  margin: 0 auto;
}
.view-canvas {
  position: absolute;
  left: 0;
  top: 0;
  transform-origin: top left;
  overflow: hidden;
}
.view-chart-card {
  position: absolute;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  border-radius: 8px;
  overflow: hidden;
  box-shadow: var(--ai-shadow-pop-sm);
}
.view-component-card {
  background: transparent;
  box-shadow: none;
  border-radius: 0;
}

.drill-crumb {
  margin-left: auto;
  font-size: 12px;
  font-weight: 400;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  overflow: hidden;
  white-space: nowrap;
}
.drill-crumb a {
  color: var(--ai-color-primary);
  cursor: pointer;
  text-decoration: none;
}
.drill-sep {
  color: var(--ai-text-secondary);
}

.linkage-chips {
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
</style>
