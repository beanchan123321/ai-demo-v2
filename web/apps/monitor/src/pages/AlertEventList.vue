<!-- @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 告警事件页：Figma 68:2；字段/交互对齐 V1 AlertEventList（ADV-118） -->
<template>
  <div class="monitor-page">
    <section class="monitor-filter-card">
      <el-form
        :model="query"
        class="monitor-filter-form"
        @submit.prevent
      >
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            placeholder="规则名称 / 指标名称"
            clearable
            style="width: 220px"
            @keyup.enter="handleSearch"
          />
        </el-form-item>
        <el-form-item label="类型">
          <el-select
            v-model="query.alertType"
            placeholder="全部"
            clearable
            style="width: 150px"
          >
            <el-option
              label="自定义数据集指标"
              value="DATASET"
            />
            <el-option
              label="系统预置告警"
              value="SYSTEM"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="等级">
          <el-select
            v-model="query.alertLevel"
            placeholder="全部"
            clearable
            style="width: 120px"
          >
            <el-option
              v-for="item in ALERT_LEVELS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="站内状态">
          <el-select
            v-model="query.siteRead"
            placeholder="全部"
            clearable
            style="width: 120px"
          >
            <el-option
              label="未读"
              :value="0"
            />
            <el-option
              label="已读"
              :value="1"
            />
          </el-select>
        </el-form-item>
        <div class="monitor-filter-actions">
          <el-button
            type="primary"
            :loading="loading"
            :disabled="loading"
            @click="handleSearch"
          >
            <el-icon><Search /></el-icon>
            <span>搜索</span>
          </el-button>
          <el-button @click="handleReset">
            <el-icon><RefreshLeft /></el-icon>
            <span>重置</span>
          </el-button>
        </div>
      </el-form>
    </section>

    <section class="monitor-card monitor-table-card">
      <div class="monitor-toolbar">
        <el-button
          :loading="readingAll"
          :disabled="readingAll || Boolean(rowAction) || batchDeleting"
          @click="handleMarkAllRead"
        >
          <el-icon><Check /></el-icon>
          <span>全部已读</span>
        </el-button>
        <el-button
          v-if="canDelete"
          :disabled="!selectedIds.length || batchDeleting"
          :loading="batchDeleting"
          @click="handleBatchDelete"
        >
          <el-icon><Delete /></el-icon>
          <span>删除（{{ selectedIds.length }}）</span>
        </el-button>
        <el-button
          v-if="canExport"
          :loading="exporting"
          :disabled="Boolean(rowAction) || batchDeleting"
          @click="handleExport"
        >
          <el-icon><Download /></el-icon>
          <span>导出{{ selectedIds.length ? `（${selectedIds.length} 条）` : '（当前过滤全部）' }}</span>
        </el-button>
      </div>

      <div class="monitor-table-wrap">
        <div
          v-if="loading && !list.length"
          class="monitor-skeleton"
          aria-label="告警加载中"
        >
          <div
            v-for="index in 5"
            :key="index"
            class="monitor-skeleton__row"
          />
        </div>
        <el-table
          v-else
          v-loading="loading"
          :data="list"
          row-key="id"
          class="monitor-table"
          element-loading-text="加载中..."
          @selection-change="handleSelectionChange"
        >
          <el-table-column
            type="selection"
            width="46"
          />
          <el-table-column
            prop="ruleName"
            label="规则名称"
            min-width="150"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span class="monitor-cell-strong">{{ row.ruleName || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="类型"
            width="140"
            align="center"
          >
            <template #default="{ row }">
              <span
                class="pill"
                :class="row.alertType === 'SYSTEM' ? 'pill--danger' : 'pill--info'"
              >{{ alertTypeLabel(row.alertType) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="等级"
            width="80"
            align="center"
          >
            <template #default="{ row }">
              <span
                class="pill"
                :class="[`pill--${levelTone(row.alertLevel)}`, row.alertLevel === 'HIGH' ? 'pill--pulse' : '']"
              >{{ levelLabel(row.alertLevel) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="命中指标"
            min-width="170"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span>{{ row.metricName || '-' }}</span>
              <span
                v-if="row.metricField"
                class="pill pill--neutral metric-pill"
              >{{ row.metricField }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="触发值"
            width="150"
            align="center"
          >
            <template #default="{ row }">
              <span class="trigger-line">
                <span class="pill pill--danger">{{ row.triggerValue ?? '-' }}</span>
                <span
                  v-if="row.operator || row.expectedValue"
                  class="threshold-text"
                >{{ row.operator }} {{ row.expectedValue }}</span>
              </span>
            </template>
          </el-table-column>
          <el-table-column
            label="告警方式"
            min-width="140"
          >
            <template #default="{ row }">
              <span class="monitor-cell-stack">
                <span
                  v-for="method in row.alertMethods"
                  :key="method"
                  class="pill"
                  :class="method === 'EMAIL' ? 'pill--info' : 'pill--warning'"
                >{{ methodLabel(method) }}</span>
              </span>
            </template>
          </el-table-column>
          <el-table-column
            label="站内状态"
            width="96"
            align="center"
          >
            <template #default="{ row }">
              <span
                class="pill"
                :class="[row.siteRead === 1 ? 'pill--neutral' : 'pill--danger', row.siteRead === 1 ? '' : 'pill--pulse']"
              >{{ row.siteRead === 1 ? '已读' : '未读' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="触发时间"
            width="170"
          >
            <template #default="{ row }">
              <span class="monitor-cell-muted">{{ formatTime(row.triggerTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="180"
            fixed="right"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <el-button
                  link
                  :disabled="Boolean(rowAction)"
                  @click="openDetail(row)"
                >
                  详情
                </el-button>
                <el-button
                  v-if="row.siteRead === 0"
                  link
                  :loading="readingId === row.id"
                  :disabled="Boolean(rowAction) || (readingId !== '' && readingId !== row.id)"
                  @click="handleMarkRead(row)"
                >
                  标记已读
                </el-button>
                <el-button
                  v-if="canDelete"
                  link
                  class="is-danger"
                  :loading="rowAction === `del:${row.id}`"
                  :disabled="Boolean(rowAction) && rowAction !== `del:${row.id}`"
                  @click="handleDelete(row)"
                >
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              class="monitor-empty"
              :title="error ? '告警事件加载失败' : '暂无告警事件'"
              :description="error ? error : '当前筛选条件下没有告警；调整条件或等待规则触发。'"
            >
              <el-button
                v-if="error"
                type="primary"
                plain
                @click="load()"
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

        <div
          v-if="total > 0"
          class="monitor-pagination"
        >
          <el-pagination
            v-model:current-page="query.pageNum"
            v-model:page-size="query.pageSize"
            :page-sizes="[10, 20, 50, 100]"
            :total="total"
            layout="total, sizes, prev, pager, next, jumper"
            background
            @size-change="handleSizeChange"
            @current-change="handlePageChange"
          />
        </div>
      </div>
    </section>

    <el-dialog
      v-model="detailVisible"
      class="monitor-dialog"
      title="告警详情"
      width="680px"
      top="6vh"
    >
      <div
        v-if="detailData"
        class="alert-detail"
      >
        <div class="alert-kpi">
          <div class="alert-kpi__item">
            <span class="alert-kpi__label">告警等级</span>
            <span
              class="pill"
              :class="`pill--${levelTone(detailData.alertLevel)}`"
            >{{ levelLabel(detailData.alertLevel) }}</span>
          </div>
          <div class="alert-kpi__item">
            <span class="alert-kpi__label">触发值</span>
            <span class="alert-kpi__value">{{ detailData.triggerValue ?? '-' }}</span>
          </div>
          <div class="alert-kpi__item">
            <span class="alert-kpi__label">站内状态</span>
            <span
              class="pill"
              :class="detailData.siteRead === 1 ? 'pill--neutral' : 'pill--danger'"
            >{{ detailData.siteRead === 1 ? '已读' : '未读' }}</span>
          </div>
        </div>

        <div class="alert-meta">
          <div class="alert-meta__item">
            <span class="alert-meta__label">规则名称</span>
            <span class="alert-meta__value">{{ detailData.ruleName || '-' }}</span>
          </div>
          <div class="alert-meta__item">
            <span class="alert-meta__label">类型</span>
            <span class="alert-meta__value">{{ alertTypeLabel(detailData.alertType) }}</span>
          </div>
          <div class="alert-meta__item">
            <span class="alert-meta__label">命中指标</span>
            <span class="alert-meta__value">{{ detailData.metricName || '-' }}（{{ detailData.metricField || '-' }}）</span>
          </div>
          <div class="alert-meta__item">
            <span class="alert-meta__label">触发条件</span>
            <span class="alert-meta__value">{{ detailData.triggerValue }} {{ detailData.operator }} {{ detailData.expectedValue }}</span>
          </div>
          <div class="alert-meta__item">
            <span class="alert-meta__label">告警方式</span>
            <span class="alert-meta__value">{{ detailData.alertMethods.map(methodLabel).join('、') || '-' }}</span>
          </div>
          <div class="alert-meta__item">
            <span class="alert-meta__label">触发时间</span>
            <span class="alert-meta__value">{{ formatTime(detailData.triggerTime) }}</span>
          </div>
          <div class="alert-meta__item">
            <span class="alert-meta__label">通知渠道</span>
            <span class="alert-meta__value">{{ detailData.channelName || '-' }}</span>
          </div>
          <div class="alert-meta__item">
            <span class="alert-meta__label">接收者</span>
            <span class="alert-meta__value">{{ detailData.recipient || '-' }}</span>
          </div>
        </div>

        <div class="monitor-notification-card">
          <div class="monitor-notification-card__title">
            <span>通知报文</span>
            <span
              class="pill"
              :class="`pill--${sendStatusTone(detailData.status || 'SENT')}`"
            >{{ sendStatusLabel(detailData.status || 'SENT') }}</span>
          </div>
          <div class="monitor-notification-card__body">
            {{ detailData.notificationContent || '暂无通知内容' }}
          </div>
        </div>

        <div class="alert-history">
          <div class="alert-history__title">
            关联通知历史
          </div>
          <el-table
            v-loading="detailLoading"
            :data="detailNotifications"
            size="small"
            border
          >
            <el-table-column
              prop="channelName"
              label="渠道"
              min-width="110"
            />
            <el-table-column
              prop="recipient"
              label="接收者"
              min-width="130"
              show-overflow-tooltip
            />
            <el-table-column
              label="发送状态"
              width="90"
              align="center"
            >
              <template #default="{ row }">
                <span
                  class="pill"
                  :class="`pill--${sendStatusTone(row.sendStatus)}`"
                >{{ sendStatusLabel(row.sendStatus) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              label="发送时间"
              width="160"
            >
              <template #default="{ row }">
                {{ formatTime(row.sentTime || row.createTime) }}
              </template>
            </el-table-column>
            <el-table-column
              prop="errorMessage"
              label="错误信息"
              min-width="130"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                {{ row.errorMessage || '-' }}
              </template>
            </el-table-column>
          </el-table>
          <div
            v-if="!detailLoading && !detailNotifications.length"
            class="alert-history__empty"
          >
            该告警无关联通知记录（纯站内通知或未配置邮箱渠道）
          </div>
        </div>
      </div>
      <template #footer>
        <div class="monitor-dialog-footer">
          <el-button @click="detailVisible = false">
            关闭
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import '../styles/monitor.css'
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Check, Delete, Download, RefreshLeft, Search } from '@element-plus/icons-vue'
import { EmptyState, hasPermission } from '@web/shared/src'
import {
  batchDeleteAlertEvents,
  deleteAlertEvent,
  exportAlertEvents,
  getAlertEventDetail,
  getAlertEventPage,
  markAllAlertEventsRead,
  markAlertEventRead
} from '../api/monitor'
import useMonitorTable from '../composables/useMonitorTable'
import {
  ALERT_LEVELS,
  alertTypeLabel,
  formatTime,
  levelLabel,
  levelTone,
  methodLabel,
  normalizeAlert,
  sendStatusLabel,
  sendStatusTone
} from '../utils/monitor'

const canDelete = computed(() => hasPermission('monitor:alert-event:delete'))
const canExport = computed(() => hasPermission('monitor:alert-event:export'))

const { loading, list, total, query, error, load, reset } = useMonitorTable(
  'monitor:alert:query',
  async (params, config) => {
    const res = await getAlertEventPage(params, config)
    const page = res?.data
    if (page && Array.isArray(page.records)) {
      page.records = page.records.map((row) => ({
        ...row,
        // 契约字段 siteRead；mock 用 read，按状态兜底，保证未读行可见「标记已读」
        siteRead: Number(row.siteRead ?? row.read ?? (String(row.status || '').toUpperCase() === 'FAILED' ? 0 : 1)),
        triggerTime: row.triggerTime || row.createTime || ''
      }))
    }
    return res
  },
  { keyword: '', alertType: null, alertLevel: null, siteRead: null },
  { pageSize: 10 }
)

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

const selectedIds = ref([])
const rowAction = ref('')
const readingId = ref('')
const readingAll = ref(false)
const batchDeleting = ref(false)
const exporting = ref(false)
const detailVisible = ref(false)
const detailData = ref(null)
const detailNotifications = ref([])
const detailLoading = ref(false)

function handleSelectionChange(rows) {
  selectedIds.value = rows.map((row) => row.id)
}

async function openDetail(row) {
  const data = normalizeAlert(row)
  detailData.value = data
  detailNotifications.value = []
  detailVisible.value = true
  detailLoading.value = true
  try {
    const res = await getAlertEventDetail(row.id)
    const payload = res?.data || {}
    detailData.value = normalizeAlert(payload.event || { ...data, ...payload.event })
    detailNotifications.value = payload.notifications || []
  } catch {
    detailNotifications.value = []
  } finally {
    detailLoading.value = false
  }
}

async function handleMarkRead(row) {
  if (readingId.value) return
  readingId.value = row.id
  try {
    await markAlertEventRead(row.id)
    row.siteRead = 1
    ElMessage.success('已标记为已读')
  } catch {
    /* 请求层静默，行状态保持未读 */
  } finally {
    readingId.value = ''
  }
}

async function handleMarkAllRead() {
  if (readingAll.value) return
  try {
    await ElMessageBox.confirm(
      '将当前账号可见的全部告警标记为已读，未读提醒会立即消失；该操作不可撤销。',
      '全部标记已读？',
      { type: 'info', confirmButtonText: '全部已读', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  readingAll.value = true
  try {
    await markAllAlertEventsRead()
    ElMessage.success('已全部标记为已读')
    await load()
  } catch {
    /* 请求层已提示，列表保持原状 */
  } finally {
    readingAll.value = false
  }
}

async function handleDelete(row) {
  if (rowAction.value) return
  try {
    await ElMessageBox.confirm(
      `确定删除告警“${row.ruleName}”（${formatTime(row.triggerTime)}）吗？删除后不可恢复。`,
      '删除告警事件？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  rowAction.value = `del:${row.id}`
  try {
    await deleteAlertEvent(row.id)
    ElMessage.success('删除成功')
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    rowAction.value = ''
  }
}

async function handleBatchDelete() {
  if (!selectedIds.value.length || batchDeleting.value) return
  try {
    await ElMessageBox.confirm(
      `确定删除选中的 ${selectedIds.value.length} 条告警记录吗？删除后不可恢复。`,
      '批量删除告警？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  batchDeleting.value = true
  try {
    await batchDeleteAlertEvents(selectedIds.value.map(String))
    ElMessage.success('批量删除成功')
    selectedIds.value = []
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    batchDeleting.value = false
  }
}

async function handleExport() {
  if (exporting.value) return
  exporting.value = true
  try {
    const params = selectedIds.value.length ? { ids: selectedIds.value.map(Number) } : {}
    if (!selectedIds.value.length) {
      // AlertEventExportSo：空值不传，避免后端收到 null 覆盖筛选语义
      if (query.keyword) params.keyword = query.keyword
      if (query.alertType) params.alertType = query.alertType
      if (query.alertLevel) params.alertLevel = query.alertLevel
      if (query.siteRead === 0 || query.siteRead === 1) params.siteRead = query.siteRead
    }
    const { blob, filename } = await exportAlertEvents(params)
    if (!blob || !blob.size) {
      ElMessage.warning('当前筛选条件下没有可导出的告警记录')
      return
    }
    const url = window.URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = filename || `告警管理_${new Date().toISOString().slice(0, 10)}.xlsx`
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.URL.revokeObjectURL(url)
    ElMessage.success('导出成功')
  } catch (err) {
    // 请求层已提示的失败不再重复 toast；导出体为 JSON 错误时由 api 抛出业务文案
    if (!err?.isApiError) ElMessage.error(err?.message || '导出失败，请稍后重试')
  } finally {
    exporting.value = false
  }
}
</script>

<style scoped>
.metric-pill {
  margin-left: 4px;
}

.trigger-line {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  white-space: nowrap;
}

.threshold-text {
  font-size: 12px;
  color: #64748b;
}

.alert-detail {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.alert-kpi {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.alert-kpi__item {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 12px;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  background: #f8fafc;
}

.alert-kpi__label { font-size: 12px; color: #64748b; }
.alert-kpi__value { font-size: 18px; font-weight: 700; color: #b91c1c; }

.alert-meta {
  display: grid;
  grid-template-columns: 96px minmax(0, 1fr) 96px minmax(0, 1fr);
  overflow: hidden;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
}

.alert-meta__item {
  display: contents;
}

.alert-meta__label,
.alert-meta__value {
  display: flex;
  align-items: center;
  min-height: 41px;
  padding: 8px 12px;
  border-bottom: 1px solid #e2e8f0;
  font-size: 13px;
}

.alert-meta__label {
  font-size: 12px;
  color: #64748b;
  background: #f8fafc;
  border-right: 1px solid #e2e8f0;
}

.alert-meta__value { color: #1e293b; word-break: break-word; }

.alert-history__title {
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 600;
  color: #334155;
}

.alert-history__empty {
  padding: 10px 0;
  font-size: 12px;
  color: #94a3b8;
}

@media (width <= 900px) {
  .alert-kpi { grid-template-columns: 1fr; }
  .alert-meta { grid-template-columns: 88px minmax(0, 1fr); }
  .alert-meta__label:nth-of-type(even) { border-right: 1px solid #e2e8f0; }
}
</style>
