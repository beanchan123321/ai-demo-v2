<template>
  <div class="sync-container tm-page">
    <!-- 搜索栏 -->
    <el-card class="search-card tm-card" shadow="never">
      <el-form :model="searchForm" inline class="filter-bar filter-bar--form" @submit.prevent>
        <el-form-item label="关键词">
          <el-input
            v-model="searchForm.keyword"
            placeholder="搜索任务名称"
            clearable
            style="width: 220px"
            @keyup.enter="handleSearch"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-select filterable v-model="searchForm.status" placeholder="全部状态" clearable style="width: 120px">
            <el-option label="同步中" value="running" />
            <el-option label="同步中(BATCH)" value="syncing" />
            <el-option label="已完成" value="completed" />
            <el-option label="已停止" value="stopped" />
            <el-option label="异常" value="error" />
          </el-select>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 表格 -->
    <el-card shadow="never" class="table-card tm-card">
      <div class="action-bar">
        <el-button type="primary" @click="handleAdd" v-if="hasPermission('warehouse:sync:manage')">
          <el-icon><Plus /></el-icon>新建同步任务
        </el-button>
        <el-button
          :icon="VideoPlay"
          :loading="restartAllLoading"
          @click="handleRestartAllCdc"
          v-if="hasPermission('warehouse:sync:manage')"
        >
          重启全部 CDC
        </el-button>
      </div>

      <div v-if="loading" class="ai-topbar-progress" />
      <AiMobileCardList
        v-if="isMobile"
        :data="filteredData"
        :loading="loading"
        empty-text="暂无同步任务"
        title-prop="name"
        :status-prop="row => ({ label: statusLabel(row.status), type: statusTagType(row.status) || 'info' })"
        :fields="[
          { label: '数据源', prop: 'sourceDatasourceName' },
          { label: '源表 → 目标表', formatter: row => `${row.sourceTable || '-'} → ${row.targetTable || '-'}` },
          { label: '同步模式', formatter: row => (row.syncMode === 'cdc' ? 'CDC实时' : '定时批量') },
          { label: '已同步行数', prop: 'syncCount' }
        ]"
        :row-actions="row => [
          { key: 'toggle', label: isTaskActive(row) ? '停止' : '启动', visible: hasPermission('warehouse:sync:manage'), loading: !!togglingMap[row.id], disabled: !!togglingMap[row.id], handler: () => handleToggleTask(row, !isTaskActive(row)) },
          { key: 'edit', label: '编辑', tone: 'primary', visible: hasPermission('warehouse:sync:manage'), disabled: deletingId === row.id, handler: () => handleEdit(row) },
          { key: 'delete', label: '删除', danger: true, visible: hasPermission('warehouse:sync:manage'), loading: deletingId === row.id, handler: () => handleDelete(row) }
        ]"
        :page-num="pageParams.pageNum"
        :page-size="pageParams.pageSize"
        :total="Number(total) || 0"
        @update:page-num="val => { pageParams.pageNum = val; handleCurrentChange(val); }"
      />
      <el-table v-else :data="filteredData" class="tm-table ai-table" :class="{ 'ai-table-refreshing': loading }" :row-class-name="syncRowClassName">
        <template #empty>
          <AiEmptyState compact description="暂无同步任务" />
        </template>
        <el-table-column prop="name" label="任务名称" min-width="160" show-overflow-tooltip />
        <el-table-column prop="sourceDatasourceName" label="数据源" min-width="120" show-overflow-tooltip />
        <el-table-column prop="sourceTable" label="源表" min-width="140" show-overflow-tooltip />
        <el-table-column prop="targetTable" label="目标表(Doris)" min-width="140" show-overflow-tooltip />
        <el-table-column prop="syncMode" label="同步模式" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.syncMode === 'cdc' ? 'success' : 'warning'" size="small">
              {{ row.syncMode === 'cdc' ? 'CDC实时' : '定时批量' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" size="small">{{ statusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        
        <el-table-column label="启用" width="120" align="center">
          <template #default="{ row }">
            <div class="toggle-cell" :class="{ 'is-busy': !!togglingMap[row.id] }">
              <el-switch
                v-if="hasPermission('warehouse:sync:manage')"
                :model-value="isTaskActive(row)"
                :loading="!!togglingMap[row.id]"
                :disabled="!!togglingMap[row.id]"
                @change="val => handleToggleTask(row, val)"
              />
              <span v-if="togglingMap[row.id]" class="toggle-busy-text">
                <el-icon class="is-loading"><Loading /></el-icon>
                {{ togglingMap[row.id] === 'starting' ? '启动中' : '停止中' }}
              </span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="syncCount" label="已同步行数" width="120" align="right" />
        <el-table-column
          prop="lastSyncTime"
          label="最近同步"
          width="170"
          :formatter="row => formatDateTime(row.lastSyncTime)"
        />
        <el-table-column label="操作" width="130" fixed="right" align="center" class-name="tm-op-cell">
          <template #default="{ row }">
            
            <el-button link type="primary" :disabled="deletingId === row.id" @click="handleEdit(row)" v-if="hasPermission('warehouse:sync:manage')"
              >编辑</el-button>
            <el-button
              link
              type="danger"
              :loading="deletingId === row.id"
              @click="handleDelete(row)"
              v-if="hasPermission('warehouse:sync:manage')"
              >删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div v-if="!isMobile" class="pagination-wrapper tm-pagination">
        <el-pagination
          v-model:current-page="pageParams.pageNum"
          v-model:page-size="pageParams.pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="Number(total) || 0"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="handleSizeChange"
          @current-change="handleCurrentChange"
        />
      </div>
    </el-card>

    <!-- 新建/编辑同步任务弹窗 -->
    <el-drawer
      v-model="createDialogVisible"
      :title="isEditMode ? '编辑同步任务' : '新建同步任务'" size="min(94vw, 880px)"
      destroy-on-close
      @closed="resetCreateForm"
     class="ai-drawer">
      <el-form
        @submit.prevent
        ref="createFormRef"
        :model="createForm"
        :rules="createRules"
        label-width="110px"
        label-position="top"
      >
        <el-form-item label="任务名称" prop="name">
          <el-input v-model="createForm.name" placeholder="请输入任务名称" maxlength="200" show-word-limit />
        </el-form-item>
        <el-form-item label="源数据源" prop="sourceDatasourceId">
          <el-select
            v-model="createForm.sourceDatasourceId"
            placeholder="选择数据源"
            style="width: 100%"
            @change="handleSourceDsChange"
          >
            <el-option v-for="ds in datasourceList" :key="ds.id" :label="`${ds.name} (${ds.type})`" :value="ds.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="源数据表" prop="sourceTable">
          
          <el-select
            v-model="createForm.sourceTable"
            placeholder="选择源表"
            filterable
            style="width: 100%"
            :loading="tableOptionsLoading"
            @change="handleSourceTableChange"
          >
            <el-option
              v-for="t in sourceTableList"
              :key="t.tableName"
              :label="`${t.tableName}${t.comment ? ' - ' + t.comment : ''}`"
              :value="t.tableName"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="目标表(Doris)" prop="targetTable">
          <el-input
            v-model="createForm.targetTable"
            placeholder="Doris 目标表名，如 datahub.my_table"
            maxlength="200"
          />
          <div class="form-hint">选择源表后自动填充，可手动修改</div>
        </el-form-item>
        <el-form-item label="同步模式" prop="syncMode">
          <el-radio-group v-model="createForm.syncMode">
            <el-radio-button value="cdc">CDC 实时同步</el-radio-button>
            <el-radio-button value="batch">定时批量同步</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="Cron 表达式" prop="cronExpression" v-if="createForm.syncMode === 'batch'">
          
          <el-input
            v-model="createForm.cronExpression"
            placeholder="如: 0 0 2 * * ? (每天凌晨2点)"
            maxlength="100"
            show-word-limit
          />
        </el-form-item>

        <el-form-item label="同步字段与脱敏策略" v-if="createForm.sourceDatasourceId && createForm.sourceTable">
          <ColumnPolicyTable
            v-model:rows="columnPolicyRows"
            v-model:schema-change-policy="createForm.schemaChangePolicy"
            :loading="columnMetaLoading"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="createLoading" @click="handleCreateOrUpdate">{{
          isEditMode ? '保存' : '创建'
        }}</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onUnmounted, watch } from 'vue';
import { Plus, VideoPlay, Loading } from '@element-plus/icons-vue';
import { ElMessageBox } from 'element-plus';
import { AiMobileCardList, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();
import { notifySuccess, notifyError, notifyWarning, notifyInfo } from '@web/shared/utils/notify';
import {
  getSyncTaskPage,
  createSyncTask,
  updateSyncTask,
  startSyncTask,
  stopSyncTask,
  deleteSyncTask,
  getDatasourcePage,
  getDatasourceTables,
  getSyncSourceColumns,
  restartAllCdcTasks,
  getCdcRestartBatch
} from '@web/shared/src/api/warehouse';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';
import ColumnPolicyTable from './components/ColumnPolicyTable.vue';
import { hasPermission, ensurePermission } from '@web/shared/src/utils/permission';

const searchForm = reactive({ keyword: '', status: undefined });
const pageParams = reactive({ pageNum: 1, pageSize: 10 });
const total = ref(0);
const tableData = ref([]);
const loading = ref(false);
// 启停忙碌态按任务 ID 记录（不挂在行对象上）：轮询 fetchData 会整体替换 tableData，
// 若状态挂在 row 上会在请求未完成时丢失，导致开关重新可点、重复触发启停
const togglingMap = reactive({});

// 前端状态过滤（后端暂不支持 status 参数）
const filteredData = computed(() => {
  if (!searchForm.status) return tableData.value;
  return tableData.value.filter(r => r.status === searchForm.status);
});

function statusTagType(status) {
  return { running: '', syncing: 'warning', completed: 'success', stopped: 'info', error: 'danger' }[status] || 'info';
}
function statusLabel(status) {
  return (
    { running: '同步中', syncing: '同步中', completed: '已完成', stopped: '已停止', error: '异常' }[status] || status
  );
}

async function fetchData(silent = false) {
  if (!silent) loading.value = true;
  try {
    const res = await getSyncTaskPage({
      pageNum: pageParams.pageNum,
      pageSize: pageParams.pageSize,
      keyword: searchForm.keyword || undefined
    });
    tableData.value = res.data?.records || [];
    total.value = Number(res.data?.total) || 0;

    // 有活跃任务时启动轮询，否则停止
    const hasActive = tableData.value.some(r => r.status === 'syncing' || r.status === 'running');
    if (hasActive && !pollTimer) {
      startPolling();
    } else if (!hasActive && pollTimer) {
      stopPolling();
    }
  } catch (e) {
    console.error(e);
  } finally {
    if (!silent) loading.value = false;
  }
}

// ── 自动轮询 ──────────────────────────────────
let pollTimer = null;
function startPolling() {
  if (pollTimer) return;
  pollTimer = setInterval(() => fetchData(true), 5000);
}
function stopPolling() {
  if (pollTimer) {
    clearInterval(pollTimer);
    pollTimer = null;
  }
}

function handleSearch() {
  pageParams.pageNum = 1;
  fetchData();
}

let filterTimer = null;
watch(
  () => ({ ...searchForm }),
  () => {
    clearTimeout(filterTimer);
    filterTimer = setTimeout(() => {
      pageParams.pageNum = 1;
      fetchData();
    }, 300);
  },
  { deep: true }
);

onUnmounted(() => {
  clearTimeout(filterTimer);
});
function handleCurrentChange(v) {
  pageParams.pageNum = v;
  fetchData();
}
function handleSizeChange(v) {
  pageParams.pageSize = v;
  pageParams.pageNum = 1;
  fetchData();
}

// ── 新建/编辑同步任务 ──────────────────────────────────
const createDialogVisible = ref(false);
const createLoading = ref(false);
const createFormRef = ref(null);
const datasourceList = ref([]);
const sourceTableList = ref([]);
const tableOptionsLoading = ref(false);
const isEditMode = ref(false);
const editingId = ref(null);
const editingOriginalStatus = ref('');
const restartAllLoading = ref(false);
const columnMetaLoading = ref(false);
const columnPolicyRows = ref([]);

const createForm = reactive({
  name: '',
  sourceDatasourceId: null,
  sourceTable: '',
  targetTable: '',
  syncMode: 'cdc',
  cronExpression: '',
  schemaChangePolicy: 'WHITELIST'
});

const createRules = {
  name: [{ required: true, message: '请输入任务名称', trigger: 'blur' }],
  sourceDatasourceId: [{ required: true, message: '请选择源数据源', trigger: 'change' }],
  sourceTable: [{ required: true, message: '请选择源数据表', trigger: 'change' }],
  targetTable: [{ required: true, message: '请输入目标表名', trigger: 'blur' }],
  syncMode: [{ required: true, message: '请选择同步模式', trigger: 'change' }],
  cronExpression: [
    {
      // batch 模式必填（留空会被调度器静默跳过）且须为 6 位 cron（秒 分 时 日 月 周）
      validator: (rule, value, callback) => {
        if (createForm.syncMode !== 'batch') {
          callback();
          return;
        }
        if (!value || !value.trim()) {
          callback(new Error('定时批量同步必须填写 Cron 表达式'));
          return;
        }
        if (value.trim().split(/\s+/).length !== 6) {
          callback(new Error('Cron 表达式非法（应为 6 位：秒 分 时 日 月 周，如 0 0 2 * * ?）'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ]
};

// 同步任务仅支持 JDBC 类数据源（API/Doris 不能作为同步源）
const SYNC_SOURCE_TYPES = new Set(['mysql', 'postgresql', 'opengauss']);

async function handleAdd() {
  if (!ensurePermission('warehouse:sync:manage')) return;
  isEditMode.value = false;
  editingId.value = null;
  createDialogVisible.value = true;
  try {
    const res = await getDatasourcePage({ pageNum: 1, pageSize: 100 });
    datasourceList.value = (res.data?.records || []).filter(ds => SYNC_SOURCE_TYPES.has(ds.type));
  } catch (e) {
    console.error(e);
  }
}

async function handleEdit(row) {
  if (!ensurePermission('warehouse:sync:manage')) return;
  isEditMode.value = true;
  editingId.value = row.id;
  editingOriginalStatus.value = row.status || '';
  createDialogVisible.value = true;
  try {
    const res = await getDatasourcePage({ pageNum: 1, pageSize: 100 });
    datasourceList.value = (res.data?.records || []).filter(ds => SYNC_SOURCE_TYPES.has(ds.type));
    if (row.sourceDatasourceId) {
      tableOptionsLoading.value = true;
      try {
        const tableRes = await getDatasourceTables(row.sourceDatasourceId);
        sourceTableList.value = tableRes.data || [];
      } finally {
        tableOptionsLoading.value = false;
      }
    }
    // 填充表单
    createForm.name = row.name;
    createForm.sourceDatasourceId = row.sourceDatasourceId;
    createForm.sourceTable = row.sourceTable;
    createForm.targetTable = row.targetTable;
    createForm.syncMode = row.syncMode;
    createForm.cronExpression = row.cronExpression || '';
    createForm.schemaChangePolicy = row.schemaChangePolicy || 'WHITELIST';
    await loadSourceColumnPolicies(row.sourceDatasourceId, row.sourceTable, row.columnPolicies, row.excludeColumns);
  } catch (e) {
    console.error(e);
  }
}

async function loadSourceColumnPolicies(datasourceId, tableName, savedPolicies = [], legacyExcludeColumns = []) {
  if (!datasourceId || !tableName) {
    columnPolicyRows.value = [];
    return;
  }
  columnMetaLoading.value = true;
  try {
    const res = await getSyncSourceColumns({
      datasourceId,
      tableName,
      targetTable: createForm.targetTable || undefined,
      syncMode: createForm.syncMode
    });
    const cols = res.data?.columns || [];
    const savedMap = new Map();
    for (const p of savedPolicies || []) {
      if (p?.columnName) savedMap.set(p.columnName.toLowerCase(), p);
    }
    const legacyExcludedSet = new Set((legacyExcludeColumns || []).map(c => String(c).toLowerCase()));
    columnPolicyRows.value = cols.map(col => {
      const saved = savedMap.get(col.columnName.toLowerCase());
      let action = col.recommendedAction || 'SYNC';
      let maskRule = null;
      if (col.primaryKey) {
        action = 'SYNC';
      } else if (saved) {
        action = saved.action || 'SYNC';
        maskRule = saved.maskRule || null;
      } else if (savedPolicies && savedPolicies.length === 0 && legacyExcludedSet.has(col.columnName.toLowerCase())) {
        action = 'EXCLUDE';
      }
      return {
        ...col,
        action,
        maskRule
      };
    });
  } catch (e) {
    console.error(e);
    columnPolicyRows.value = [];
  } finally {
    columnMetaLoading.value = false;
  }
}

async function handleSourceDsChange(dsId) {
  createForm.sourceTable = '';
  createForm.targetTable = '';
  sourceTableList.value = [];
  columnPolicyRows.value = [];
  if (!dsId) return;
  tableOptionsLoading.value = true;
  try {
    const res = await getDatasourceTables(dsId);
    sourceTableList.value = res.data || [];
  } catch (e) {
    console.error(e);
  } finally {
    tableOptionsLoading.value = false;
  }
}

function handleSourceTableChange(tableName) {
  if (tableName) {
    createForm.targetTable = `datahub.${tableName}`;
    loadSourceColumnPolicies(createForm.sourceDatasourceId, tableName);
  } else {
    columnPolicyRows.value = [];
  }
}

function resetCreateForm() {
  createForm.name = '';
  createForm.sourceDatasourceId = null;
  createForm.sourceTable = '';
  createForm.targetTable = '';
  createForm.syncMode = 'cdc';
  createForm.cronExpression = '';
  createForm.schemaChangePolicy = 'WHITELIST';
  sourceTableList.value = [];
  columnPolicyRows.value = [];
  isEditMode.value = false;
  editingId.value = null;
  editingOriginalStatus.value = '';
}

async function handleCreateOrUpdate() {
  // 校验失败时 validate() 会 reject 字段错误对象，须在此消化，避免冒泡到全局错误页
  const valid = await createFormRef.value.validate().catch(() => false);
  if (!valid) return;

  if (isEditMode.value && (editingOriginalStatus.value === 'running' || editingOriginalStatus.value === 'syncing')) {
    try {
      await ElMessageBox.confirm(
        '修改字段同步与脱敏策略后，保存将自动重启同步作业以生效（新规则仅作用于重启后的全量/增量写入，已落库历史数据不会自动回溯脱敏）。是否继续保存？',
        '重启生效确认',
        { confirmButtonText: '确认保存并重启', cancelButtonText: '取消', type: 'info' }
      );
    } catch {
      return;
    }
  }

  createLoading.value = true;
  try {
    const columnPolicies = columnPolicyRows.value.map(r => ({
      columnName: r.columnName,
      action: r.primaryKey ? 'SYNC' : r.action,
      maskRule: r.action === 'MASK' ? r.maskRule || r.recommendedMaskRule || 'PHONE_MASK' : null,
      sensitiveLevel: r.sensitiveLevel || 'NONE',
      sensitiveTag: r.sensitiveTag || null
    }));
    const payload = {
      name: createForm.name,
      sourceDatasourceId: createForm.sourceDatasourceId,
      sourceTable: createForm.sourceTable,
      targetTable: createForm.targetTable,
      syncMode: createForm.syncMode,
      cronExpression: createForm.syncMode === 'batch' ? createForm.cronExpression : undefined,
      schemaChangePolicy: createForm.schemaChangePolicy,
      columnPolicies
    };
    if (isEditMode.value) {
      await updateSyncTask(editingId.value, payload);
      notifySuccess('同步任务已保存，并自动按新配置重新同步（含表结构变化检查）');
    } else {
      await createSyncTask(payload);
      notifySuccess('同步任务创建成功');
    }
    createDialogVisible.value = false;
    fetchData();
  } catch (e) {
    console.error(e);
  } finally {
    createLoading.value = false;
  }
}

// ── 重启全部 CDC ──────────────────────────────────
let cdcBatchTimer = null;
async function handleRestartAllCdc() {
  if (!ensurePermission('warehouse:sync:manage')) return;
  restartAllLoading.value = true;
  try {
    const res = await restartAllCdcTasks();
    const batchId = res.data?.batchId;
    if (!batchId) throw new Error('服务未返回批次编号');
    notifyInfo(`CDC 批量重启已提交，批次 ${batchId}；页面将自动跟踪进度`);
    await pollCdcRestartBatch(batchId);
  } catch (e) {
    console.error(e);
    notifyError(e.response?.data?.message || '提交 CDC 重启批次失败');
    restartAllLoading.value = false;
  }
}

async function pollCdcRestartBatch(batchId) {
  try {
    const res = await getCdcRestartBatch(batchId);
    const batch = res.data || {};
    fetchData(true);
    if (['SUCCEEDED', 'COMPLETED_WITH_ERRORS', 'FAILED'].includes(batch.status)) {
      restartAllLoading.value = false;
      const msg = `CDC 批次${batch.status === 'SUCCEEDED' ? '完成' : '结束但有异常'}：成功 ${batch.started || 0}/${batch.total || 0}，失败 ${batch.failed || 0}`;
      if (batch.failed > 0) notifyWarning(`${msg}；请查看任务列表错误信息`);
      else notifySuccess(msg);
      return;
    }
    cdcBatchTimer = setTimeout(() => pollCdcRestartBatch(batchId), 3000);
  } catch (e) {
    console.error(e);
    restartAllLoading.value = false;
    notifyError('无法继续查询 CDC 批次状态；请通过任务列表核对各任务状态');
  }
}

// ── 操作 ──────────────────────────────────────
function isTaskActive(row) {
  return row.status === 'running' || row.status === 'syncing';
}

// 启停进行中的行高亮（配合「启动中/停止中」动效，明确反馈且弱化二次点击）
function syncRowClassName({ row }) {
  return togglingMap[row.id] ? 'row-toggling' : '';
}

async function handleToggleTask(row, next) {
  if (!ensurePermission('warehouse:sync:manage')) return;
  // 同任务已有启停请求在途：直接忽略，避免快速连点重复下发
  if (togglingMap[row.id]) return;
  togglingMap[row.id] = next ? 'starting' : 'stopping';
  try {
    if (next) {
      await startSyncTask(row.id);
      notifySuccess('同步任务已启动');
    } else {
      await stopSyncTask(row.id);
      notifySuccess('同步任务已停止');
    }
  } catch (e) {
    console.error(e);
  } finally {
    try {
      // 以服务端状态为准：启动/停止失败时开关自动回弹，避免物化表页"先改 UI 后失败不回滚"的问题
      // 刷新完成前保持忙碌态，防止"请求已返回但列表还是旧状态"的瞬间被再次点击
      await fetchData(true);
    } finally {
      delete togglingMap[row.id];
    }
  }
}

// PRG-08 删除进行中按行 id 记录：行删除按钮自带转圈，同行编辑按钮禁点（confirm 关闭后置位）
const deletingId = ref(null);

function handleDelete(row) {
  if (!ensurePermission('warehouse:sync:manage')) return;
  ElMessageBox.confirm(`确定删除同步任务「${row.name}」？`, '提示', { type: 'warning' })
    .then(async () => {
      deletingId.value = row.id;
      try {
        await deleteSyncTask(row.id);
        notifySuccess('删除成功');
        fetchData();
      } catch (e) {
        console.error(e);
      } finally {
        deletingId.value = null;
      }
    })
    .catch(() => {});
}

onMounted(() => {
  fetchData();
});
onUnmounted(() => {
  stopPolling();
  if (cdcBatchTimer) clearTimeout(cdcBatchTimer);
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、操作列、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */

.toggle-cell {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
/* 忙碌态整格禁用指针事件，配合开关 disabled 双重防连点 */
.toggle-cell.is-busy {
  pointer-events: none;
}
.toggle-busy-text {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-size: 12px;
  color: var(--el-color-primary);
  white-space: nowrap;
  animation: toggle-busy-pulse 1.2s ease-in-out infinite;
}
:deep(.el-table .row-toggling > td.el-table__cell) {
  background: var(--ai-color-primary-tint);
}
:deep(.el-table .row-toggling > td.el-table__cell:first-child) {
  box-shadow: inset 2px 0 0 var(--el-color-primary);
}

.form-hint {
  margin-top: var(--ai-space-1);
  font-size: var(--ai-font-size-xs);
  color: var(--ai-text-secondary);
}
@keyframes toggle-busy-pulse {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.45;
  }
}
</style>
