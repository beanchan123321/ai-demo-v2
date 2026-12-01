<template>
  <div class="kb-insights-page tm-page">
    <!-- 顶部筛选条 -->
    <el-card
      shadow="never"
      class="toolbar-card tm-card ai-card-tech"
    >
      <div class="insights-toolbar">
        <div class="insights-toolbar__left filter-bar">
          <div class="insights-title-block">
            <span class="insights-title">知识全景洞察</span>
            <el-tag
              v-if="keywordData.sourceMode"
              size="small"
              :type="keywordData.sourceMode === 'ES' ? 'success' : 'info'"
              effect="plain"
            >
              {{ keywordData.sourceMode === 'ES' ? 'ES 实时聚合' : 'DB 降级分词聚合' }}
            </el-tag>
          </div>
          <el-select
            v-model="filters.kbId"
            placeholder="全部可见空间"
            clearable
            style="width: 220px"
          >
            <el-option
              v-for="sp in spaceList"
              :key="String(sp.id)"
              :label="sp.name"
              :value="String(sp.id)"
            />
          </el-select>
          <div class="ai-segmented">
            <button
              v-for="opt in dayOptions"
              :key="String(opt.value)"
              type="button"
              class="ai-segmented__item"
              :class="{ 'is-active': filters.days === opt.value }"
              @click="filters.days = opt.value"
            >
              {{ opt.label }}
            </button>
          </div>
          <div class="ai-filter-actions">
            <el-button
              class="ai-btn-primary"
              :icon="Search"
              @click="onSearch"
            >
              搜索
            </el-button>
            <el-button
              class="ai-btn-secondary"
              :icon="RefreshRight"
              @click="onReset"
            >
              重置
            </el-button>
          </div>
        </div>
        <div class="insights-toolbar__right">
          <el-button
            class="ai-btn-secondary ai-btn-refresh"
            :class="{ 'is-spinning': refreshSpinning }"
            :icon="Refresh"
            @click="onRefreshInsights"
          >
            刷新洞察
          </el-button>
        </div>
      </div>
    </el-card>

    <!-- 5 张 KPI 指标卡 -->
    <div class="kpi-grid">
      <template v-if="initialLoading">
        <el-card
          v-for="idx in 5"
          :key="idx"
          shadow="never"
          class="kpi-card ai-card-tech"
        >
          <el-skeleton
            animated
            :rows="2"
            class="ai-shimmer"
          />
        </el-card>
      </template>
      <template v-else>
        <el-card
          v-for="card in kpiCards"
          :key="card.key"
          shadow="never"
          class="kpi-card kpi-card--clickable ai-card-tech"
          @click="onKpiClick(card)"
        >
          <div class="kpi-card__label">
            {{ card.label }}
          </div>
          <div class="kpi-card__value ai-kpi-num">
            {{ card.value }}
          </div>
          <div class="kpi-card__sub">
            {{ card.sub }}
          </div>
        </el-card>
      </template>
    </div>

    <!-- 主可视化网格：第一排 分类分布 + 关键字气泡云 -->
    <div class="charts-row-2">
      <el-card
        shadow="never"
        class="chart-card tm-card ai-card-tech"
      >
        <template #header>
          <div class="chart-card__header">
            <div>
              <span class="chart-card__title">文章分类分布</span>
              <span class="chart-card__hint">点击分类块下钻查看文档</span>
            </div>
            <div class="ai-segmented">
              <button
                type="button"
                class="ai-segmented__item"
                :class="{ 'is-active': categoryChartMode === 'treemap' }"
                @click="switchCategoryMode('treemap')"
              >
                矩形树图
              </button>
              <button
                type="button"
                class="ai-segmented__item"
                :class="{ 'is-active': categoryChartMode === 'sunburst' }"
                @click="switchCategoryMode('sunburst')"
              >
                旭日图
              </button>
            </div>
          </div>
        </template>
        <el-skeleton
          v-if="initialLoading"
          animated
          :rows="6"
          class="ai-shimmer"
        />
        <div
          v-else
          ref="categoryChartRef"
          class="chart-box"
        />
      </el-card>

      <el-card
        shadow="never"
        class="chart-card tm-card ai-card-tech"
      >
        <template #header>
          <div class="chart-card__header">
            <div>
              <span class="chart-card__title">高频关键字分布</span>
              <span class="chart-card__hint">点击气泡查看命中文章与 Wiki</span>
            </div>
            <span class="chart-card__meta">Top {{ keywordData.keywords.length }}</span>
          </div>
        </template>
        <el-skeleton
          v-if="initialLoading"
          animated
          :rows="6"
          class="ai-shimmer"
        />
        <div
          v-else
          ref="keywordChartRef"
          class="chart-box"
        />
      </el-card>
    </div>

    <!-- 第二排：文件格式环形图 + 内容趋势与状态 -->
    <div class="charts-row-2">
      <el-card
        shadow="never"
        class="chart-card tm-card ai-card-tech"
      >
        <template #header>
          <div class="chart-card__header">
            <span class="chart-card__title">文件格式与切片密度</span>
            <div class="ai-segmented">
              <button
                type="button"
                class="ai-segmented__item"
                :class="{ 'is-active': formatChartMode === 'fileTypes' }"
                @click="switchFormatMode('fileTypes')"
              >
                文件类型
              </button>
              <button
                type="button"
                class="ai-segmented__item"
                :class="{ 'is-active': formatChartMode === 'chunkDensity' }"
                @click="switchFormatMode('chunkDensity')"
              >
                切片密度
              </button>
              <button
                type="button"
                class="ai-segmented__item"
                :class="{ 'is-active': formatChartMode === 'approvalStatuses' }"
                @click="switchFormatMode('approvalStatuses')"
              >
                审批状态
              </button>
            </div>
          </div>
        </template>
        <el-skeleton
          v-if="initialLoading"
          animated
          :rows="6"
          class="ai-shimmer"
        />
        <div
          v-else
          ref="formatChartRef"
          class="chart-box"
        />
      </el-card>

      <el-card
        shadow="never"
        class="chart-card tm-card ai-card-tech"
      >
        <template #header>
          <div class="chart-card__header">
            <span class="chart-card__title">知识新增与更新趋势</span>
            <span class="chart-card__hint">文档 vs Wiki 每日沉淀曲线</span>
          </div>
        </template>
        <el-skeleton
          v-if="initialLoading"
          animated
          :rows="6"
          class="ai-shimmer"
        />
        <div
          v-else
          ref="trendChartRef"
          class="chart-box"
        />
      </el-card>
    </div>

    <!-- 第三排：轻量主题关联图（节点 <= 80） -->
    <el-card
      shadow="never"
      class="chart-card tm-card ai-card-tech"
    >
      <template #header>
        <div class="chart-card__header">
          <div>
            <span class="chart-card__title">主题关联图谱（分类 ↔ 关键词 ↔ 文档 / Wiki）</span>
            <span class="chart-card__hint">
              当前节点 {{ topicGraph.nodes.length }} / 80
              <template v-if="topicGraph.truncated">（已按权重截断防卡顿）</template>
            </span>
          </div>
          <span class="chart-card__hint">点击文档或 Wiki 节点直达详情</span>
        </div>
      </template>
      <el-skeleton
        v-if="initialLoading"
        animated
        :rows="8"
        class="ai-shimmer"
      />
      <div
        v-else
        ref="graphChartRef"
        class="chart-box chart-box--tall"
      />
    </el-card>

    <!-- 下钻抽屉（分类文章 / 关键词命中） -->
    <el-drawer
      v-model="drillDrawer.visible"
      :title="drillDrawer.title"
      size="460px"
      class="ai-drawer ai-panel-glass"
    >
      <div
        v-if="drillDrawer.loading"
        class="drawer-loading"
      >
        <el-skeleton
          animated
          :rows="5"
          class="ai-shimmer"
        />
      </div>
      <template v-else>
        <div
          v-if="drillDrawer.subtitle"
          class="drawer-subtitle"
        >
          {{ drillDrawer.subtitle }}
        </div>
        <el-empty
          v-if="!drillDrawer.docs.length"
          description="暂无关联文档记录"
        />
        <div
          v-else
          class="drill-list"
        >
          <div
            v-for="doc in drillDrawer.docs"
            :key="String(doc.id)"
            class="drill-item ai-card-tech"
            @click="goToDocument(doc)"
          >
            <div class="drill-item__title">
              {{ doc.title }}
            </div>
            <div class="drill-item__meta">
              <el-tag
                size="small"
                effect="plain"
              >
                {{ doc.fileType || 'DOC' }}
              </el-tag>
              <el-tag
                size="small"
                :type="statusTagType(doc.approvalStatus)"
              >
                {{ statusLabel(doc.approvalStatus) }}
              </el-tag>
            </div>
          </div>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { Refresh, RefreshRight, Search } from '@element-plus/icons-vue';
import { useRefreshSpin } from '@web/shared';
import echarts from '@web/shared/src/utils/echarts';
import { setKbNavContext } from '../utils/navContext';
import {
  getDocumentPage,
  getInsightsCategoryDistribution,
  getInsightsContentDistribution,
  getInsightsKeywordDistribution,
  getInsightsOverview,
  getInsightsTopicGraph,
  getVisibleSpaceTree
} from '@web/shared/src/api/kb/index';

const router = useRouter();

const dayOptions = [
  { label: '近 7 天', value: 7 },
  { label: '近 30 天', value: 30 },
  { label: '近 90 天', value: 90 },
  { label: '全部', value: null }
];

const filters = reactive({
  kbId: '',
  days: 30
});

const spaceList = ref([]);
const loading = ref(false);
const initialLoading = ref(true);

const overview = ref({
  totalDocuments: 0,
  publishedWikis: 0,
  totalWikis: 0,
  coveredCategories: 0,
  totalCategories: 0,
  totalChunks: 0,
  recentDocs7d: 0,
  recentDocs30d: 0,
  dailyTrends: []
});
const categoryDist = ref({ items: [] });
const keywordData = ref({ sourceMode: '', keywords: [] });
const contentDist = ref({
  fileTypes: [],
  approvalStatuses: [],
  syncStatuses: [],
  chunkDensity: [],
  weeklyTrends: []
});
const topicGraph = ref({ truncated: false, nodes: [], links: [] });

const categoryChartMode = ref('treemap');
const formatChartMode = ref('fileTypes');

const categoryChartRef = ref(null);
const keywordChartRef = ref(null);
const formatChartRef = ref(null);
const trendChartRef = ref(null);
const graphChartRef = ref(null);

const chartInstances = {};
let abortController = null;
let themeObserver = null;

const drillDrawer = reactive({
  visible: false,
  loading: false,
  title: '',
  subtitle: '',
  docs: []
});

const kpiCards = computed(() => [
  {
    key: 'docs',
    label: '总文档数',
    value: Number(overview.value.totalDocuments || 0),
    sub: `近 7 天新增 ${Number(overview.value.recentDocs7d || 0)} 篇`
  },
  {
    key: 'wiki',
    label: '已发布 Wiki',
    value: Number(overview.value.publishedWikis || 0),
    sub: `总词条 ${Number(overview.value.totalWikis || 0)} 篇`
  },
  {
    key: 'cats',
    label: '覆盖分类',
    value: `${Number(overview.value.coveredCategories || 0)} / ${Number(overview.value.totalCategories || 0)}`,
    sub: '至少含 1 篇文档的分类'
  },
  {
    key: 'chunks',
    label: '总知识切片',
    value: Number(overview.value.totalChunks || 0),
    sub: '已入库有效语义切片'
  },
  {
    key: 'recent30',
    label: '近 30 天新增',
    value: Number(overview.value.recentDocs30d || 0),
    sub: '活跃知识沉淀量'
  }
]);

const readThemeTokens = () => {
  const styles = getComputedStyle(document.documentElement);
  const pick = (name, fallback) => styles.getPropertyValue(name).trim() || fallback;
  const brand = pick('--ai-brand', '#2563eb');
  const accent = pick('--ai-accent', '#0ea5e9');
  const success = pick('--ai-success', '#10b981');
  const warning = pick('--ai-warning', '#f59e0b');
  const danger = pick('--ai-danger', '#ef4444');
  return {
    brand,
    accent,
    success,
    warning,
    danger,
    textPrimary: pick('--ai-text-primary', '#0f172a'),
    textSecondary: pick('--ai-text-secondary', '#64748b'),
    borderSubtle: pick('--ai-border-subtle', '#e2e8f0'),
    bgElevated: pick('--ai-bg-elevated', '#ffffff'),
    palette: [brand, accent, success, warning, '#8b5cf6', '#ec4899', danger]
  };
};

const onSearch = () => {
  loadAll();
};

const onReset = () => {
  filters.kbId = '';
  filters.days = 30;
  loadAll();
};

const loadSpaces = async () => {
  try {
    const res = await getVisibleSpaceTree();
    spaceList.value = Array.isArray(res?.data) ? res.data : [];
  } catch {
    spaceList.value = [];
  }
};

const loadAll = async () => {
  if (abortController) {
    abortController.abort();
  }
  abortController = new AbortController();
  const signal = abortController.signal;

  loading.value = true;
  const params = {};
  if (filters.kbId) params.kbId = filters.kbId;
  if (filters.days !== null && filters.days !== undefined) params.days = filters.days;

  try {
    const [ov, cat, kw, content, graph] = await Promise.all([
      getInsightsOverview(params, { signal }),
      getInsightsCategoryDistribution(params, { signal }),
      getInsightsKeywordDistribution({ ...params, topN: 30 }, { signal }),
      getInsightsContentDistribution(params, { signal }),
      getInsightsTopicGraph({ ...params, maxNodes: 80 }, { signal })
    ]);
    overview.value = ov?.data || overview.value;
    categoryDist.value = cat?.data || { items: [] };
    keywordData.value = kw?.data || { sourceMode: 'DB_FALLBACK', keywords: [] };
    contentDist.value = content?.data || contentDist.value;
    topicGraph.value = graph?.data || { truncated: false, nodes: [], links: [] };
    initialLoading.value = false;
    await nextTick();
    renderAllCharts();
  } catch (err) {
    if (err?.name !== 'CanceledError' && err?.code !== 'ERR_CANCELED') {
      initialLoading.value = false;
    }
  } finally {
    loading.value = false;
  }
};

const { spinning: refreshSpinning, trigger: onRefreshInsights } = useRefreshSpin(loadAll);

const ensureChart = (key, elRef) => {
  if (!elRef.value) return null;
  if (!chartInstances[key]) {
    chartInstances[key] = echarts.init(elRef.value);
  }
  return chartInstances[key];
};

const toEchartTreeNodes = (nodes = [], kbId) =>
  nodes.map((n) => ({
    name: n.empty ? `${n.name} (空)` : n.stale ? `${n.name} (久未更新)` : n.name,
    value: Math.max(Number(n.docCount || 0), 1),
    realCount: Number(n.docCount || 0),
    categoryId: n.id,
    kbId,
    empty: n.empty,
    stale: n.stale,
    children: n.children?.length ? toEchartTreeNodes(n.children, kbId) : undefined
  }));

const renderCategoryChart = () => {
  const chart = ensureChart('category', categoryChartRef);
  if (!chart) return;
  const theme = readThemeTokens();
  const treeData = (categoryDist.value.items || []).map((sp) => ({
    name: sp.kbName,
    value: Math.max(Number(sp.totalDocs || 0), 1),
    kbId: sp.kbId,
    children: toEchartTreeNodes(sp.categories || [], sp.kbId)
  }));

  chart.off('click');
  chart.on('click', (params) => {
    const d = params?.data;
    if (d && (d.categoryId || d.kbId)) {
      openCategoryDrill(d.kbId, d.categoryId || null, d.name);
    }
  });

  if (categoryChartMode.value === 'sunburst') {
    chart.setOption({
      color: theme.palette,
      tooltip: {
        trigger: 'item',
        formatter: (p) => `${p.name}<br/>文档数：${p.data?.realCount ?? p.value}`
      },
      series: [{
        type: 'sunburst',
        nodeClick: false,
        radius: ['16%', '92%'],
        data: treeData,
        label: { color: theme.textPrimary, fontSize: 11, rotate: 'radial' },
        itemStyle: { borderColor: theme.bgElevated, borderWidth: 1.5 }
      }]
    }, true);
  } else {
    chart.setOption({
      color: theme.palette,
      tooltip: {
        trigger: 'item',
        formatter: (p) => `${p.name}<br/>文档数：${p.data?.realCount ?? p.value}`
      },
      series: [{
        type: 'treemap',
        roam: false,
        nodeClick: false,
        breadcrumb: { show: false },
        data: treeData,
        label: { show: true, formatter: '{b}' },
        itemStyle: { borderColor: theme.bgElevated, borderWidth: 2, gapWidth: 2 }
      }]
    }, true);
  }
};

const renderKeywordChart = () => {
  const chart = ensureChart('keyword', keywordChartRef);
  if (!chart) return;
  const theme = readThemeTokens();
  const list = keywordData.value.keywords || [];

  const points = list.map((kw, idx) => {
    const angle = idx * 2.39996;
    const radius = 14 + Math.sqrt(idx + 1) * 11;
    return {
      name: kw.keyword,
      value: [
        Math.round(50 + Math.cos(angle) * radius),
        Math.round(50 + Math.sin(angle) * radius),
        Number(kw.weight || 1),
        Number(kw.docCount || 0),
        Number(kw.wikiCount || 0)
      ],
      raw: kw,
      itemStyle: { color: theme.palette[idx % theme.palette.length], opacity: 0.88 }
    };
  });

  chart.off('click');
  chart.on('click', (params) => {
    if (params?.data?.raw) {
      openKeywordDrill(params.data.raw);
    }
  });

  chart.setOption({
    grid: { left: 10, right: 10, top: 10, bottom: 10 },
    xAxis: { show: false, min: 0, max: 100 },
    yAxis: { show: false, min: 0, max: 100 },
    tooltip: {
      trigger: 'item',
      formatter: (p) => {
        const [, , w, dc, wc] = p.value;
        return `<b>${p.name}</b><br/>权重：${w}<br/>命中文档：${dc} 篇 · Wiki：${wc} 篇`;
      }
    },
    series: [{
      type: 'scatter',
      data: points,
      symbolSize: (val) => Math.max(22, Math.min(68, 18 + Math.sqrt(val[2]) * 12)),
      label: {
        show: true,
        formatter: '{b}',
        color: '#ffffff',
        fontSize: 11,
        fontWeight: 600
      }
    }]
  }, true);
};

const renderFormatChart = () => {
  const chart = ensureChart('format', formatChartRef);
  if (!chart) return;
  const theme = readThemeTokens();
  const list = contentDist.value[formatChartMode.value] || [];

  chart.off('click');
  chart.on('click', (params) => {
    if (params?.name) {
      openFormatDrill(formatChartMode.value, params.name);
    }
  });

  chart.setOption({
    color: theme.palette,
    tooltip: { trigger: 'item', formatter: '{b}: {c} ({d}%)' },
    legend: {
      bottom: 0,
      textStyle: { color: theme.textSecondary, fontSize: 12 }
    },
    series: [{
      type: 'pie',
      radius: ['46%', '72%'],
      center: ['50%', '45%'],
      label: { color: theme.textPrimary, fontSize: 12 },
      itemStyle: { borderColor: theme.bgElevated, borderWidth: 2 },
      data: list.map((item) => ({ name: item.name, value: Number(item.count || 0) }))
    }]
  }, true);
};

const renderTrendChart = () => {
  const chart = ensureChart('trend', trendChartRef);
  if (!chart) return;
  const theme = readThemeTokens();
  const trends = overview.value.dailyTrends || [];

  chart.off('click');
  chart.on('click', (params) => {
    if (params?.seriesName === '合成 Wiki') {
      router.push('/kb/wiki');
    } else {
      openFormatDrill('trend', params?.name || '近期');
    }
  });

  chart.setOption({
    color: [theme.brand, theme.success],
    tooltip: { trigger: 'axis' },
    legend: {
      top: 0,
      textStyle: { color: theme.textSecondary }
    },
    grid: { left: 42, right: 20, top: 36, bottom: 28 },
    xAxis: {
      type: 'category',
      data: trends.map((t) => t.date.slice(5)),
      axisLine: { lineStyle: { color: theme.borderSubtle } },
      axisLabel: { color: theme.textSecondary, fontSize: 11 }
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      splitLine: { lineStyle: { color: theme.borderSubtle, type: 'dashed' } },
      axisLabel: { color: theme.textSecondary, fontSize: 11 }
    },
    series: [
      {
        name: '新增文档',
        type: 'bar',
        barMaxWidth: 16,
        data: trends.map((t) => Number(t.docCount || 0)),
        itemStyle: { borderRadius: [4, 4, 0, 0] }
      },
      {
        name: '合成 Wiki',
        type: 'line',
        smooth: true,
        data: trends.map((t) => Number(t.wikiCount || 0))
      }
    ]
  }, true);
};

const renderTopicGraph = () => {
  const chart = ensureChart('graph', graphChartRef);
  if (!chart) return;
  const theme = readThemeTokens();
  const categories = [
    { name: '分类', itemStyle: { color: theme.brand } },
    { name: '关键词', itemStyle: { color: theme.warning } },
    { name: '文档', itemStyle: { color: theme.accent } },
    { name: 'Wiki', itemStyle: { color: theme.success } }
  ];
  const catIndex = { CATEGORY: 0, KEYWORD: 1, DOC: 2, WIKI: 3 };

  const nodes = (topicGraph.value.nodes || []).map((n) => ({
    id: n.id,
    name: n.label,
    category: catIndex[n.category] ?? 2,
    symbolSize: Math.max(14, Math.min(38, Number(n.value || 16))),
    raw: n,
    label: { show: true, color: theme.textPrimary, fontSize: 11 }
  }));

  chart.off('click');
  chart.on('click', (params) => {
    const raw = params?.data?.raw;
    if (!raw) return;
    if (raw.category === 'DOC' && raw.refId) {
      setKbNavContext('documents', {
        kbId: raw.kbId ? String(raw.kbId) : undefined,
        keyword: raw.label
      });
      router.push('/kb/documents');
    } else if (raw.category === 'WIKI' && raw.refId) {
      setKbNavContext('wiki', { wikiId: String(raw.refId) });
      router.push('/kb/wiki');
    } else if (raw.category === 'CATEGORY' && raw.refId) {
      openCategoryDrill(raw.kbId, raw.refId, raw.label);
    } else if (raw.category === 'KEYWORD') {
      openKeywordDrill({ keyword: raw.label, docCount: '-', wikiCount: '-' });
    }
  });

  chart.setOption({
    tooltip: { trigger: 'item' },
    legend: {
      top: 0,
      data: categories.map((c) => c.name),
      textStyle: { color: theme.textSecondary }
    },
    series: [{
      type: 'graph',
      layout: 'force',
      roam: true,
      draggable: true,
      categories,
      data: nodes,
      links: topicGraph.value.links || [],
      force: { repulsion: 160, edgeLength: [50, 110] },
      lineStyle: { color: theme.borderSubtle, width: 1.2, curveness: 0.15 },
      emphasis: { focus: 'adjacency' }
    }]
  }, true);
};

const renderAllCharts = () => {
  renderCategoryChart();
  renderKeywordChart();
  renderFormatChart();
  renderTrendChart();
  renderTopicGraph();
};

const switchCategoryMode = (mode) => {
  categoryChartMode.value = mode;
  renderCategoryChart();
};

const switchFormatMode = (mode) => {
  formatChartMode.value = mode;
  renderFormatChart();
};

const onKpiClick = (card) => {
  const ctx = filters.kbId ? { kbId: filters.kbId } : null;
  if (card.key === 'wiki') {
    if (ctx) setKbNavContext('wiki', ctx);
    router.push('/kb/wiki');
  } else if (card.key === 'cats') {
    router.push('/kb/bases');
  } else {
    if (ctx) setKbNavContext('documents', ctx);
    router.push('/kb/documents');
  }
};

const openCategoryDrill = async (kbId, categoryId, name) => {
  drillDrawer.visible = true;
  drillDrawer.loading = true;
  drillDrawer.title = `${categoryId ? '分类' : '空间'}文档 · ${name}`;
  drillDrawer.subtitle = '点击文档卡片跳转到文档管理';
  drillDrawer.docs = [];
  try {
    const res = await getDocumentPage({
      kbId: kbId || filters.kbId || undefined,
      categoryId: categoryId || undefined,
      approvalStatus: 'APPROVED',
      pageNum: 1,
      pageSize: 20
    });
    drillDrawer.docs = res?.data?.records || [];
  } finally {
    drillDrawer.loading = false;
  }
};

const openFormatDrill = async (mode, value) => {
  drillDrawer.visible = true;
  drillDrawer.loading = true;
  drillDrawer.title = `分布明细 · ${value}`;
  drillDrawer.subtitle = '点击文档卡片跳转到文档管理';
  drillDrawer.docs = [];
  try {
    const params = {
      kbId: filters.kbId || undefined,
      approvalStatus: 'APPROVED',
      pageNum: 1,
      pageSize: 30
    };
    if (mode === 'approvalStatuses') {
      params.approvalStatus = value;
    }
    const res = await getDocumentPage(params);
    const list = res?.data?.records || [];
    drillDrawer.docs = mode === 'fileTypes'
      ? list.filter((d) => String(d.fileType || 'UNKNOWN').toUpperCase() === String(value).toUpperCase())
      : list;
  } finally {
    drillDrawer.loading = false;
  }
};

const openKeywordDrill = async (kw) => {
  drillDrawer.visible = true;
  drillDrawer.loading = true;
  drillDrawer.title = `关键词命中 · ${kw.keyword}`;
  drillDrawer.subtitle = `命中文档 ${kw.docCount} 篇 · 关联 Wiki ${kw.wikiCount} 篇`;
  drillDrawer.docs = [];
  try {
    const res = await getDocumentPage({
      kbId: filters.kbId || undefined,
      approvalStatus: 'APPROVED',
      keyword: kw.keyword,
      pageNum: 1,
      pageSize: 20
    });
    drillDrawer.docs = res?.data?.records || [];
  } finally {
    drillDrawer.loading = false;
  }
};

const goToDocument = (doc) => {
  drillDrawer.visible = false;
  setKbNavContext('documents', {
    kbId: doc.kbId ? String(doc.kbId) : undefined,
    categoryId: doc.categoryId ? String(doc.categoryId) : undefined,
    keyword: doc.title
  });
  router.push('/kb/documents');
};

const statusTagType = (status) => {
  if (status === 'APPROVED') return 'success';
  if (status === 'PENDING') return 'warning';
  if (status === 'REJECTED') return 'danger';
  return 'info';
};

const statusLabel = (status) => {
  const map = { DRAFT: '草稿', PENDING: '待审批', APPROVED: '已发布', REJECTED: '已驳回' };
  return map[status] || status || '-';
};

const handleResize = () => {
  Object.values(chartInstances).forEach((inst) => inst?.resize());
};

onMounted(() => {
  loadSpaces();
  loadAll();
  window.addEventListener('resize', handleResize);
  themeObserver = new MutationObserver(() => {
    if (!initialLoading.value) {
      renderAllCharts();
    }
  });
  themeObserver.observe(document.documentElement, {
    attributes: true,
    attributeFilter: ['class', 'data-theme', 'style']
  });
});

onBeforeUnmount(() => {
  if (abortController) abortController.abort();
  window.removeEventListener('resize', handleResize);
  themeObserver?.disconnect();
  Object.values(chartInstances).forEach((inst) => inst?.dispose());
});
</script>

<style scoped>
.kb-insights-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.insights-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.insights-toolbar__left {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}

.insights-title-block {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-right: 8px;
}

.insights-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 14px;
}

.kpi-card {
  padding: 4px 2px;
}

.kpi-card--clickable {
  cursor: pointer;
}

.kpi-card__label {
  font-size: 13px;
  color: var(--ai-text-secondary);
}

.kpi-card__value {
  margin: 8px 0 4px;
  font-size: 26px;
  font-weight: 700;
  color: var(--ai-brand);
}

.kpi-card__sub {
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.charts-row-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.chart-card__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.chart-card__title {
  font-size: 15px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.chart-card__hint {
  margin-left: 8px;
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.chart-card__meta {
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.chart-box {
  width: 100%;
  height: 320px;
}

.chart-box--tall {
  height: 380px;
}

.drawer-subtitle {
  margin-bottom: 12px;
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.drill-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.drill-item {
  padding: 12px 14px;
  cursor: pointer;
  border-radius: 10px;
}

.drill-item__title {
  margin-bottom: 8px;
  font-size: 14px;
  font-weight: 500;
  color: var(--ai-text-primary);
}

.drill-item__meta {
  display: flex;
  align-items: center;
  gap: 8px;
}

@media (width <= 1200px) {
  .kpi-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }

  .charts-row-2 {
    grid-template-columns: 1fr;
  }
}

@media (width <= 768px) {
  .kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
