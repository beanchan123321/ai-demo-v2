<template>
  <AiDesktopOnlyNotice
    v-if="isMobile"
    title="全局语义血缘图建议在桌面端使用"
    description="全链路语义血缘图谱节点密集，建议在桌面端（≥768px）查看与交互。"
  />
  <div v-else class="ont-page tm-page">
    <header class="ont-header ont-card">
      <div>
        <h2 class="ont-title">全局语义血缘图</h2>
        <p class="ont-subtitle">只读全链路血缘（物理库表 → OntClass → KB/Wiki &amp; Agent Action），点击节点高亮上下游链路</p>
      </div>
      <div class="ont-actions">
        <el-button class="ai-btn-secondary" :icon="RefreshLeft" @click="resetHighlight">重置高亮</el-button>
        <el-button class="ai-btn-primary" :icon="Refresh" :loading="loading" @click="loadLineage">刷新血缘</el-button>
      </div>
    </header>

    <div v-if="activeNodeInfo" class="ont-focus-bar ont-card">
      <span class="ont-pill is-base">当前聚焦：{{ activeNodeInfo.name }}</span>
      <span class="ont-pill">层级：{{ activeNodeInfo.categoryName }}</span>
      <span class="ont-pill">关联链路节点数：{{ activeNodeInfo.connectedCount }}</span>
    </div>

    <section class="ont-card" v-loading="loading">
      <div ref="chartRef" class="ont-lineage-canvas" />
    </section>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue';
import { Refresh, RefreshLeft } from '@element-plus/icons-vue';
import echarts from '@web/shared/src/utils/echarts';
import { notifyError } from '@web/shared/utils/notify';
import { AiDesktopOnlyNotice, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();
import {
  getOntClassTree,
  listDataBindings,
  listKnowledgeBindings,
  listOntActions
} from '@web/shared/src/api/ontology';

const loading = ref(false);
const chartRef = ref(null);
const activeNodeInfo = ref(null);
let chartInstance = null;
let resizeObserver = null;

let rawNodes = [];
let rawLinks = [];
const CATEGORIES = [
  { name: '物理库表' },
  { name: '本体概念 (OntClass)' },
  { name: '知识资产 (KB/Wiki)' },
  { name: '智能动作 (Action)' }
];

function flattenTree(tree) {
  const out = [];
  const walk = (nodes) => {
    for (const n of nodes || []) {
      out.push(n);
      if (n.children?.length) walk(n.children);
    }
  };
  walk(tree);
  return out;
}

function layoutColumns(columns, width, height) {
  const nonEmptyCols = columns.filter((col) => col.length > 0);
  if (nonEmptyCols.length === 0) return;

  const padX = Math.max(120, Math.round(width * 0.14));
  const usableW = Math.max(240, width - padX * 2);
  const topPad = 68;
  const bottomPad = 48;
  const usableH = Math.max(240, height - topPad - bottomPad);

  nonEmptyCols.forEach((col, colIdx) => {
    const x = nonEmptyCols.length === 1
      ? Math.round(width / 2)
      : Math.round(padX + (usableW * colIdx) / (nonEmptyCols.length - 1));
    const count = col.length;
    const stepY = count <= 1 ? 0 : Math.min(110, Math.floor(usableH / count));
    const totalH = (count - 1) * stepY;
    const startY = Math.round(topPad + (usableH - totalH) / 2);
    col.forEach((node, rowIdx) => {
      node.x = x;
      node.y = startY + rowIdx * stepY;
    });
  });
}

async function loadLineage() {
  loading.value = true;
  try {
    const [treeRes, dataRes, kbRes, actRes] = await Promise.all([
      getOntClassTree(),
      listDataBindings(null),
      listKnowledgeBindings(null),
      listOntActions(null)
    ]);

    const classes = flattenTree(treeRes.data || []);
    const dataBindings = dataRes.data || [];
    const kbBindings = kbRes.data || [];
    const actions = actRes.data || [];

    const nodeMap = new Map();
    const links = [];
    const colData = [];
    const colClass = [];
    const colRight = [];

    classes.forEach((c) => {
      const node = {
        id: `cls:${c.id}`,
        name: `${c.name} (${c.code})`,
        category: 1,
        symbolSize: 44
      };
      nodeMap.set(node.id, node);
      colClass.push(node);
    });

    dataBindings.forEach((db) => {
      const nid = `db:${db.id}`;
      const node = {
        id: nid,
        name: `${db.sourceService}.${db.datasetOrTable}`,
        category: 0,
        symbolSize: 34
      };
      nodeMap.set(nid, node);
      colData.push(node);
      if (nodeMap.has(`cls:${db.classId}`)) {
        links.push({ source: nid, target: `cls:${db.classId}` });
      }
    });

    kbBindings.forEach((kb) => {
      const nid = `kb:${kb.id}`;
      const node = {
        id: nid,
        name: `${kb.targetType} #${kb.targetId}`,
        category: 2,
        symbolSize: 32
      };
      nodeMap.set(nid, node);
      colRight.push(node);
      if (nodeMap.has(`cls:${kb.classId}`)) {
        links.push({ source: `cls:${kb.classId}`, target: nid });
      }
    });

    actions.forEach((act) => {
      const nid = `act:${act.id}`;
      const node = {
        id: nid,
        name: `${act.actionName} (${act.targetCode})`,
        category: 3,
        symbolSize: 32
      };
      nodeMap.set(nid, node);
      colRight.push(node);
      if (nodeMap.has(`cls:${act.classId}`)) {
        links.push({ source: `cls:${act.classId}`, target: nid });
      }
    });

    rawNodes = Array.from(nodeMap.values());
    rawLinks = links;
    loading.value = false;
    await nextTick();
    const w = chartRef.value?.clientWidth || 960;
    const h = chartRef.value?.clientHeight || 600;
    layoutColumns([colData, colClass, colRight], w, h);
    renderChart(null);
  } catch (err) {
    notifyError(err?.message || '加载血缘图谱失败');
  } finally {
    loading.value = false;
  }
}

function collectChainNodes(startId) {
  const connected = new Set([startId]);
  // 向上游与下游各扩展 2 跳
  for (let step = 0; step < 2; step++) {
    rawLinks.forEach((l) => {
      if (connected.has(l.source)) connected.add(l.target);
      if (connected.has(l.target)) connected.add(l.source);
    });
  }
  return connected;
}

function renderChart(highlightId) {
  if (!chartRef.value) return;
  if (!chartInstance) {
    chartInstance = echarts.init(chartRef.value);
    chartInstance.on('click', (params) => {
      if (params.dataType === 'node') {
        renderChart(params.data.id);
      }
    });
    if (typeof ResizeObserver !== 'undefined') {
      resizeObserver = new ResizeObserver(() => {
        if (chartInstance && chartRef.value && chartRef.value.clientWidth > 0) {
          chartInstance.resize();
        }
      });
      resizeObserver.observe(chartRef.value);
    }
  } else if (chartRef.value.clientWidth > 0) {
    chartInstance.resize();
  }

  const connectedSet = highlightId ? collectChainNodes(highlightId) : null;
  if (highlightId) {
    const node = rawNodes.find((n) => n.id === highlightId);
    activeNodeInfo.value = node
      ? { name: node.name, categoryName: CATEGORIES[node.category]?.name || '', connectedCount: connectedSet.size }
      : null;
  } else {
    activeNodeInfo.value = null;
  }

  const nodes = rawNodes.map((n) => ({
    ...n,
    itemStyle: {
      opacity: !connectedSet || connectedSet.has(n.id) ? 1 : 0.2
    },
    label: {
      show: true,
      position: 'bottom',
      opacity: !connectedSet || connectedSet.has(n.id) ? 1 : 0.25
    }
  }));

  const links = rawLinks.map((l) => ({
    ...l,
    lineStyle: {
      curveness: 0.15,
      width: connectedSet && connectedSet.has(l.source) && connectedSet.has(l.target) ? 3 : 1.5,
      opacity: !connectedSet || (connectedSet.has(l.source) && connectedSet.has(l.target)) ? 0.9 : 0.12
    }
  }));

  chartInstance.setOption({
    tooltip: {},
    legend: [{ top: 12, data: CATEGORIES.map((c) => c.name) }],
    series: [{
      type: 'graph',
      layout: 'none',
      roam: true,
      left: 'center',
      top: 52,
      width: '92%',
      height: '86%',
      categories: CATEGORIES,
      edgeSymbol: ['none', 'arrow'],
      label: {
        width: 220,
        overflow: 'truncate'
      },
      data: nodes,
      links
    }]
  }, true);
}

function resetHighlight() {
  renderChart(null);
}

onMounted(loadLineage);
onBeforeUnmount(() => {
  resizeObserver?.disconnect();
  resizeObserver = null;
  chartInstance?.dispose();
  chartInstance = null;
});
</script>

<style scoped>
.ont-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.ont-card {
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-card);
  border-radius: var(--ai-radius-card, 0);
  padding: 16px;
  box-shadow: var(--ai-shadow-card);
}

.ont-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.ont-title {
  margin: 0;
  font-size: 18px;
  color: var(--ai-text-primary);
}

.ont-subtitle {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--ai-text-secondary);
}

.ont-actions {
  display: flex;
  gap: 8px;
}

.ont-focus-bar {
  display: flex;
  gap: 10px;
  align-items: center;
}

.ont-pill {
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 12px;
  background: var(--ai-bg-soft);
  color: var(--ai-text-secondary);
}

.ont-pill.is-base {
  background: var(--ai-color-primary-bg);
  color: var(--ai-color-primary);
}

.ont-lineage-canvas {
  width: 100%;
  height: 600px;
  border-radius: 10px;
  background: var(--ai-bg-subtle);
}
</style>
