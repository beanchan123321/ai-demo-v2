<!-- @AI-GEN:2026-11-23 [UPDATE] by [Codex] vue_developer - 数据同步列表页：Figma 60:2 骨架（无统计卡/AI栏），工具栏+表格+启用开关+新建弹窗 78:804（ADV-110） -->
<template>
  <div class="page-shell dw-page">
    <FilterBar
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
    >
      <el-form-item label="关键词">
        <el-input
          v-model="query.keyword"
          placeholder="搜索任务名称"
          clearable
          style="width: 220px"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="状态">
        <el-select
          v-model="query.status"
          placeholder="全部状态"
          clearable
          style="width: 120px"
        >
          <el-option
            v-for="item in statusOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </el-form-item>
    </FilterBar>

    <section class="panel-card table-card">
      <div class="table-toolbar">
        <el-button
          type="primary"
          @click="openCreate"
        >
          <el-icon>
            <Plus />
          </el-icon>
          <span>新建同步任务</span>
        </el-button>
        <el-button
          :loading="restartingAll"
          :disabled="restartingAll || !list.length"
          @click="handleRestartAll"
        >
          <el-icon v-if="!restartingAll">
            <RefreshRight />
          </el-icon>
          <span>重启全部 CDC</span>
        </el-button>
      </div>
      <div class="panel-card__body table-body">
        <div
          v-if="loading && !list.length"
          class="skeleton-list"
          aria-label="加载中"
        >
          <div
            v-for="index in 5"
            :key="index"
            class="skeleton-row shimmer"
          />
        </div>
        <el-table
          v-else
          v-loading="loading"
          :data="list"
          row-key="id"
          class="data-table"
          element-loading-text="加载中..."
        >
          <el-table-column
            prop="name"
            label="任务名称"
            min-width="195"
          >
            <template #default="{ row }">
              <span class="strong">{{ row.name || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="sourceName"
            label="数据源"
            min-width="145"
          >
            <template #default="{ row }">
              <span class="cell-ellipsis">{{ row.sourceName || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="sourceTable"
            label="源表"
            min-width="170"
          >
            <template #default="{ row }">
              <span class="mono cell-ellipsis">{{ row.sourceTable || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="targetTable"
            label="目标表(Doris)"
            min-width="170"
          >
            <template #default="{ row }">
              <span class="mono cell-ellipsis">{{ row.targetTable || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="同步模式"
            width="100"
          >
            <template #default="{ row }">
              <el-tag
                effect="plain"
                size="small"
                :type="row.syncMode === 'CDC' ? 'success' : 'warning'"
              >
                {{ modeLabel(row.syncMode) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            label="状态"
            width="100"
          >
            <template #default="{ row }">
              <StatusTag
                :value="row.status"
                :map="statusMap"
              />
            </template>
          </el-table-column>
          <el-table-column
            label="启用"
            width="120"
          >
            <template #default="{ row }">
              <el-switch
                :model-value="isEnabled(row)"
                :loading="acting === `${row.id}:toggle`"
                :disabled="acting !== '' && acting !== `${row.id}:toggle`"
                @change="handleToggle(row, $event)"
              />
            </template>
          </el-table-column>
          <el-table-column
            label="已同步行数"
            width="120"
            align="right"
          >
            <template #default="{ row }">
              <span class="mono">{{ num(row.syncedRows ?? row.lastRows) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="lastRunTime"
            label="最近同步"
            width="170"
            sortable
          >
            <template #default="{ row }">
              <span class="muted">{{ formatDateTime(row.lastRunTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="300"
            fixed="right"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <el-button
                  link
                  type="primary"
                  @click="openEdit(row)"
                >
                  编辑
                </el-button>
                <el-button
                  link
                  type="danger"
                  :loading="deletingId === row.id"
                  :disabled="deletingId !== '' && deletingId !== row.id"
                  @click="handleDelete(row)"
                >
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              :title="loadError ? '同步任务加载失败' : '暂无同步任务'"
              :description="loadError ? '请检查网络或稍后重试，已保留当前筛选条件。' : '点击“新建同步任务”创建第一条同步链路。'"
            >
              <el-button
                v-if="loadError"
                type="primary"
                plain
                @click="handleSearch"
              >
                重新加载
              </el-button>
              <el-button
                v-else
                link
                type="primary"
                @click="handleReset"
              >
                重置筛选
              </el-button>
            </EmptyState>
          </template>
        </el-table>
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </section>

    <el-dialog
      v-model="dialogVisible"
      class="dw-sync-dialog"
      :title="editingId ? '编辑同步任务' : '新建同步任务'"
      width="800px"
      top="6vh"
      :close-on-click-modal="false"
      :before-close="handleBeforeClose"
      @closed="handleDialogClosed"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        @submit.prevent
      >
        <el-form-item
          label="任务名称"
          prop="name"
        >
          <el-input
            v-model="form.name"
            maxlength="200"
            show-word-limit
            placeholder="请输入任务名称"
          />
        </el-form-item>
        <el-form-item
          label="源数据源"
          prop="sourceName"
        >
          <el-select
            v-model="form.sourceName"
            placeholder="选择数据源"
            filterable
          >
            <el-option
              v-for="item in sourceOptions"
              :key="item"
              :label="item"
              :value="item"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="源数据表"
          prop="sourceTable"
        >
          <el-select
            v-model="form.sourceTable"
            placeholder="选择源表"
            filterable
            allow-create
            default-first-option
          >
            <el-option
              v-for="item in tableOptions"
              :key="item"
              :label="item"
              :value="item"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="目标表(Doris)"
          prop="targetTable"
        >
          <el-input
            v-model="form.targetTable"
            placeholder="Doris 目标表名，如 datahub.my_table"
          />
          <div class="form-help">
            选择源表后自动填充，可手动修改
          </div>
        </el-form-item>
        <el-form-item
          label="同步模式"
          prop="syncMode"
        >
          <el-radio-group v-model="form.syncMode">
            <el-radio-button label="CDC">
              CDC 实时同步
            </el-radio-button>
            <el-radio-button label="BATCH">
              定时批量同步
            </el-radio-button>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="closeDialog">
            取消
          </el-button>
          <el-button
            type="primary"
            :loading="submitting"
            :disabled="submitting"
            @click="submitForm"
          >
            {{ editingId ? '保存' : '创建' }}
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, RefreshRight } from '@element-plus/icons-vue'
import {
  EmptyState,
  FilterBar,
  StatusTag,
  formatDateTime,
  formatNumber,
  useTablePage
} from '@web/shared/src'
import {
  createSyncTask,
  getDatasourcePage,
  getSyncPage,
  restartSyncTask,
  startSyncTask,
  stopSyncTask,
  updateSyncTask
} from '../api/warehouse'

const statusOptions = [
  { label: '运行中', value: 'RUNNING' },
  { label: '成功', value: 'SUCCESS' },
  { label: '失败', value: 'FAILED' },
  { label: '待执行', value: 'PENDING' }
]

const statusMap = {
  RUNNING: { label: '同步中', tone: 'neutral' },
  SUCCESS: { label: '成功', tone: 'success' },
  FAILED: { label: '失败', tone: 'danger' },
  PENDING: { label: '待执行', tone: 'warning' }
}

const loadError = ref(false)
const acting = ref('')
const restartingAll = ref(false)
const sourceOptions = ref([])
const tableOptions = ref([])

function num(value) {
  return value === null || value === undefined || value === '' ? '-' : formatNumber(value)
}

function modeLabel(value) {
  if (value === 'CDC') return 'CDC实时'
  if (value === 'BATCH') return '定时批量'
  if (value === 'INCREMENTAL') return '增量'
  if (value === 'FULL') return '全量'
  return value || '-'
}

async function loader(params) {
  try {
    const res = await getSyncPage(params)
    loadError.value = false
    return res
  } catch {
    loadError.value = true
    return { data: { records: [], total: 0 } }
  }
}

const { loading, list, total, query, load, reset } = useTablePage(loader, { keyword: '', status: '' })

async function loadSources() {
  try {
    const res = await getDatasourcePage({ pageNum: 1, pageSize: 200 }, { silent: true })
    sourceOptions.value = [...new Set((res?.data?.records ?? []).map((item) => item.name).filter(Boolean))]
  } catch {
    /* 数据源选项加载失败不阻塞主流程 */
  }
}

function handleSearch() {
  load(true)
}

function handleReset() {
  reset()
}

function handlePageChange() {
  load()
}

function handleSizeChange() {
  load(true)
}

function isEnabled(row) {
  if (row.enabled !== undefined && row.enabled !== null) return !!row.enabled
  return row.status === 'RUNNING'
}

async function handleToggle(row, next) {
  if (acting.value) return
  const meta = next
    ? { api: startSyncTask, title: '启用同步任务？', impact: '启用后将按调度持续同步数据，可能占用源库与目标库资源。' }
    : { api: stopSyncTask, title: '停用同步任务？', impact: '停用后该任务不再写入目标表，未完成的增量可能延迟。' }
  try {
    await ElMessageBox.confirm(`${meta.impact} 任务：${row.name || row.id}`, meta.title, {
      type: 'warning',
      confirmButtonText: next ? '启用' : '停用',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  acting.value = `${row.id}:toggle`
  try {
    await meta.api(row.id)
    row.enabled = next
    ElMessage.info('指令已提交，状态刷新中')
    await load()
  } catch {
    /* 请求层已提示，保持当前开关状态 */
  } finally {
    acting.value = ''
  }
}

async function handleRestartAll() {
  if (restartingAll.value) return
  const enabledRows = list.value.filter((row) => isEnabled(row))
  if (!enabledRows.length) {
    ElMessage.warning('当前页没有启用中的 CDC 任务')
    return
  }
  try {
    await ElMessageBox.confirm(
      `将重启当前页 ${enabledRows.length} 个启用中的 CDC 任务，会中断当前运行并重新拉起任务，可能触发全量快照与额外资源消耗。是否继续？`,
      '重启全部 CDC？',
      { type: 'warning', confirmButtonText: '重启', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  restartingAll.value = true
  let submitted = 0
  try {
    for (const row of enabledRows) {
      await restartSyncTask(row.id)
      submitted += 1
    }
    ElMessage.info(`${submitted} 个 CDC 任务重启指令已提交，状态刷新中`)
    await load()
  } catch {
    /* 请求层已提示，已提交部分保持指令生效 */
  } finally {
    restartingAll.value = false
  }
}

const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref(null)
const editingId = ref('')
const snapshot = ref('')
const deletingId = ref('')

function defaultForm() {
  return { name: '', sourceName: '', sourceTable: '', targetTable: '', syncMode: 'CDC' }
}

const form = reactive(defaultForm())

function validateTargetTable(rule, value, callback) {
  if (!/^[A-Za-z0-9_$]+(\.[A-Za-z0-9_$]+)?$/.test(String(value || '').trim())) {
    callback(new Error('目标表仅支持字母、数字、_ $ .，如 datahub.my_table'))
    return
  }
  callback()
}

const rules = {
  name: [{ required: true, message: '请输入任务名称', trigger: 'blur' }],
  sourceName: [{ required: true, message: '请选择源数据源', trigger: 'change' }],
  sourceTable: [{ required: true, message: '请输入或选择源表', trigger: 'change' }],
  targetTable: [
    { required: true, message: '请输入 Doris 目标表名', trigger: 'blur' },
    { validator: validateTargetTable, trigger: 'blur' }
  ],
  syncMode: [{ required: true, message: '请选择同步模式', trigger: 'change' }]
}

function isDirty() {
  return JSON.stringify(form) !== snapshot.value
}

function confirmDiscard() {
  return ElMessageBox.confirm('表单存在未保存修改，关闭后本次输入将丢失。', '放弃修改？', {
    type: 'warning',
    confirmButtonText: '放弃修改',
    cancelButtonText: '继续编辑'
  })
}

function handleBeforeClose(done) {
  if (!isDirty()) {
    done()
    return
  }
  confirmDiscard().then(() => done()).catch(() => {})
}

async function closeDialog() {
  if (isDirty()) {
    try {
      await confirmDiscard()
    } catch {
      return
    }
  }
  dialogVisible.value = false
}

function handleDialogClosed() {
  editingId.value = ''
  Object.assign(form, defaultForm())
  snapshot.value = ''
  formRef.value?.clearValidate()
}

function openCreate() {
  editingId.value = ''
  Object.assign(form, defaultForm())
  snapshot.value = JSON.stringify(form)
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row) {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name ?? '',
    sourceName: row.sourceName ?? '',
    sourceTable: row.sourceTable ?? '',
    targetTable: row.targetTable ?? '',
    syncMode: row.syncMode === 'CDC' ? 'CDC' : 'BATCH'
  })
  snapshot.value = JSON.stringify(form)
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

async function submitForm() {
  if (submitting.value) return
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  submitting.value = true
  try {
    const payload = {
      ...form,
      name: form.name.trim(),
      sourceName: form.sourceName,
      sourceTable: String(form.sourceTable).trim(),
      targetTable: form.targetTable.trim()
    }
    const res = editingId.value
      ? await updateSyncTask(editingId.value, payload)
      : await createSyncTask(payload)
    snapshot.value = JSON.stringify(form)
    dialogVisible.value = false
    ElMessage.success(res?.message || (editingId.value ? '同步任务已更新' : '同步任务已创建'))
    await load()
  } catch {
    /* 请求层已提示，保留弹窗内容供修改后重试 */
  } finally {
    submitting.value = false
  }
}

async function handleDelete(row) {
  if (deletingId.value) return
  try {
    await ElMessageBox.confirm(
      `删除后「${row.name || '该任务'}」的同步链路将停止且不可恢复。`,
      '删除同步任务？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  deletingId.value = row.id
  try {
    const res = await updateSyncTask(row.id, { deleted: true })
    ElMessage.success(res?.message || '同步任务已删除')
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    deletingId.value = ''
  }
}

onMounted(() => {
  loadSources()
})
</script>

<style scoped>
.dw-page {
  gap: 16px;
}

/* Figma 60:2：卡片圆角 12；筛选卡边框 #cbd5e1、高 66（ADV-110 自校） */
.panel-card {
  border-radius: 12px;
}

.dw-page :deep(.filter-bar) {
  min-height: 66px;
  border-color: var(--border-strong);
  border-radius: 12px;
}

.table-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 16px 0;
  flex-wrap: wrap;
}

.table-body {
  padding: 12px 16px 16px;
}

/* Figma 60:2 表头 60:242：40 高 / #f5f7fa / 12px Medium #1f2937；单元格 px8 */
.data-table :deep(th.el-table__cell) {
  font-weight: 500;
  color: #1f2937;
}

.data-table :deep(.el-table__cell .cell) {
  padding: 0 8px;
}

/* Figma 60:322 同步模式胶囊：h20 / r4 / px7 / 12px #047857 on #ecfdf5，边框 #e2e8f0 */
.data-table :deep(.el-tag) {
  height: 20px;
  padding: 0 7px;
  border: 1px solid var(--border-default);
  border-radius: 4px;
  font-size: 12px;
  font-weight: 400;
  line-height: 12px;
  background: var(--success-soft);
  color: var(--success-strong);
}

.data-table :deep(.el-tag.el-tag--warning) {
  background: #fffbeb;
  color: #b45309;
}

/* Figma 60:328 状态胶囊：h20 / r4 / px7 / 12px #64748b on #f1f5f9，无圆点 */
.data-table :deep(.status-tag) {
  height: 20px;
  gap: 0;
  padding: 0 7px;
  border: 1px solid var(--border-default);
  border-radius: 4px;
  font-size: 12px;
  font-weight: 400;
  line-height: 12px;
}

.data-table :deep(.status-tag .dot) {
  display: none;
}

.data-table :deep(.status-tag.tone-neutral) {
  background: #f1f5f9;
  color: #64748b;
}

/* Figma 60:749 分页：内层 34 高、padding-top 12，合计 46 */
.data-table :deep(.el-pagination),
.dw-page :deep(.el-pagination) {
  padding-top: 12px;
  min-height: 46px;
  align-items: center;
}

/* Figma 60:752「共 38 条」14px #475569 */
.dw-page :deep(.el-pagination__total) {
  color: #475569;
}

/* Figma 60:175 筛选按钮：74×32、icon14+文字28、padding16、gap0 */
.dw-page :deep(.filter-bar__search),
.dw-page :deep(.filter-bar__reset) {
  min-width: 74px;
  height: 32px;
  padding: 0 15px;
  gap: 0;
}

.dw-page :deep(.filter-bar__search > span),
.dw-page :deep(.filter-bar__reset > span) {
  margin-left: 0;
}

.dw-page :deep(.filter-bar__search .el-icon + span),
.dw-page :deep(.filter-bar__reset .el-icon + span) {
  margin-left: 0;
}

/* el-icon :size="16" 为内联字号，Figma 60:175 图标为 14px，需内联级覆盖 */
.dw-page :deep(.filter-bar__search .el-icon),
.dw-page :deep(.filter-bar__reset .el-icon) {
  font-size: 14px !important;
}

.strong {
  font-weight: 600;
  color: var(--ink-900);
}

.cell-ellipsis {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
}

.row-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-wrap: nowrap;
}

.skeleton-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px 0;
}

.skeleton-row {
  height: 38px;
  border-radius: 8px;
}

.form-help {
  width: 100%;
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--ink-500);
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.data-table :deep(.el-table__body tr) {
  animation: row-rise 0.38s cubic-bezier(0.22, 0.8, 0.3, 1) both;
}

@keyframes row-rise {
  from { opacity: 0; transform: translateY(6px); }
  to { opacity: 1; transform: translateY(0); }
}

:global(.dw-sync-dialog) {
  max-height: 85vh;
}

:global(.dw-sync-dialog .el-dialog__body) {
  max-height: calc(85vh - 152px);
  overflow-y: auto;
}

:global(.dw-sync-dialog .el-dialog__footer) {
  border-top: 1px solid var(--border-default);
  padding: 14px 24px;
}

:global(.dw-sync-dialog .el-select),
:global(.dw-sync-dialog .el-radio-group) {
  width: 100%;
}

@media (width <= 900px) {
  .table-body {
    padding: 12px 12px 16px;
  }

  .table-toolbar {
    padding: 16px 12px 0;
  }

  /* 窄屏：固定右列随表横向滚动，避免 sticky 覆盖首列 */
  .data-table :deep(.el-table-fixed-column--right) {
    /* Element Plus 用 position: sticky !important 实现固定列，需同等优先级覆盖 */
    position: static !important;
  }
}
</style>
