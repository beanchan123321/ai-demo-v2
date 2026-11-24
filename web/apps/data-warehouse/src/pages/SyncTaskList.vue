<!-- @AI-GEN:2026-11-24 [UPDATE] by [Codex] vue_developer - 数据同步列表页：对齐 data-warehouse 后端真实契约（无状态筛选、cdc/batch、批次轮询）；Figma 60:2 骨架保留（ADV-124） -->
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
          :disabled="restartingAll || batchPolling"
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
          v-if="batch"
          class="cdc-batch"
          role="status"
        >
          <div class="cdc-batch__head">
            <span class="strong">CDC 批量重启</span>
            <StatusTag
              :value="batchStatusKey"
              :map="batchStatusMap"
              size="sm"
            />
            <span class="muted">批次 {{ batch.batchId || '-' }}</span>
            <el-button
              v-if="!batchPolling"
              link
              type="primary"
              @click="dismissBatch"
            >
              关闭
            </el-button>
          </div>
          <el-progress
            :percentage="batchPercent"
            :status="batchProgressStatus"
            :stroke-width="8"
          />
          <div class="cdc-batch__meta">
            <span>进度 {{ batch.processed }}/{{ batch.total }}</span>
            <span>成功 {{ batch.started }}</span>
            <span>失败 {{ batch.failed }}</span>
            <span v-if="batch.activeTable">当前表 {{ batch.activeTable }}</span>
            <span v-if="batch.submittedAt">提交 {{ formatDateTime(batch.submittedAt) }}</span>
            <span v-if="batch.finishedAt">完成 {{ formatDateTime(batch.finishedAt) }}</span>
          </div>
          <div
            v-if="batch.errors.length"
            class="cdc-batch__errors"
          >
            <el-collapse>
              <el-collapse-item
                :title="'错误明细（' + batch.errors.length + '）'"
                name="errors"
              >
                <ul class="cdc-error-list">
                  <li
                    v-for="(item, index) in batch.errors"
                    :key="index"
                  >
                    {{ errorText(item) }}
                  </li>
                </ul>
              </el-collapse-item>
            </el-collapse>
          </div>
        </div>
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
            prop="sourceDatasourceName"
            label="数据源"
            min-width="145"
          >
            <template #default="{ row }">
              <span class="cell-ellipsis">{{ row.sourceDatasourceName || '-' }}</span>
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
            width="110"
          >
            <template #default="{ row }">
              <el-tag
                effect="plain"
                size="small"
                :type="modeTone(row.syncMode)"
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
                :value="statusKey(row.status)"
                :map="statusMap"
              />
            </template>
          </el-table-column>
          <el-table-column
            label="错误信息"
            min-width="160"
          >
            <template #default="{ row }">
              <span
                class="cell-ellipsis"
                :title="row.errorMessage || ''"
              >{{ row.errorMessage || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="已同步行数"
            width="120"
            align="right"
          >
            <template #default="{ row }">
              <span class="mono">{{ num(row.syncCount) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="lastSyncTime"
            label="最近同步"
            width="170"
            sortable
          >
            <template #default="{ row }">
              <span class="muted">{{ formatDateTime(row.lastSyncTime) }}</span>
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
                  v-if="canStop(row)"
                  link
                  type="warning"
                  :loading="isActing(row.id, 'stop')"
                  :disabled="isRowBusy(row.id)"
                  @click="handleStop(row)"
                >
                  停止
                </el-button>
                <el-button
                  v-else-if="canStart(row)"
                  link
                  type="primary"
                  :loading="isActing(row.id, 'start')"
                  :disabled="isRowBusy(row.id)"
                  @click="handleStart(row)"
                >
                  启动
                </el-button>
                <el-button
                  link
                  type="primary"
                  :disabled="isRowBusy(row.id)"
                  @click="openEdit(row)"
                >
                  编辑
                </el-button>
                <el-button
                  link
                  type="danger"
                  :loading="isActing(row.id, 'delete')"
                  :disabled="isRowBusy(row.id)"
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
          prop="sourceDatasourceId"
        >
          <el-select
            v-model="form.sourceDatasourceId"
            placeholder="选择数据源"
            filterable
            @change="handleDatasourceChange"
          >
            <el-option
              v-for="item in sourceOptions"
              :key="item.id"
              :label="item.name"
              :value="item.id"
            />
          </el-select>
          <div
            v-if="sourcesError"
            class="form-help form-help--error"
          >
            数据源加载失败，请稍后重试
            <el-button
              link
              type="primary"
              @click="loadSources"
            >
              重试
            </el-button>
          </div>
        </el-form-item>
        <el-form-item
          label="源数据表"
          prop="sourceTable"
        >
          <el-select
            v-model="form.sourceTable"
            :disabled="!form.sourceDatasourceId"
            :loading="tablesLoading"
            placeholder="选择源表"
            filterable
            allow-create
            default-first-option
            no-data-text="暂无可选源表"
          >
            <el-option
              v-for="item in tableOptions"
              :key="item.name"
              :label="item.name"
              :value="item.name"
            >
              <span>{{ item.name }}</span>
              <span
                v-if="item.comment"
                class="option-comment"
              >{{ item.comment }}</span>
            </el-option>
          </el-select>
          <div
            v-if="tablesError"
            class="form-help form-help--error"
          >
            源表加载失败，可直接输入表名或
            <el-button
              link
              type="primary"
              @click="loadTables(form.sourceDatasourceId, form.sourceTable)"
            >
              重试
            </el-button>
          </div>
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
            <el-radio-button value="cdc">
              CDC 实时
            </el-radio-button>
            <el-radio-button value="batch">
              批量
            </el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item
          v-if="form.syncMode === 'batch'"
          label="Cron 表达式"
          prop="cronExpression"
        >
          <el-input
            v-model="form.cronExpression"
            placeholder="0 */10 * * * ?"
          />
          <div class="form-help">
            批量模式按 Cron 调度，可留空由后端默认策略决定
          </div>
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
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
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
  deleteSyncTask,
  getCdcRestartBatch,
  getDatasourcePage,
  getDatasourceTables,
  getSyncPage,
  restartAllCdcTasks,
  startSyncTask,
  stopSyncTask,
  updateSyncTask
} from '../api/warehouse'

const statusMap = {
  created: { label: '已创建', tone: 'warning' },
  running: { label: '运行中', tone: 'info' },
  syncing: { label: '同步中', tone: 'info' },
  success: { label: '成功', tone: 'success' },
  failed: { label: '失败', tone: 'danger' },
  stopped: { label: '已停止', tone: 'neutral' },
  pending: { label: '待执行', tone: 'warning' },
  unknown: { label: '-', tone: 'neutral' }
}

const batchStatusMap = {
  PENDING: { label: '等待中', tone: 'warning' },
  QUEUED: { label: '等待中', tone: 'warning' },
  WAITING: { label: '等待中', tone: 'warning' },
  RUNNING: { label: '执行中', tone: 'info' },
  PROCESSING: { label: '执行中', tone: 'info' },
  IN_PROGRESS: { label: '执行中', tone: 'info' },
  STARTED: { label: '执行中', tone: 'info' },
  SUCCESS: { label: '已完成', tone: 'success' },
  COMPLETED: { label: '已完成', tone: 'success' },
  FINISHED: { label: '已完成', tone: 'success' },
  FAILED: { label: '失败', tone: 'danger' },
  PARTIAL: { label: '部分失败', tone: 'warning' },
  UNKNOWN: { label: '-', tone: 'neutral' }
}

const RUNNING_BATCH_STATES = ['', 'RUNNING', 'PENDING', 'PROCESSING', 'IN_PROGRESS', 'QUEUED', 'SUBMITTED', 'STARTED', 'WAITING']

const loadError = ref(false)
const restartingAll = ref(false)
const batchPolling = ref(false)
const batch = ref(null)
const sourceOptions = ref([])
const sourcesError = ref(false)
const tableOptions = ref([])
const tablesLoading = ref(false)
const tablesError = ref(false)
const acting = reactive({})

let tableSeq = 0
let batchTimer = null
let batchSeq = 0
let batchInFlight = false

function toNum(value, fallback = 0) {
  const parsed = Number(value)
  return Number.isFinite(parsed) ? parsed : fallback
}

function num(value) {
  return value === null || value === undefined || value === '' ? '-' : formatNumber(value)
}

function statusKey(value) {
  const key = String(value ?? '').trim().toLowerCase()
  return key || 'unknown'
}

function modeKey(value) {
  return String(value ?? '').trim().toLowerCase()
}

function modeLabel(value) {
  const key = modeKey(value)
  // 真实契约仅 cdc/batch；INCREMENTAL/FULL 为历史 mock/存量数据兼容映射
  if (key === 'cdc' || key === 'incremental') return 'CDC 实时'
  if (key === 'batch' || key === 'full') return '批量'
  return value ? String(value) : '-'
}

function modeTone(value) {
  const key = modeKey(value)
  if (key === 'cdc' || key === 'incremental') return 'success'
  if (key === 'batch' || key === 'full') return 'warning'
  return 'info'
}

function canStop(row) {
  const key = statusKey(row?.status)
  return key === 'running' || key === 'syncing'
}

function canStart(row) {
  return ['created', 'stopped', 'failed', 'pending', 'unknown'].includes(statusKey(row?.status))
}

function actionKey(id, action) {
  return `${id}:${action}`
}

function isActing(id, action) {
  return !!acting[actionKey(id, action)]
}

function isRowBusy(id) {
  const prefix = `${id}:`
  return Object.keys(acting).some((key) => key.startsWith(prefix))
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

const { loading, list, total, query, load, reset } = useTablePage(loader, { keyword: '' })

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

async function loadSources() {
  sourcesError.value = false
  try {
    const res = await getDatasourcePage({ pageNum: 1, pageSize: 200 }, { silent: true })
    const data = res?.data ?? res
    const rows = Array.isArray(data) ? data : data?.records ?? []
    sourceOptions.value = rows
      .filter((item) => item && item.id !== undefined && item.id !== null && item.name)
      .map((item) => ({
        id: String(item.id),
        name: String(item.name),
        type: item.type ? String(item.type) : ''
      }))
  } catch {
    sourcesError.value = true
    sourceOptions.value = []
  }
}

async function loadTables(datasourceId, keepTable = '') {
  const seq = ++tableSeq
  if (!datasourceId) {
    tableOptions.value = []
    tablesError.value = false
    tablesLoading.value = false
    return
  }
  tablesLoading.value = true
  tablesError.value = false
  try {
    const res = await getDatasourceTables(datasourceId)
    if (seq !== tableSeq) return
    const data = res?.data ?? res
    const rows = Array.isArray(data) ? data : []
    tableOptions.value = rows
      .map((item) => ({
        name: String(item?.name ?? ''),
        comment: item?.comment ? String(item.comment) : ''
      }))
      .filter((item) => item.name)
  } catch {
    if (seq !== tableSeq) return
    tablesError.value = true
    tableOptions.value = []
  } finally {
    if (seq === tableSeq) {
      tablesLoading.value = false
      if (keepTable && !tableOptions.value.some((item) => item.name === keepTable)) {
        tableOptions.value = [{ name: keepTable, comment: '当前值' }, ...tableOptions.value]
      }
    }
  }
}

function handleDatasourceChange(value) {
  form.sourceTable = ''
  loadTables(value)
}

async function handleStart(row) {
  if (isRowBusy(row.id)) return
  const key = actionKey(row.id, 'start')
  acting[key] = true
  try {
    const res = await startSyncTask(row.id)
    ElMessage.success(res?.message || '启动指令已提交')
    await load()
  } catch {
    /* 请求层已提示，保留列表现状 */
  } finally {
    delete acting[key]
  }
}

async function handleStop(row) {
  if (isRowBusy(row.id)) return
  const key = actionKey(row.id, 'stop')
  acting[key] = true
  try {
    const res = await stopSyncTask(row.id)
    ElMessage.success(res?.message || '停止指令已提交')
    await load()
  } catch {
    /* 请求层已提示，保留列表现状 */
  } finally {
    delete acting[key]
  }
}

async function handleDelete(row) {
  if (isRowBusy(row.id)) return
  try {
    await ElMessageBox.confirm(
      `删除后「${row.name || '该任务'}」的同步链路将停止且不可恢复。`,
      '删除同步任务？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  const key = actionKey(row.id, 'delete')
  acting[key] = true
  try {
    const res = await deleteSyncTask(row.id)
    ElMessage.success(res?.message || '同步任务已删除')
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    delete acting[key]
  }
}

function isBatchRunning(status) {
  return RUNNING_BATCH_STATES.includes(String(status ?? '').toUpperCase())
}

const batchStatusKey = computed(() => String(batch.value?.status || 'UNKNOWN').toUpperCase())

const batchPercent = computed(() => {
  const current = batch.value
  if (!current) return 0
  if (!current.total) return isBatchRunning(current.status) ? 0 : 100
  return Math.min(100, Math.max(0, Math.round((current.processed / current.total) * 100)))
})

const batchProgressStatus = computed(() => {
  const current = batch.value
  if (!current) return ''
  if (current.failed > 0) return 'exception'
  return isBatchRunning(current.status) ? '' : 'success'
})

function normalizeBatch(data) {
  const started = toNum(data?.started ?? data?.success)
  const failed = toNum(data?.failed ?? data?.fail)
  const processed = data?.processed === undefined || data?.processed === null
    ? started + failed
    : toNum(data.processed)
  const errors = Array.isArray(data?.errors) ? data.errors : data?.errors ? [data.errors] : []
  return {
    batchId: data?.batchId ?? '',
    status: String(data?.status ?? ''),
    total: toNum(data?.total),
    processed,
    started,
    failed,
    activeTaskId: data?.activeTaskId ?? '',
    activeTable: data?.activeTable ?? '',
    errors,
    submittedAt: data?.submittedAt || data?.startTime || '',
    finishedAt: data?.finishedAt || data?.endTime || ''
  }
}

function errorText(item) {
  if (item === null || item === undefined) return '-'
  if (typeof item === 'string' || typeof item === 'number' || typeof item === 'boolean') return String(item)
  return item.message || item.error || item.tableName || JSON.stringify(item)
}

function stopBatchPolling() {
  if (batchTimer) {
    clearInterval(batchTimer)
    batchTimer = null
  }
  batchPolling.value = false
}

async function pollBatch(batchId) {
  if (!batchId || batchInFlight) return
  const seq = batchSeq
  batchInFlight = true
  try {
    const res = await getCdcRestartBatch(batchId)
    if (seq !== batchSeq) return
    const data = res?.data ?? res
    if (!data) return
    batch.value = normalizeBatch(data)
    if (!isBatchRunning(batch.value.status)) {
      stopBatchPolling()
      await load()
      ElMessage.success('CDC 批量重启已完成')
    }
  } catch {
    if (seq !== batchSeq) return
    stopBatchPolling()
    ElMessage.warning('批次状态查询失败，已停止轮询，请刷新列表查看结果')
    await load()
  } finally {
    batchInFlight = false
  }
}

function startBatchPolling(batchId) {
  stopBatchPolling()
  batchSeq += 1
  batchPolling.value = true
  pollBatch(batchId)
  batchTimer = setInterval(() => pollBatch(batchId), 3000)
}

function dismissBatch() {
  if (batchPolling.value) return
  batch.value = null
}

async function handleRestartAll() {
  if (restartingAll.value || batchPolling.value) return
  try {
    await ElMessageBox.confirm(
      '将一次性提交全部 CDC 任务重启，会中断当前运行并重新拉起任务，可能触发全量快照与额外资源消耗。是否继续？',
      '重启全部 CDC？',
      { type: 'warning', confirmButtonText: '重启', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  restartingAll.value = true
  try {
    const res = await restartAllCdcTasks()
    const data = res?.data ?? res
    if (!data?.batchId) {
      ElMessage.warning('未获取到批次编号，请稍后刷新列表查看结果')
      await load()
      return
    }
    batch.value = normalizeBatch(data)
    startBatchPolling(data.batchId)
    ElMessage.info('重启批次已提交，正在跟踪进度')
  } catch {
    /* 请求层已提示，列表保持现状 */
  } finally {
    restartingAll.value = false
  }
}

const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref(null)
const editingId = ref('')
const snapshot = ref('')

function defaultForm() {
  return {
    name: '',
    sourceDatasourceId: '',
    sourceTable: '',
    targetTable: '',
    syncMode: 'cdc',
    cronExpression: ''
  }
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
  sourceDatasourceId: [{ required: true, message: '请选择源数据源', trigger: 'change' }],
  sourceTable: [{ required: true, message: '请选择或输入源表', trigger: 'change' }],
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
  tableOptions.value = []
  formRef.value?.clearValidate()
}

function openCreate() {
  editingId.value = ''
  Object.assign(form, defaultForm())
  snapshot.value = JSON.stringify(form)
  tableOptions.value = []
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
  if (!sourceOptions.value.length) loadSources()
}

async function openEdit(row) {
  editingId.value = row.id
  const datasourceId = row.sourceDatasourceId === undefined || row.sourceDatasourceId === null
    ? ''
    : String(row.sourceDatasourceId)
  Object.assign(form, {
    name: row.name ?? '',
    sourceDatasourceId: datasourceId,
    sourceTable: row.sourceTable ?? '',
    targetTable: row.targetTable ?? '',
    syncMode: ['batch', 'full'].includes(modeKey(row.syncMode)) ? 'batch' : 'cdc',
    cronExpression: row.cronExpression ?? ''
  })
  if (datasourceId && !sourceOptions.value.some((item) => item.id === datasourceId)) {
    sourceOptions.value = [
      { id: datasourceId, name: row.sourceDatasourceName || datasourceId, type: '' },
      ...sourceOptions.value
    ]
  }
  snapshot.value = JSON.stringify(form)
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
  await loadTables(datasourceId, form.sourceTable)
}

async function submitForm() {
  if (submitting.value) return
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  submitting.value = true
  const isEdit = !!editingId.value
  try {
    const payload = {
      name: form.name.trim(),
      sourceDatasourceId: form.sourceDatasourceId,
      sourceTable: String(form.sourceTable || '').trim(),
      targetTable: form.targetTable.trim(),
      syncMode: form.syncMode,
      cronExpression: form.syncMode === 'batch' ? String(form.cronExpression || '').trim() : ''
    }
    const res = isEdit
      ? await updateSyncTask(editingId.value, payload)
      : await createSyncTask(payload)
    snapshot.value = JSON.stringify(form)
    dialogVisible.value = false
    ElMessage.success(res?.message || (isEdit ? '同步任务已更新' : '同步任务已创建'))
    await load()
  } catch {
    /* 请求层已提示，保留弹窗内容供修改后重试 */
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  loadSources()
})

onBeforeUnmount(() => {
  batchSeq += 1
  stopBatchPolling()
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

.data-table :deep(.el-tag.el-tag--info) {
  background: var(--info-soft);
  color: var(--info-strong);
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

.form-help--error {
  color: var(--danger-strong);
}

.option-comment {
  margin-left: 8px;
  font-size: 12px;
  color: var(--ink-400);
}

.cdc-batch {
  margin-bottom: 12px;
  padding: 12px 14px;
  border: 1px solid var(--border-default);
  border-radius: 8px;
  background: #f8fafc;
}

.cdc-batch__head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}

.cdc-batch__meta {
  display: flex;
  gap: 16px;
  flex-wrap: wrap;
  margin-top: 8px;
  font-size: 12px;
  color: var(--ink-500);
}

.cdc-batch__errors {
  margin-top: 8px;
}

.cdc-error-list {
  margin: 0;
  padding-left: 18px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--danger-strong);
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
