<template>
  <div class="ont-page tm-page">
    <header class="ont-header ont-card">
      <div>
        <h2 class="ont-title">业务对象 360° 浏览器</h2>
        <p class="ont-subtitle">受控行级权限下推 + 自动列级脱敏 + 关联对象栈式下钻与动作 Dry-Run</p>
      </div>
      <div class="ont-search-bar">
        <el-select v-model="selectedCode" placeholder="选择本体类" style="width: 190px" @change="loadObjects">
          <el-option v-for="c in flatClasses" :key="c.code" :label="`${c.name} (${c.code})`" :value="c.code" />
        </el-select>
        <el-input v-model="keyword" placeholder="关键词检索对象" clearable style="width: 220px" @keyup.enter="loadObjects" />
        <el-button class="ai-btn-primary" :icon="Search" :loading="loading" @click="loadObjects">检索对象</el-button>
      </div>
    </header>

    <div v-if="previewResult" class="ont-meta-bar ont-card">
      <span class="ont-pill is-base">数据源：{{ previewResult.sourceService }} / {{ previewResult.datasetOrTable }}</span>
      <span class="ont-pill">行权限：{{ previewResult.rowScopeApplied }}</span>
      <span class="ont-pill">脱敏规则：{{ (previewResult.maskRulesApplied || []).join(', ') || '默认护栏' }}</span>
      <el-tag v-if="previewResult.degraded" type="warning" round>降级：{{ previewResult.degradeReason }}</el-tag>
    </div>

    <section class="ont-card" v-loading="loading">
      <AiMobileCardList
        v-if="isMobile"
        :data="records"
        :loading="loading"
        empty-text="暂无可浏览的受控业务对象"
        :title-prop="row => (tableColumns.length ? row[tableColumns[0]] : '业务对象')"
        :fields="tableColumns.slice(1, 5).map(col => ({ label: col, prop: col }))"
        :row-actions="row => [{ key: 'detail', label: '360° 详情', tone: 'primary', handler: () => openObjectDrawer(row) }]"
        :show-pagination="false"
        @row-click="openObjectDrawer"
      />
      <el-table v-else :data="records" size="small" @row-click="openObjectDrawer">
        <template #empty><AiEmptyState compact description="暂无可浏览的受控业务对象" /></template>
        <el-table-column v-for="col in tableColumns" :key="col" :prop="col" :label="col" min-width="120" />
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click.stop="openObjectDrawer(row)">360° 详情</el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <!-- 抽屉内面包屑栈式下钻 -->
    <el-drawer v-model="drawerVisible" title="业务对象 360° 视图" size="560px" class="ont-drawer ai-glass-surface">
      <el-breadcrumb separator="/" class="ont-breadcrumb">
        <el-breadcrumb-item v-for="(item, idx) in breadcrumbStack" :key="idx">
          <a class="ont-crumb-link" @click="jumpBreadcrumb(idx)">{{ item.label }}</a>
        </el-breadcrumb-item>
      </el-breadcrumb>

      <template v-if="currentCrumb">
        <div class="ont-section-box">
          <h4>对象属性（已脱敏）</h4>
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item v-for="(val, key) in currentCrumb.record" :key="key" :label="key">
              {{ val }}
            </el-descriptions-item>
          </el-descriptions>
        </div>

        <div class="ont-section-box">
          <h4>关联对象下钻</h4>
          <div v-if="!Object.keys(relatedObjects).length" class="ont-muted">暂无关联对象</div>
          <div v-for="(rows, relClassCode) in relatedObjects" :key="relClassCode" class="ont-rel-group">
            <div class="ont-rel-title">{{ relClassCode }} ({{ rows.length }})</div>
            <div class="ont-chip-list">
              <el-button
                v-for="(r, rIdx) in rows"
                :key="rIdx"
                class="ai-btn-secondary"
                size="small"
                @click="drillInto(relClassCode, r)"
              >
                {{ Object.values(r)[0] || relClassCode }}
              </el-button>
            </div>
          </div>
        </div>

        <div class="ont-section-box">
          <h4>关联知识文档 / Wiki</h4>
          <div v-if="!semanticContext?.knowledgeBindings?.length" class="ont-muted">暂未绑定知识资产</div>
          <div v-else class="ont-chip-list">
            <span v-for="kb in semanticContext.knowledgeBindings" :key="kb.id" class="ont-pill">
              {{ kb.targetType }} #{{ kb.targetId }} (权重 {{ kb.bindingWeight }})
            </span>
          </div>
        </div>

        <div class="ont-section-box">
          <h4>可执行业务动作</h4>
          <div v-if="!semanticContext?.actions?.length" class="ont-muted">暂未绑定可执行动作</div>
          <div v-else class="ont-chip-list">
            <el-button
              v-for="act in semanticContext.actions"
              :key="act.id"
              class="ai-btn-primary"
              size="small"
              @click="triggerDryRun(act)"
            >
              {{ act.actionName }}
            </el-button>
          </div>
        </div>
      </template>
    </el-drawer>

    <!-- Dry-Run 预演弹窗 -->
    <el-dialog v-model="dryRunVisible" title="动作 Dry-Run 预演与安全校验" width="520px">
      <template v-if="dryRunResult">
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="动作名称">{{ dryRunResult.actionName }} ({{ dryRunResult.actionCode }})</el-descriptions-item>
          <el-descriptions-item label="执行目标">{{ dryRunResult.targetType }} : {{ dryRunResult.targetCode }}</el-descriptions-item>
          <el-descriptions-item label="权限校验">
            <el-tag :type="dryRunResult.permitted ? 'success' : 'danger'" round>
              {{ dryRunResult.permitted ? '已授权' : `缺少权限 ${dryRunResult.requiredPermCode}` }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="审批要求">
            {{ dryRunResult.requireApproval ? '需人工确认 (Human-in-the-Loop)' : '自动执行' }}
          </el-descriptions-item>
          <el-descriptions-item label="影响对象 ID">{{ (dryRunResult.affectedObjectIds || []).join(', ') }}</el-descriptions-item>
          <el-descriptions-item label="映射参数">
            <pre class="ont-pre">{{ JSON.stringify(dryRunResult.mappedParams || {}, null, 2) }}</pre>
          </el-descriptions-item>
        </el-descriptions>
      </template>
      <template #footer>
        <el-button class="ai-btn-secondary" @click="dryRunVisible = false">取消</el-button>
        <el-button
          class="ai-btn-primary"
          :disabled="!dryRunResult?.permitted"
          :loading="dispatching"
          @click="confirmDispatch"
        >
          确认执行并派发
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { Search } from '@element-plus/icons-vue';
import { notifyError, notifyInfo, notifySuccess } from '@web/shared/utils/notify';
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';
import { AiMobileCardList, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();
import {
  dispatchOntAction,
  dryRunOntAction,
  getOntClassTree,
  getSemanticContext,
  previewOntObjects
} from '@web/shared/src/api/ontology';

const router = useRouter();
const loading = ref(false);
const dispatching = ref(false);
const classTree = ref([]);
const selectedCode = ref('');
const keyword = ref('');
const previewResult = ref(null);
const semanticContext = ref(null);

const drawerVisible = ref(false);
const breadcrumbStack = ref([]);

const dryRunVisible = ref(false);
const dryRunResult = ref(null);
const pendingActionCode = ref('');

const flatClasses = computed(() => {
  const res = [];
  const walk = (nodes) => {
    for (const n of nodes || []) {
      res.push(n);
      if (n.children?.length) walk(n.children);
    }
  };
  walk(classTree.value);
  return res;
});

const records = computed(() => previewResult.value?.records || []);
const relatedObjects = computed(() => previewResult.value?.relatedObjects || {});
const tableColumns = computed(() => (records.value.length ? Object.keys(records.value[0]) : []));
const currentCrumb = computed(() => breadcrumbStack.value[breadcrumbStack.value.length - 1] || null);

async function init() {
  const res = await getOntClassTree();
  classTree.value = res.data || [];
  if (flatClasses.value.length) {
    selectedCode.value = flatClasses.value[0].code;
    await loadObjects();
  }
}

async function loadObjects() {
  if (!selectedCode.value) return;
  loading.value = true;
  try {
    const [ctxRes, prevRes] = await Promise.all([
      getSemanticContext(selectedCode.value),
      previewOntObjects(selectedCode.value, { keyword: keyword.value || null, expandRelations: true, depth: 2, pageNum: 1, pageSize: 20 })
    ]);
    semanticContext.value = ctxRes.data;
    previewResult.value = prevRes.data;
  } catch (err) {
    notifyError(err?.message || '加载业务对象失败');
  } finally {
    loading.value = false;
  }
}

function openObjectDrawer(row) {
  const firstVal = Object.values(row || {})[0] || selectedCode.value;
  breadcrumbStack.value = [{ classCode: selectedCode.value, label: `${selectedCode.value}:${firstVal}`, record: row }];
  drawerVisible.value = true;
}

async function drillInto(relClassCode, record) {
  const firstVal = Object.values(record || {})[0] || relClassCode;
  breadcrumbStack.value.push({ classCode: relClassCode, label: `${relClassCode}:${firstVal}`, record });
  try {
    const ctxRes = await getSemanticContext(relClassCode);
    semanticContext.value = ctxRes.data;
  } catch {
    // keep previous context if unavailable
  }
}

function jumpBreadcrumb(idx) {
  breadcrumbStack.value = breadcrumbStack.value.slice(0, idx + 1);
}

async function triggerDryRun(action) {
  const rec = currentCrumb.value?.record || {};
  const firstId = String(Object.values(rec)[0] || '');
  pendingActionCode.value = action.actionCode;
  try {
    const res = await dryRunOntAction(action.actionCode, { objectIds: firstId ? [firstId] : [], params: rec });
    dryRunResult.value = res.data;
    dryRunVisible.value = true;
  } catch (err) {
    notifyError(err?.message || 'Dry-Run 预演失败');
  }
}

async function confirmDispatch() {
  if (!pendingActionCode.value || !dryRunResult.value) return;
  dispatching.value = true;
  try {
    const res = await dispatchOntAction(pendingActionCode.value, {
      objectIds: dryRunResult.value.affectedObjectIds || [],
      params: dryRunResult.value.mappedParams || {},
      approved: true
    });
    dryRunVisible.value = false;
    const data = res.data;
    if (data?.status === 'PENDING_APPROVAL') {
      notifyInfo(data.message || '已进入人工审批队列');
    } else {
      notifySuccess(`已派发执行 (${data?.executionId || 'OK'})，即将跳转智能体工作台`);
      router.push('/agent/workbench');
    }
  } catch (err) {
    notifyError(err?.message || '动作派发失败');
  } finally {
    dispatching.value = false;
  }
}

onMounted(init);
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
  flex-wrap: wrap;
  gap: 12px;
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

.ont-search-bar {
  display: flex;
  gap: 8px;
  align-items: center;
}

.ont-meta-bar {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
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

.ont-breadcrumb {
  margin-bottom: 14px;
}

.ont-crumb-link {
  cursor: pointer;
  color: var(--ai-color-primary);
}

.ont-section-box {
  margin-bottom: 18px;
  padding: 12px;
  border-radius: 10px;
  background: var(--ai-bg-subtle);
}

.ont-section-box h4 {
  margin: 0 0 10px;
  font-size: 14px;
  color: var(--ai-text-primary);
}

.ont-chip-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.ont-rel-title {
  font-size: 12px;
  color: var(--ai-text-secondary);
  margin-bottom: 6px;
}

.ont-muted {
  font-size: 12px;
  color: var(--ai-text-faint);
}

.ont-pre {
  margin: 0;
  font-size: 12px;
  max-height: 160px;
  overflow: auto;
}

@media (max-width: 767.98px) {
  .ont-header {
    flex-direction: column;
    align-items: stretch;
    gap: 12px;
  }
  .ont-search-bar {
    display: flex;
    flex-direction: column;
    gap: 8px;
    width: 100%;
  }
  .ont-search-bar :deep(.el-select),
  .ont-search-bar :deep(.el-input),
  .ont-search-bar :deep(.el-button) {
    width: 100% !important;
    margin-left: 0;
  }
  .ont-drawer.el-drawer {
    width: 100vw !important; /* NOSONAR S9423 EP 内联宽度覆写 */
    max-width: 100vw !important;
  }
}
</style>
