<template>
  <div class="ont-page">
    <header class="ont-header ont-card">
      <div>
        <h2 class="ont-title">全局语义血缘图</h2>
        <p class="ont-subtitle">只读全链路血缘（物理库表 → OntClass → KB/Wiki &amp; Agent Action），点击节点高亮上下游链路</p>
      </div>
      <div class="ont-actions">
        <el-button class="ai-btn-secondary" @click="resetHighlight">重置高亮</el-button>
        <el-button class="ai-btn-primary" :loading="loading" @click="loadLineage">刷新血缘</el-button>
      </div>
    </header>

    <div v-if="activeNodeInfo" class="ont-focus-bar ont-card">
      <span class="ont-pill is-base">当前聚焦：{{ activeNodeInfo.name }}</span>
      <span class="ont-pill">层级：{{ activeNodeInfo.categoryName }}</span>
      <span class="ont-pill">关联链路节点数：{{ activeNodeInfo.connectedCount }}</span>
    </div>

    <section class="ont-card">
      <el-skeleton v-if="loading" :rows="8" animated />
      <div v-show="!loading" ref="chartRef" class="ont-lineage-canvas" />
    </section>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue';
import echarts from '@web/shared/src/utils/echarts';
import { notifyError } from '@web/shared/utils/notify';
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

    classes.forEach((c, idx) => {
      nodeMap.set(`cls:${c.id}`, {
        id: `cls:${c.id}`,
        name: `${c.name} (${c.code})`,
        category: 1,
        x: 420,
        y: 80 + idx * 90,
        symbolSize: 42
      });
    });

    dataBindings.forEach((db, idx) => {
      const nid = `db:${db.id}`;
      nodeMap.set(nid, {
        id: nid,
        name: `${db.sourceService}.${db.datasetOrTable}`,
        category: 0,
        x: 100,
        y: 80 + idx * 75,
        symbolSize: 32
      });
      if (nodeMap.has(`cls:${db.classId}`)) {
        links.push({ source: nid, target: `cls:${db.classId}` });
      }
    });

    kbBindings.forEach((kb, idx) => {
      const nid = `kb:${kb.id}`;
      nodeMap.set(nid, {
        id: nid,
        name: `${kb.targetType} #${kb.targetId}`,
        category: 2,
        x: 760,
        y: 60 + idx * 65,
        symbolSize: 30
      });
      if (nodeMap.has(`cls:${kb.classId}`)) {
        links.push({ source: `cls:${kb.classId}`, target: nid });
      }
    });

    actions.forEach((act, idx) => {
      const nid = `act:${act.id}`;
      nodeMap.set(nid, {
        id: nid,
        name: `${act.actionName} (${act.targetCode})`,
        category: 3,
        x: 760,
        y: 360 + idx * 65,
        symbolSize: 30
      });
      if (nodeMap.has(`cls:${act.classId}`)) {
        links.push({ source: `cls:${act.classId}`, target: nid });
      }
    });

    rawNodes = Array.from(nodeMap.values());
    rawLinks = links;
    await nextTick();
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
    legend: [{ data: CATEGORIES.map((c) => c.name) }],
    series: [{
      type: 'graph',
      layout: 'none',
      roam: true,
      categories: CATEGORIES,
      edgeSymbol: ['none', 'arrow'],
      data: nodes,
      links
    }]
  });
}

function resetHighlight() {
  renderChart(null);
}

onMounted(loadLineage);
onBeforeUnmount(() => {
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
  border-radius: 14px;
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
