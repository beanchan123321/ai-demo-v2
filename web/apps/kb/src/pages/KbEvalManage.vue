<template>
  <div class="ai-page tm-page">
    <el-card
      shadow="never"
      class="toolbar-card tm-card ai-card-tech"
    >
      <div class="page-head-row">
        <div>
          <span class="page-heading">RAG 黄金评测集与回归对比</span>
          <span class="page-sub">维护标准问与期望命中文档/关键词，一键跑批并对比 Hit Rate@5</span>
        </div>
        <div class="ai-filter-actions">
          <el-select
            v-model="selectedKbId"
            placeholder="选择知识库空间"
            style="width: 220px"
            @change="loadAll"
          >
            <el-option
              v-for="b in bases"
              :key="b.id"
              :label="b.name"
              :value="b.id"
            />
          </el-select>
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
          <el-button
            type="primary"
            class="ai-btn-primary"
            :loading="running"
            :disabled="!selectedKbId || cases.length === 0"
            @click="onRunEval"
          >
            一键跑测
          </el-button>
        </div>
      </div>
    </el-card>

    <el-skeleton
      v-if="loading && !ready"
      :rows="6"
      animated
      class="eval-skeleton"
    />

    <template v-else>
      <el-card
        shadow="never"
        class="ai-panel eval-section"
      >
        <template #header>
          <div class="section-head">
            <span>黄金评测用例（{{ cases.length }}）</span>
            <el-button
              type="primary"
              size="small"
              class="ai-btn-primary"
              :disabled="!selectedKbId"
              @click="openCaseDialog()"
            >
              新增用例
            </el-button>
          </div>
        </template>

        <el-table
          :data="cases"
          stripe
        >
          <el-table-column
            prop="question"
            label="评测问题"
            min-width="260"
            show-overflow-tooltip
          />
          <el-table-column
            label="期望命中文档 ID"
            min-width="180"
          >
            <template #default="{ row }">
              <span class="ai-kpi-num">{{ row.expectedDocIds || '[]' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="期望关键词"
            min-width="180"
          >
            <template #default="{ row }">
              <span>{{ row.expectedKeywords || '[]' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="状态"
            width="90"
            align="center"
          >
            <template #default="{ row }">
              <el-tag
                size="small"
                :type="row.enabled ? 'success' : 'info'"
              >
                {{ row.enabled ? '启用' : '停用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="150"
            align="center"
          >
            <template #default="{ row }">
              <div class="ai-table-actions">
                <el-button
                  class="ai-btn-ghost ai-btn-ghost--primary"
                  @click="openCaseDialog(row)"
                >
                  编辑
                </el-button>
                <el-button
                  class="ai-btn-ghost ai-btn-ghost--danger"
                  @click="onDeleteCase(row)"
                >
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </el-card>

      <el-card
        shadow="never"
        class="ai-panel"
      >
        <template #header>
          <div class="section-head">
            <span>历史评测记录（勾选任意两次进行回归对比）</span>
            <el-button
              type="primary"
              size="small"
              class="ai-btn-primary"
              :disabled="selectedRuns.length !== 2"
              @click="onCompare"
            >
              对比选中记录 ({{ selectedRuns.length }}/2)
            </el-button>
          </div>
        </template>

        <el-table
          :data="runs"
          stripe
          @selection-change="onSelectionChange"
        >
          <el-table-column
            type="selection"
            width="48"
          />
          <el-table-column
            prop="id"
            label="运行 ID"
            width="185"
          >
            <template #default="{ row }">
              <span class="ai-kpi-num">{{ row.id }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="用例数"
            width="85"
            align="center"
          >
            <template #default="{ row }">
              <span class="ai-kpi-num">{{ row.totalCases }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="Hit Rate@5"
            width="125"
            align="right"
          >
            <template #default="{ row }">
              <span class="ai-kpi-num">{{ formatPercent(row.hitRateAt5) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="关键词命中率"
            width="125"
            align="right"
          >
            <template #default="{ row }">
              <span class="ai-kpi-num">{{ formatPercent(row.keywordHitRate) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="平均耗时"
            width="110"
            align="right"
          >
            <template #default="{ row }">
              <span class="ai-kpi-num">{{ row.avgLatencyMs }} ms</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="configSnapshotJson"
            label="参数快照"
            min-width="240"
            show-overflow-tooltip
          />
          <el-table-column
            prop="createdAt"
            label="执行时间"
            width="175"
          >
            <template #default="{ row }">
              <span class="ai-kpi-num">{{ formatDateTime(row.createdAt) }}</span>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </template>

    <el-dialog
      v-model="caseDialog.visible"
      :title="caseDialog.id ? '编辑评测用例' : '新增评测用例'"
      width="520px"
    >
      <el-form
        ref="caseFormRef"
        :model="caseDialog.form"
        :rules="caseRules"
        label-width="110px"
      >
        <el-form-item
          label="评测问题"
          prop="question"
        >
          <el-input
            v-model="caseDialog.form.question"
            type="textarea"
            :rows="2"
            placeholder="例如：员工差旅报销标准是多少？"
          />
        </el-form-item>
        <el-form-item label="期望文档 ID">
          <el-input
            v-model="caseDialog.form.expectedDocIdsText"
            placeholder="多个 ID 用英文逗号分隔，如：101, 102"
          />
        </el-form-item>
        <el-form-item label="期望关键词">
          <el-input
            v-model="caseDialog.form.expectedKeywordsText"
            placeholder="多个关键词用英文逗号分隔，如：差旅, 报销"
          />
        </el-form-item>
        <el-form-item label="是否启用">
          <el-switch v-model="caseDialog.form.enabled" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button
          class="ai-btn-ghost"
          @click="caseDialog.visible = false"
        >
          取消
        </el-button>
        <el-button
          type="primary"
          class="ai-btn-primary"
          :loading="savingCase"
          @click="saveCase"
        >
          保存
        </el-button>
      </template>
    </el-dialog>

    <el-drawer
      v-model="compareDrawer.visible"
      title="RAG 评测回归对比"
      size="620px"
      class="ai-glass-drawer"
    >
      <div
        v-if="compareDrawer.data"
        class="compare-wrap"
      >
        <div class="compare-kpi-grid">
          <div class="compare-card">
            <div class="compare-label">
              Hit Rate@5 变化
            </div>
            <div
              class="compare-delta ai-kpi-num"
              :class="deltaClass(compareDrawer.data.hitRateDelta)"
            >
              {{ formatDeltaPercent(compareDrawer.data.hitRateDelta) }}
            </div>
          </div>
          <div class="compare-card">
            <div class="compare-label">
              关键词命中率变化
            </div>
            <div
              class="compare-delta ai-kpi-num"
              :class="deltaClass(compareDrawer.data.keywordHitRateDelta)"
            >
              {{ formatDeltaPercent(compareDrawer.data.keywordHitRateDelta) }}
            </div>
          </div>
          <div class="compare-card">
            <div class="compare-label">
              平均耗时变化
            </div>
            <div
              class="compare-delta ai-kpi-num"
              :class="deltaClass(-(compareDrawer.data.latencyDeltaMs || 0))"
            >
              {{ compareDrawer.data.latencyDeltaMs > 0 ? '+' : '' }}{{ compareDrawer.data.latencyDeltaMs }} ms
            </div>
          </div>
        </div>

        <el-descriptions
          :column="1"
          border
          class="snapshot-desc"
        >
          <el-descriptions-item label="基准运行 (旧)">
            <div>ID: <span class="ai-kpi-num">{{ compareDrawer.data.baseRun?.id }}</span></div>
            <pre class="snapshot-pre">{{ compareDrawer.data.baseRun?.configSnapshotJson }}</pre>
          </el-descriptions-item>
          <el-descriptions-item label="目标运行 (新)">
            <div>ID: <span class="ai-kpi-num">{{ compareDrawer.data.targetRun?.id }}</span></div>
            <pre class="snapshot-pre">{{ compareDrawer.data.targetRun?.configSnapshotJson }}</pre>
          </el-descriptions-item>
        </el-descriptions>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue';
import { ElNotification } from 'element-plus';
import { Refresh } from '@element-plus/icons-vue';
import {
  compareEvalRuns,
  createEvalCase,
  deleteEvalCase,
  getKbBasePage,
  listEvalCases,
  listEvalRuns,
  runEval,
  updateEvalCase
} from '@web/shared/src/api/kb/index.js';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { useRefreshSpin } from '@web/shared/utils/formUX';
import { confirmDanger, notifySuccess } from '@web/shared/utils/notify';

const bases = ref([]);
const selectedKbId = ref(null);
const cases = ref([]);
const runs = ref([]);
const selectedRuns = ref([]);
const loading = ref(false);
const running = ref(false);
const savingCase = ref(false);
const ready = ref(false);
const caseFormRef = ref(null);

const { spinning, trigger: triggerSpin } = useRefreshSpin();

const caseDialog = reactive({
  visible: false,
  id: null,
  form: {
    question: '',
    expectedDocIdsText: '',
    expectedKeywordsText: '',
    enabled: true
  }
});

const caseRules = {
  question: [{ required: true, message: '请输入评测问题', trigger: 'blur' }]
};

const compareDrawer = reactive({
  visible: false,
  data: null
});

function formatPercent(val) {
  return `${(Number(val || 0) * 100).toFixed(1)}%`;
}

function formatDeltaPercent(val) {
  const n = Number(val || 0) * 100;
  return `${n > 0 ? '+' : ''}${n.toFixed(1)}%`;
}

function deltaClass(val) {
  const n = Number(val || 0);
  if (n > 0) return 'is-up';
  if (n < 0) return 'is-down';
  return '';
}

function parseList(text) {
  return String(text || '')
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean);
}

async function loadBases() {
  const res = await getKbBasePage({ pageNum: 1, pageSize: 100 });
  bases.value = res.data?.records || [];
  if (!selectedKbId.value && bases.value.length > 0) {
    selectedKbId.value = bases.value[0].id;
  }
}

async function loadAll() {
  if (!selectedKbId.value) return;
  loading.value = true;
  try {
    const [cRes, rRes] = await Promise.all([
      listEvalCases({ kbId: selectedKbId.value }),
      listEvalRuns({ kbId: selectedKbId.value })
    ]);
    cases.value = cRes.data || [];
    runs.value = rRes.data || [];
    ready.value = true;
  } finally {
    loading.value = false;
  }
}

function onRefresh() {
  triggerSpin();
  loadAll();
}

function parseJsonArray(raw) {
  if (!raw) return [];
  try {
    const arr = JSON.parse(raw);
    return Array.isArray(arr) ? arr : [];
  } catch {
    return [];
  }
}

function openCaseDialog(row) {
  caseDialog.id = row?.id || null;
  const docIds = parseJsonArray(row?.expectedDocIds);
  const kws = parseJsonArray(row?.expectedKeywords);
  caseDialog.form = {
    question: row?.question || '',
    expectedDocIdsText: docIds.join(', '),
    expectedKeywordsText: kws.join(', '),
    enabled: row ? Boolean(row.enabled) : true
  };
  caseDialog.visible = true;
}

async function saveCase() {
  await caseFormRef.value.validate();
  savingCase.value = true;
  try {
    const payload = {
      kbId: selectedKbId.value,
      question: caseDialog.form.question.trim(),
      expectedDocIds: parseList(caseDialog.form.expectedDocIdsText).map(Number).filter((n) => !Number.isNaN(n)),
      expectedKeywords: parseList(caseDialog.form.expectedKeywordsText),
      enabled: caseDialog.form.enabled
    };
    if (caseDialog.id) {
      await updateEvalCase(caseDialog.id, payload);
      notifySuccess('用例已更新');
    } else {
      await createEvalCase(payload);
      notifySuccess('用例已创建');
    }
    caseDialog.visible = false;
    await loadAll();
  } finally {
    savingCase.value = false;
  }
}

async function onDeleteCase(row) {
  await confirmDanger({ title: '删除评测用例', targetName: row.question });
  await deleteEvalCase(row.id);
  notifySuccess('已删除');
  await loadAll();
}

async function onRunEval() {
  running.value = true;
  try {
    const res = await runEval(selectedKbId.value);
    const run = res.data || {};
    ElNotification({
      title: 'RAG 黄金评测完成',
      message: `Hit Rate@5: ${formatPercent(run.hitRateAt5)} · 关键词命中: ${formatPercent(run.keywordHitRate)} · 平均耗时: ${run.avgLatencyMs} ms`,
      type: 'success'
    });
    await loadAll();
  } finally {
    running.value = false;
  }
}

function onSelectionChange(rows) {
  selectedRuns.value = rows || [];
}

async function onCompare() {
  if (selectedRuns.value.length !== 2) return;
  const sorted = [...selectedRuns.value].sort((a, b) => Number(a.id) - Number(b.id));
  const res = await compareEvalRuns({ baseRunId: sorted[0].id, targetRunId: sorted[1].id });
  compareDrawer.data = res.data;
  compareDrawer.visible = true;
}

onMounted(async () => {
  await loadBases();
  await loadAll();
});
</script>

<style scoped>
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

.eval-skeleton {
  padding: 20px;
  border-radius: 14px;
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-light);
}

.ai-panel {
  border-radius: 14px;
  border: 1px solid var(--ai-border-light);
  background: var(--ai-bg-card);
}

.eval-section {
  margin-bottom: 16px;
}

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.compare-kpi-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.compare-card {
  padding: 14px;
  border-radius: 10px;
  background: var(--ai-bg-faint);
  border: 1px solid var(--ai-border-light);
}

.compare-label {
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.compare-delta {
  margin-top: 6px;
  font-size: 20px;
  font-weight: 700;
}

.compare-delta.is-up {
  color: var(--el-color-success);
}

.compare-delta.is-down {
  color: var(--el-color-danger);
}

.snapshot-pre {
  margin: 6px 0 0;
  white-space: pre-wrap;
  word-break: break-all;
  font-size: 12px;
}
</style>
