<!-- @AI-GEN:2026-11-23 [NEW] by [Codex] vue_developer - SeaTunnel 监控页：Figma 61:2 概览卡/筛选卡/表格卡 + 91:743 停止确认弹窗；接口未接入时明示待接入（ADV-110） -->
<template>
  <div class="page-shell dw-page">
    <section class="panel-card st-overview">
      <div class="st-overview__head">
        <span class="st-overview__title">CDC 同步概览</span>
        <span class="st-badge">SeaTunnel CDC</span>
      </div>
      <div class="st-overview__stats">
        <div
          v-for="item in stats"
          :key="item.label"
          class="st-stat"
          :title="item.tip"
        >
          <span
            class="st-stat__value"
            :class="'is-' + item.tone"
          >{{ item.value }}</span>
          <span class="st-stat__label">{{ item.label }}</span>
        </div>
      </div>
      <p class="st-overview__note">
        <el-icon :size="12">
          <InfoFilled />
        </el-icon>
        <span>当前 MySQL-CDC 基于 binlog 实时采集数据变更：首次启动执行快照，随后持续增量同步。CDC 作业由 SeaTunnel 管理并通过 checkpoint 保证同步进度；下方列表展示已提交的 SeaTunnel 作业（包含 CDC 作业）。</span>
      </p>
    </section>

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
          row-key="jobId"
          class="data-table st-table"
          element-loading-text="加载中..."
        >
          <el-table-column
            prop="jobId"
            label="Job ID"
            width="210"
          >
            <template #default="{ row }">
              <span class="mono st-id">{{ row.jobId || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="jobName"
            label="任务名称"
            min-width="580"
          >
            <template #default="{ row }">
              <span class="strong cell-ellipsis">{{ row.jobName || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="类型"
            width="100"
            align="center"
          >
            <template #default="{ row }">
              <span
                class="st-chip"
                :class="jobTypeTone(row.jobType)"
              >{{ jobTypeLabel(row.jobType) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="状态"
            width="110"
            align="center"
          >
            <template #default="{ row }">
              <span
                class="st-chip"
                :class="statusTone(row.status)"
              >{{ statusLabel(row.status) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="readRowCount"
            label="读取行数"
            width="120"
            align="right"
          >
            <template #default="{ row }">
              <span class="mono">{{ num(row.readRowCount) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="writeRowCount"
            label="写入行数"
            width="120"
            align="right"
          >
            <template #default="{ row }">
              <span class="mono">{{ num(row.writeRowCount) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="startTime"
            label="启动时间"
            width="170"
            sortable
          >
            <template #default="{ row }">
              <span class="muted">{{ formatDateTime(row.startTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="180"
            align="center"
            fixed="right"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <el-button
                  link
                  type="primary"
                  :loading="actingId === row.jobId + ':stop'"
                  :disabled="actingId !== '' && actingId !== row.jobId + ':stop'"
                  @click="handleStop(row)"
                >
                  停止
                </el-button>
                <el-button
                  link
                  type="primary"
                  :loading="actingId === row.jobId + ':restart'"
                  :disabled="actingId !== '' && actingId !== row.jobId + ':restart'"
                  @click="handleRestart(row)"
                >
                  重启
                </el-button>
              </div>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              :title="emptyTitle"
              :description="emptyDescription"
            >
              <el-button
                v-if="notReady || loadError"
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
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { InfoFilled } from '@element-plus/icons-vue'
import {
  EmptyState,
  FilterBar,
  formatDateTime,
  formatNumber,
  useTablePage
} from '@web/shared/src'
import { getSeatunnelJobs, restartSeatunnelJob, stopSeatunnelJob } from '../api/seatunnel'

const STATUS_MAP = {
  RUNNING: { label: '运行中', tone: 'success' },
  CREATED: { label: '已创建', tone: 'info' },
  SCHEDULED: { label: '调度中', tone: 'info' },
  STARTING: { label: '启动中', tone: 'info' },
  FINISHED: { label: '已完成', tone: 'neutral' },
  FAILED: { label: '失败', tone: 'danger' },
  CANCELED: { label: '已取消', tone: 'neutral' },
  UNKNOWN: { label: '未知', tone: 'neutral' }
}

const statusOptions = ['RUNNING', 'CREATED', 'SCHEDULED', 'STARTING', 'FINISHED', 'FAILED', 'CANCELED']
  .map((value) => ({ value, label: STATUS_MAP[value].label }))

const STAT_DEFS = [
  { label: 'CDC 任务总数', tone: 'total' },
  { label: '运行中', tone: 'running' },
  { label: '异常', tone: 'danger' },
  { label: '已停止', tone: 'muted' }
]

const notReady = ref(false)
const loadError = ref(false)
const actingId = ref('')

function statusLabel(value) {
  return STATUS_MAP[value]?.label || value || '-'
}

function statusTone(value) {
  return 'st-chip--' + (STATUS_MAP[value]?.tone || 'neutral')
}

// 后端 DwSeaTunnelJob.jobType 实际取值：cdc_sync / etl_transform / BATCH
// 兼容历史大写 CDC 与旧 mock，统一按小写归一后映射
const JOB_TYPE_MAP = {
  cdc_sync: { label: 'CDC 同步', tone: 'success' },
  cdc: { label: 'CDC 同步', tone: 'success' },
  etl_transform: { label: 'ETL 转换', tone: 'info' },
  batch: { label: '批量同步', tone: 'info' }
}

function normalizeJobType(value) {
  return String(value ?? '').trim().toLowerCase()
}

function jobTypeLabel(value) {
  return JOB_TYPE_MAP[normalizeJobType(value)]?.label || value || '-'
}

function jobTypeTone(value) {
  return 'st-chip--' + (JOB_TYPE_MAP[normalizeJobType(value)]?.tone || 'neutral')
}

function num(value) {
  return value === null || value === undefined || value === '' ? '-' : formatNumber(value)
}

async function loader(params) {
  try {
    const res = await getSeatunnelJobs(params, { silent: true })
    notReady.value = false
    loadError.value = false
    return res
  } catch (error) {
    const message = String(error?.message || '')
    if (Number(error?.code) === 404 || message.includes('未实现') || message.includes('mock')) {
      notReady.value = true
      loadError.value = false
    } else {
      loadError.value = true
    }
    return { data: { records: [], total: 0 } }
  }
}

const { loading, list, total, query, load, reset } = useTablePage(loader, { keyword: '', status: '' })

const stats = computed(() => {
  if (notReady.value || loadError.value) {
    const reason = notReady.value ? 'SeaTunnel 接口尚未接入，暂无法统计' : '数据加载失败，暂无法统计'
    return STAT_DEFS.map((item) => ({ ...item, value: '—', tip: reason }))
  }
  const countBy = (statuses) => list.value.filter((row) => statuses.includes(row.status)).length
  return [
    { ...STAT_DEFS[0], value: formatNumber(total.value), tip: '服务端分页统计：当前筛选条件下的作业总数' },
    { ...STAT_DEFS[1], value: formatNumber(countBy(['RUNNING'])), tip: '按当前页记录统计，翻页后仅代表当前页口径' },
    { ...STAT_DEFS[2], value: formatNumber(countBy(['FAILED'])), tip: '按当前页记录统计，翻页后仅代表当前页口径' },
    { ...STAT_DEFS[3], value: formatNumber(countBy(['CANCELED', 'UNKNOWN'])), tip: '按当前页记录统计，翻页后仅代表当前页口径' }
  ]
})

const emptyTitle = computed(() => {
  if (notReady.value) return 'SeaTunnel 接口待接入'
  if (loadError.value) return 'SeaTunnel 作业加载失败'
  return '暂无 SeaTunnel 作业'
})

const emptyDescription = computed(() => {
  if (notReady.value) return '后端 SeaTunnel 作业查询接口暂未提供 mock 数据，页面结构已按设计完成，接口接入后即可展示真实数据。'
  if (loadError.value) return '请检查网络或稍后重试，已保留当前筛选条件。'
  return '当前筛选条件下没有作业，调整关键词或状态后重试。'
})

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

async function confirmAction(message) {
  try {
    await ElMessageBox.confirm(message, '提示', {
      type: 'warning',
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      customClass: 'dw-confirm-dialog'
    })
    return true
  } catch {
    return false
  }
}

async function handleStop(row) {
  if (actingId.value) return
  const name = row.jobName || row.jobId
  const ok = await confirmAction('确定停止任务「' + name + '」？停止后该作业将中断增量同步，可通过重启重新拉起。')
  if (!ok) return
  actingId.value = row.jobId + ':stop'
  try {
    await stopSeatunnelJob(row.jobId)
    ElMessage.success('停止指令已提交，正在刷新作业状态')
    await load()
  } catch {
    /* 请求层已提示，保持当前列表数据 */
  } finally {
    actingId.value = ''
  }
}

async function handleRestart(row) {
  if (actingId.value) return
  const name = row.jobName || row.jobId
  const ok = await confirmAction('确定重启任务「' + name + '」？重启会中断当前作业并重新拉起，可能触发全量快照与额外资源消耗。')
  if (!ok) return
  actingId.value = row.jobId + ':restart'
  try {
    const res = await restartSeatunnelJob(row.jobId)
    const data = res?.data || {}
    if (data.newJobId && data.newJobStatus && data.newJobStatus !== 'UNKNOWN') {
      ElMessage.success('已提交新作业 ' + data.newJobId + '，状态：' + statusLabel(data.newJobStatus))
    } else if (data.newJobId) {
      ElMessage.warning('已提交新作业 ' + data.newJobId + '，引擎状态暂未确认，稍后刷新查看')
    } else {
      ElMessage.success('重启指令已提交，正在刷新作业状态')
    }
    await load()
  } catch {
    /* 请求层已提示，保持当前列表数据 */
  } finally {
    actingId.value = ''
  }
}
</script>

<style scoped>
.dw-page {
  gap: 16px;
}

.st-overview,
.table-card {
  border-radius: 12px;
}

.dw-page :deep(.filter-bar) {
  min-height: 66px;
  border-color: var(--border-strong);
  border-radius: 12px;
}

.st-overview__head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 16px 16px 0;
}

.st-overview__title {
  font-size: 16px;
  font-weight: 600;
  line-height: 20px;
  color: var(--ink-700);
}

.st-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 20px;
  padding: 0 7px;
  border: 1px solid var(--border-strong);
  border-radius: 4px;
  font-size: 12px;
  line-height: 12px;
  color: var(--brand-600);
  background: #fff;
}

.st-overview__stats {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  padding: 20px 0 0;
}

.st-stat {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 0 10px;
  text-align: center;
}

.st-stat__value {
  font-size: 28px;
  font-weight: 700;
  line-height: 33.6px;
  color: var(--ink-700);
}

.st-stat__value.is-running {
  color: var(--brand-600);
}

.st-stat__value.is-danger {
  color: var(--danger-strong);
}

.st-stat__value.is-muted {
  color: var(--ink-500);
}

.st-stat__label {
  padding-top: 4px;
  font-size: 13px;
  line-height: 20px;
  color: var(--ink-500);
}

.st-overview__note {
  display: flex;
  align-items: flex-start;
  gap: 4px;
  margin: 16px 16px 0;
  padding: 12px 0 16px;
  border-top: 1px solid var(--border-default);
  font-size: 12px;
  line-height: 19.2px;
  color: var(--ink-500);
}

.st-overview__note .el-icon {
  flex-shrink: 0;
  margin-top: 3px;
}

.table-body {
  padding: 16px 16px 16px;
}

.st-table :deep(th.el-table__cell) {
  font-weight: 500;
  color: #1f2937;
}

.st-table :deep(.el-table__cell) {
  padding: 8px 0;
}

.st-table :deep(.el-table__cell .cell) {
  padding: 0 8px;
}

/* Figma 61:270 表格卡：表格容器 y16；分页内层 34 + padding-top 12 */
.dw-page :deep(.el-pagination) {
  padding-top: 12px;
  min-height: 46px;
  align-items: center;
}

/* Figma 60:752「共 38 条」14px #475569 */
.dw-page :deep(.el-pagination__total) {
  color: #475569;
}

/* Figma 61:222 筛选按钮：74×32、icon14+文字28、padding16、gap0 */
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

.st-chip {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 20px;
  padding: 0 7px;
  border: 1px solid var(--border-default);
  border-radius: 4px;
  font-size: 12px;
  line-height: 12px;
  white-space: nowrap;
}

.st-chip--success {
  color: var(--success-strong);
  background: var(--success-soft);
}

.st-chip--danger {
  color: var(--danger-strong);
  background: var(--danger-soft);
  border-color: #fecaca;
}

.st-chip--info {
  color: var(--info-strong);
  background: var(--info-soft);
}

.st-chip--neutral {
  color: var(--ink-500);
  background: var(--neutral-soft);
}

.st-id {
  font-size: 13px;
  color: var(--ink-700);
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
  justify-content: center;
  gap: 12px;
  flex-wrap: nowrap;
}

.row-actions :deep(.el-button + .el-button) {
  margin-left: 0;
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

:global(.dw-confirm-dialog) {
  width: 800px;
  max-width: calc(100vw - 48px);
  border: 1px solid var(--border-default);
  border-radius: 12px;
}

:global(.dw-confirm-dialog .el-message-box__header) {
  padding: 15px 24px 0;
}

:global(.dw-confirm-dialog .el-message-box__title) {
  font-size: 18px;
  font-weight: 400;
  line-height: 24px;
  color: var(--ink-700);
}

:global(.dw-confirm-dialog .el-message-box__content) {
  padding: 12px 24px;
}

:global(.dw-confirm-dialog .el-message-box__container) {
  display: flex;
  align-items: center;
  gap: 12px;
}

:global(.dw-confirm-dialog .el-message-box__status) {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  font-size: 22px;
}

:global(.dw-confirm-dialog .el-message-box__message) {
  font-size: 14px;
  line-height: 24px;
  color: var(--neutral-strong);
}

:global(.dw-confirm-dialog .el-message-box__btns) {
  justify-content: flex-start;
  padding: 12px 24px 16px;
}

:global(.dw-confirm-dialog .el-message-box__btns .el-button) {
  min-width: 60px;
  height: 32px;
  padding: 0 15px;
  border-radius: 6px;
}

:global(.dw-confirm-dialog .el-message-box__btns .el-button--default) {
  color: var(--neutral-strong);
  background: #fff;
  border-color: var(--border-strong);
}

:global(.dw-confirm-dialog .el-message-box__btns .el-button--primary) {
  color: #fff;
  background: var(--brand-500);
  border-color: var(--brand-500);
}

@media (width <= 1200px) {
  .st-overview__stats {
    grid-template-columns: repeat(2, 1fr);
    row-gap: 12px;
  }
}

@media (width <= 900px) {
  .st-overview__head {
    padding: 12px 12px 0;
  }

  .st-overview__note {
    margin: 12px 12px 0;
  }

  .st-stat__value {
    font-size: 24px;
    line-height: 30px;
  }

  .table-body {
    padding: 16px 12px 16px;
  }

  /* 窄屏：固定右列随表横向滚动，避免 sticky 覆盖首列 */
  .data-table :deep(.el-table-fixed-column--right) {
    /* Element Plus 用 position: sticky !important 实现固定列，需同等优先级覆盖 */
    position: static !important;
  }
}
</style>
