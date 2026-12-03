<template>
  <AiPageShell class="ai-audit-page">
    <el-card
      shadow="never"
      class="toolbar-card tm-card ai-card-tech"
    >
      <div class="page-head-row">
        <div>
          <span class="page-heading">AI 调用审计与成本看板</span>
          <span class="page-sub">监控租户级调用量、Token 消耗、估算成本、P95 延迟与安全护栏拦截（不存储明文正文）</span>
        </div>
        <div class="ai-filter-actions">
          <el-radio-group
            v-model="days"
            size="small"
            @change="loadAll"
          >
            <el-radio-button :value="7">
              近 7 天
            </el-radio-button>
            <el-radio-button :value="30">
              近 30 天
            </el-radio-button>
            <el-radio-button :value="90">
              近 90 天
            </el-radio-button>
          </el-radio-group>
          <el-button
            class="ai-btn-ghost"
            :loading="loading"
            @click="onRefresh"
          >
            <el-icon :class="{ 'is-spinning': spinning }">
              <Refresh />
            </el-icon>
            刷新
          </el-button>
        </div>
      </div>
    </el-card>

    <el-skeleton
      v-if="loading && !overviewReady"
      :rows="6"
      animated
      class="audit-skeleton"
    />

    <template v-else>
      <div class="kpi-grid">
        <div class="kpi-card">
          <div class="kpi-label">
            总调用量
          </div>
          <div class="kpi-val ai-kpi-num">
            {{ overview.totalCalls ?? 0 }}
          </div>
          <div class="kpi-sub">
            失败率 {{ overview.failureRate ?? 0 }}% · P95 {{ overview.p95LatencyMs ?? 0 }} ms
          </div>
        </div>
        <div class="kpi-card">
          <div class="kpi-label">
            总 Token 消耗
          </div>
          <div class="kpi-val ai-kpi-num">
            {{ formatNum(overview.totalTokens) }}
          </div>
          <div class="kpi-sub">
            输入 {{ formatNum(overview.totalPromptTokens) }} / 输出 {{ formatNum(overview.totalCompletionTokens) }}
          </div>
        </div>
        <div class="kpi-card">
          <div class="kpi-label">
            估算成本 (元)
          </div>
          <div class="kpi-val ai-kpi-num">
            ¥{{ Number(overview.totalCost || 0).toFixed(4) }}
          </div>
          <div class="kpi-sub">
            按模型单价实时估算
          </div>
        </div>
        <div class="kpi-card">
          <div class="kpi-label">
            安全护栏拦截
          </div>
          <div class="kpi-val ai-kpi-num">
            {{ overview.guardrailHits ?? 0 }}
          </div>
          <div class="kpi-sub">
            含越狱阻断与敏感信息脱敏
          </div>
        </div>
      </div>

      <div class="charts-grid">
        <el-card
          shadow="never"
          class="ai-panel"
        >
          <template #header>
            <div class="card-head">
              <span>每日调用量与 Token 趋势</span>
            </div>
          </template>
          <div
            ref="trendChartRef"
            class="chart-box"
          />
        </el-card>
        <el-card
          shadow="never"
          class="ai-panel"
        >
          <template #header>
            <div class="card-head">
              <span>模型调用 Token 分布</span>
            </div>
          </template>
          <div
            ref="modelChartRef"
            class="chart-box"
          />
        </el-card>
      </div>

      <el-card
        shadow="never"
        class="ai-panel"
      >
        <div class="toolbar-row">
          <div class="status-pills">
            <button
              v-for="opt in statusOptions"
              :key="opt.value"
              type="button"
              class="status-pill"
              :class="{ 'is-active': query.status === opt.value }"
              @click="selectStatus(opt.value)"
            >
              {{ opt.label }}
            </button>
          </div>
          <div class="ai-filter-actions">
            <el-input
              v-model="query.modelAlias"
              placeholder="按模型别名筛选"
              clearable
              style="width: 190px"
              @input="onSearchLogs"
              @clear="onSearchLogs"
            />
          </div>
        </div>

        <div
          v-if="logsLoading"
          class="ai-topbar-progress"
        />
        <el-table
          :data="logs"
          stripe
          class="tm-table ai-table audit-table"
          :class="{ 'ai-table-refreshing': logsLoading }"
        >
          <el-table-column
            label="TraceID"
            min-width="180"
          >
            <template #default="{ row }">
              <div class="trace-cell">
                <span class="ai-kpi-num trace-text">{{ row.traceId || '-' }}</span>
                <el-button
                  v-if="row.traceId"
                  link
                  type="primary"
                  size="small"
                  @click="copyTrace(row.traceId)"
                >
                  复制
                </el-button>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            prop="modelAlias"
            label="模型别名"
            min-width="130"
          />
          <el-table-column
            prop="callType"
            label="类型"
            width="105"
            align="center"
          >
            <template #default="{ row }">
              <el-tag
                size="small"
                effect="plain"
              >
                {{ row.callType }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            label="Token (入/出)"
            width="140"
            align="right"
          >
            <template #default="{ row }">
              <span class="ai-kpi-num">{{ row.promptTokens }} / {{ row.completionTokens }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="估算成本"
            width="110"
            align="right"
          >
            <template #default="{ row }">
              <span class="ai-kpi-num">¥{{ Number(row.estimatedCost || 0).toFixed(5) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="耗时"
            width="95"
            align="right"
          >
            <template #default="{ row }">
              <span class="ai-kpi-num">{{ row.latencyMs }} ms</span>
            </template>
          </el-table-column>
          <el-table-column
            label="护栏动作"
            width="115"
            align="center"
          >
            <template #default="{ row }">
              <el-tag
                size="small"
                :type="row.guardrailAction && row.guardrailAction !== 'NONE' ? 'warning' : 'info'"
              >
                {{ row.guardrailAction || 'NONE' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            label="状态"
            width="95"
            align="center"
          >
            <template #default="{ row }">
              <el-tag
                size="small"
                :type="statusTag(row.status)"
              >
                {{ row.status }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            prop="createdAt"
            label="调用时间"
            width="175"
          >
            <template #default="{ row }">
              <span class="ai-kpi-num">{{ formatDateTime(row.createdAt) }}</span>
            </template>
          </el-table-column>
        </el-table>

        <div class="pagination-wrap">
          <el-pagination
            v-model:current-page="query.page"
            v-model:page-size="query.size"
            :total="total"
            :page-sizes="[10, 20, 50]"
            layout="total, sizes, prev, pager, next"
            @current-change="loadLogs"
            @size-change="onSearchLogs"
          />
        </div>
      </el-card>
    </template>
  </AiPageShell>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { Refresh, RefreshLeft, Search } from '@element-plus/icons-vue';
import { AiPageShell } from '@web/shared';
import { getAiAuditLogs, getAiAuditOverview } from '@web/shared/src/api/aiGateway/index.js';
import { echarts } from '@web/shared/src/utils/echarts';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { useRefreshSpin } from '@web/shared/utils/formUX';
import { notifySuccess } from '@web/shared/utils/notify';

const days = ref(7);
const loading = ref(false);
const logsLoading = ref(false);
const overviewReady = ref(false);
const overview = ref({});
const logs = ref([]);
const total = ref(0);
const trendChartRef = ref(null);
const modelChartRef = ref(null);
let trendChart = null;
let modelChart = null;

const { spinning, trigger: triggerSpin } = useRefreshSpin();

const statusOptions = [
  { label: '全部', value: '' },
  { label: '成功', value: 'SUCCESS' },
  { label: '护栏拦截', value: 'BLOCKED' },
  { label: '失败', value: 'ERROR' }
];

const query = reactive({
  status: '',
  modelAlias: '',
  page: 1,
  size: 20
});

function formatNum(val) {
  return Number(val || 0).toLocaleString();
}

function statusTag(status) {
  if (status === 'SUCCESS') return 'success';
  if (status === 'BLOCKED') return 'warning';
  return 'danger';
}

async function copyTrace(traceId) {
  await navigator.clipboard.writeText(traceId);
  notifySuccess('已复制 TraceID');
}

async function loadOverview() {
  const res = await getAiAuditOverview({ days: days.value });
  overview.value = res.data || {};
  overviewReady.value = true;
  await nextTick();
  renderCharts();
}

async function loadLogs() {
  logsLoading.value = true;
  try {
    const res = await getAiAuditLogs({
      days: days.value,
      status: query.status || undefined,
      modelAlias: query.modelAlias?.trim() || undefined,
      page: query.page,
      size: query.size
    });
    const data = res.data || {};
    logs.value = data.items || [];
    total.value = Number(data.total || 0);
  } finally {
    logsLoading.value = false;
  }
}

async function loadAll() {
  loading.value = true;
  try {
    await Promise.all([loadOverview(), loadLogs()]);
  } finally {
    loading.value = false;
  }
}

function onRefresh() {
  triggerSpin();
  loadAll();
}

function selectStatus(val) {
  query.status = val;
  query.page = 1;
  loadLogs();
}

function onSearchLogs() {
  query.page = 1;
  loadLogs();
}

function resetLogs() {
  query.status = '';
  query.modelAlias = '';
  query.page = 1;
  loadLogs();
}

function renderCharts() {
  const trend = overview.value.dailyTrend || [];
  if (trendChartRef.value) {
    if (!trendChart) trendChart = echarts.init(trendChartRef.value);
    trendChart.setOption({
      tooltip: { trigger: 'axis' },
      legend: { data: ['调用次数', 'Token 数'], bottom: 0 },
      grid: { left: 48, right: 48, top: 20, bottom: 38 },
      xAxis: { type: 'category', data: trend.map((i) => i.day) },
      yAxis: [
        { type: 'value', name: '调用' },
        { type: 'value', name: 'Token' }
      ],
      series: [
        { name: '调用次数', type: 'bar', data: trend.map((i) => Number(i.calls || 0)), barMaxWidth: 24 },
        { name: 'Token 数', type: 'line', yAxisIndex: 1, smooth: true, data: trend.map((i) => Number(i.tokens || 0)) }
      ]
    });
  }

  const breakdown = overview.value.modelBreakdown || [];
  if (modelChartRef.value) {
    if (!modelChart) modelChart = echarts.init(modelChartRef.value);
    modelChart.setOption({
      tooltip: { trigger: 'item' },
      legend: { bottom: 0 },
      series: [
        {
          name: 'Token 占比',
          type: 'pie',
          radius: ['42%', '68%'],
          center: ['50%', '45%'],
          data: breakdown.map((m) => ({ name: m.modelAlias || 'unknown', value: Number(m.tokens || 0) }))
        }
      ]
    });
  }
}

function onResize() {
  trendChart?.resize();
  modelChart?.resize();
}

onMounted(() => {
  window.addEventListener('resize', onResize);
  loadAll();
});

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize);
  trendChart?.dispose();
  modelChart?.dispose();
});
</script>

<style scoped>
.audit-skeleton {
  padding: 20px;
  border-radius: var(--ai-radius-card, 0);
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-light);
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 16px;
}

.kpi-card {
  padding: 16px 18px;
  border-radius: var(--ai-radius-card, 0);
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-light);
}

.kpi-label {
  font-size: 13px;
  color: var(--ai-text-secondary);
}

.kpi-val {
  margin-top: 8px;
  font-size: 24px;
  font-weight: 700;
  color: var(--ai-text-primary);
}

.kpi-sub {
  margin-top: 6px;
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.charts-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 16px;
}

.ai-panel {
  border-radius: var(--ai-radius-card, 0);
  border: 1px solid var(--ai-border-light);
  background: var(--ai-bg-card);
}

@media (width <= 1200px) {
  .kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .charts-grid {
    grid-template-columns: 1fr;
  }
}

.chart-box {
  height: 260px;
  width: 100%;
}

.toolbar-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.status-pills {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.status-pill {
  border: 1px solid var(--ai-border-light);
  background: var(--ai-bg-faint);
  color: var(--ai-text-secondary);
  border-radius: 999px;
  padding: 5px 14px;
  font-size: 13px;
  cursor: pointer;
  transition: all var(--ai-motion-fast, 150ms) ease;
}

.status-pill.is-active {
  background: var(--ai-color-primary);
  color: var(--ai-text-on-primary);
  border-color: var(--ai-color-primary);
}

.audit-table {
  border-radius: 8px;
}

.trace-cell {
  display: flex;
  align-items: center;
  gap: 6px;
}

.trace-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.toolbar-card {
  margin-bottom: 16px;
}

.page-head-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.page-heading {
  font-size: 16px;
  font-weight: 600;
  color: var(--ai-text-primary);
  margin-right: 10px;
}

.page-sub {
  font-size: 12px;
  color: var(--ai-text-secondary);
}

@media (width <= 1024px) {
  .kpi-grid,
  .charts-grid {
    grid-template-columns: 1fr;
  }
}
</style>
