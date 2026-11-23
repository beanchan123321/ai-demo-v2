<!-- @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 系统消息：按 Figma 56:2 重建（页头 68 + AI 栏 72 + 筛选卡 66 + 表格卡），交互同步 V1 SysMessage -->
<template>
  <div class="page-shell message-page">
    <PageHeader
      title="系统消息"
      subtitle="集中处理平台消息与协作提醒"
      :breadcrumb="['系统管理', '系统消息']"
    >
      <template #actions>
        <el-button
          class="header-ai-btn"
          @click="focusAi"
        >
          <el-icon :size="16">
            <MagicStick />
          </el-icon>
          <span>AI 管理助手</span>
        </el-button>
      </template>
    </PageHeader>

    <AiAskBar placeholder="例如：帮我梳理系统消息的处理方式" />

    <FilterBar
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
    >
      <template #extra>
        <el-button
          class="filter-extra-btn"
          :icon="Finished"
          :disabled="unreadCount === 0 || markingAll"
          :loading="markingAll"
          @click="handleMarkAllRead"
        >
          全部已读
        </el-button>
        <el-button
          v-if="canClear"
          type="danger"
          plain
          class="filter-extra-btn"
          :icon="Brush"
          :disabled="!list.length || clearing"
          :loading="clearing"
          @click="handleClearAll"
        >
          清空消息
        </el-button>
        <el-button
          v-if="canDelete"
          type="danger"
          plain
          class="filter-extra-btn"
          :icon="Delete"
          :disabled="!selection.length || clearing"
          @click="handleBatchDelete"
        >
          删除{{ selection.length ? `（${selection.length}）` : '' }}
        </el-button>
      </template>

      <el-form-item label="状态">
        <el-select
          v-model="query.readFlag"
          placeholder="全部"
          clearable
          aria-label="消息状态筛选"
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
      <el-form-item label="类型">
        <el-select
          v-model="query.msgType"
          placeholder="全部"
          clearable
          aria-label="消息类型筛选"
        >
          <el-option
            label="监控告警"
            value="ALARM"
          />
          <el-option
            label="通知"
            value="NOTICE"
          />
        </el-select>
      </el-form-item>
    </FilterBar>

    <el-alert
      v-if="loadError"
      type="error"
      :closable="false"
      show-icon
      :title="loadError"
    >
      <template #default>
        <el-button
          link
          type="primary"
          @click="refresh(true)"
        >
          重试
        </el-button>
      </template>
    </el-alert>

    <section class="panel-card table-card">
      <div
        v-if="loading && !list.length"
        class="skeleton-list"
        aria-busy="true"
        aria-label="系统消息加载中"
      >
        <div
          v-for="i in 4"
          :key="i"
          class="skeleton-row shimmer"
        />
      </div>

      <template v-else>
        <div class="table-scroll">
          <el-table
            ref="tableRef"
            v-loading="loading"
            :data="list"
            row-key="id"
            class="table-stagger"
            @selection-change="handleSelectionChange"
            @row-click="handleRowClick"
          >
            <el-table-column
              type="selection"
              width="46"
              align="center"
            />
            <el-table-column
              label=""
              width="60"
              align="center"
            >
              <template #default="{ row }">
                <span
                  class="unread-dot"
                  :class="{ 'is-unread': row.readFlag === 0 }"
                  :aria-label="row.readFlag === 0 ? '未读' : '已读'"
                />
              </template>
            </el-table-column>
            <el-table-column
              prop="title"
              label="标题"
              width="744"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                <span :class="{ 'unread-title': row.readFlag === 0 }">{{ row.title || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column
              label="类型"
              width="110"
              align="center"
            >
              <template #default="{ row }">
                <StatusTag
                  :value="typeKey(row)"
                  :map="typeMap"
                />
              </template>
            </el-table-column>
            <el-table-column
              label="级别"
              width="90"
              align="center"
            >
              <template #default="{ row }">
                <StatusTag
                  :value="levelKey(row.level)"
                  :map="levelMap"
                />
              </template>
            </el-table-column>
            <el-table-column
              label="来源"
              width="140"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                {{ sourceLabel(row.source) }}
              </template>
            </el-table-column>
            <el-table-column
              label="时间"
              width="170"
            >
              <template #default="{ row }">
                {{ formatDateTime(row.createTime) }}
              </template>
            </el-table-column>
            <el-table-column
              label="状态"
              width="80"
              align="center"
            >
              <template #default="{ row }">
                <StatusTag
                  :value="readKey(row)"
                  :map="readMap"
                />
              </template>
            </el-table-column>
            <el-table-column
              label="操作"
              width="150"
              fixed="right"
              align="center"
            >
              <template #default="{ row }">
                <div class="op-cell">
                  <el-button
                    link
                    @click.stop="handleView(row)"
                  >
                    查看
                  </el-button>
                  <el-button
                    v-if="canDelete"
                    link
                    class="op-danger"
                    :disabled="isBusy(row.id)"
                    @click.stop="handleRowDelete(row)"
                  >
                    删除
                  </el-button>
                </div>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState
                title="暂无消息"
                description="收到新的告警或通知后会显示在这里。"
              >
                <el-button
                  type="primary"
                  plain
                  @click="handleReset"
                >
                  重置筛选
                </el-button>
              </EmptyState>
            </template>
          </el-table>
        </div>

        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @current-change="() => refresh()"
          @size-change="refresh(true)"
        />
      </template>
    </section>

    <!-- 消息详情 -->
    <el-dialog
      v-model="detailVisible"
      :title="detail?.title || '消息详情'"
      width="640px"
      top="8vh"
    >
      <el-descriptions
        v-if="detail"
        :column="2"
        border
      >
        <el-descriptions-item label="类型">
          <StatusTag
            :value="typeKey(detail)"
            :map="typeMap"
          />
        </el-descriptions-item>
        <el-descriptions-item label="级别">
          <StatusTag
            :value="levelKey(detail.level)"
            :map="levelMap"
          />
        </el-descriptions-item>
        <el-descriptions-item label="来源">
          {{ sourceLabel(detail.source) }}
        </el-descriptions-item>
        <el-descriptions-item label="时间">
          {{ formatDateTime(detail.createTime) }}
        </el-descriptions-item>
        <el-descriptions-item
          label="内容"
          :span="2"
        >
          <span class="message-content">{{ detail.content || '-' }}</span>
        </el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button @click="detailVisible = false">
          关闭
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Brush, Delete, Finished, MagicStick } from '@element-plus/icons-vue'
import { AiAskBar, EmptyState, FilterBar, PageHeader, StatusTag, formatDateTime, hasPermission, useTablePage } from '@web/shared/src'
import {
  clearMessages,
  deleteMessages,
  getMyMessages,
  getUnreadCount,
  markAllMessagesRead,
  markMessageRead
} from '../api/systemMessage'

const canDelete = computed(() => hasPermission('sys-message:delete'))
const canClear = computed(() => hasPermission('sys-message:clear'))

// V1 utils/messageSource.js 字典：稳定英文服务码转中文，未登记原样展示
const SOURCE_LABELS = {
  'terminal-monitoring': '终端监控',
  VIDEO_DETECTION: '视频检测',
  'monitor-service': '智能监控'
}

const typeMap = {
  ALARM: { label: '监控告警', tone: 'danger' },
  NOTICE: { label: '通知', tone: 'info' }
}
const levelMap = {
  INFO: { label: '一般', tone: 'info' },
  WARN: { label: '重要', tone: 'warning' },
  HIGH: { label: '紧急', tone: 'danger' }
}
const readMap = {
  0: { label: '未读', tone: 'warning' },
  1: { label: '已读', tone: 'success' }
}

const loadError = ref('')
const unreadCount = ref(0)
const selection = ref([])
const clearing = ref(false)
const markingAll = ref(false)
const tableRef = ref(null)

let seq = 0
const STALE = Symbol('stale')

async function loadMessages(params) {
  const current = ++seq
  const res = await getMyMessages(params)
  if (current !== seq) throw STALE
  return res
}

const { loading, list, total, query, load } = useTablePage(
  loadMessages,
  { readFlag: '', msgType: '' },
  { immediate: false }
)

async function refresh(resetPage = false) {
  loadError.value = ''
  try {
    await load(resetPage)
  } catch (error) {
    if (error !== STALE) loadError.value = error?.message || '系统消息加载失败，请重试'
  }
}

async function refreshUnread() {
  try {
    const res = await getUnreadCount()
    unreadCount.value = Number(res?.data) || 0
  } catch {
    unreadCount.value = 0
  }
}

function handleSearch() {
  refresh(true)
}

function handleReset() {
  query.readFlag = ''
  query.msgType = ''
  refresh(true)
}

function handleSelectionChange(rows) {
  selection.value = rows || []
}

function levelKey(level) {
  const key = String(level || 'INFO').toUpperCase()
  return levelMap[key] ? key : 'INFO'
}

// 缺字段兜底：类型默认通知、已读状态默认未读，避免空胶囊
function typeKey(row) {
  const key = String(row?.msgType || 'NOTICE').toUpperCase()
  return typeMap[key] ? key : 'NOTICE'
}

function readKey(row) {
  const flag = Number(row?.readFlag ?? 0)
  return flag === 1 ? 1 : 0
}

function sourceLabel(source) {
  if (!source) return '-'
  const key = String(source).trim()
  return SOURCE_LABELS[key] || SOURCE_LABELS[key.toUpperCase()] || key
}

function focusAi() {
  document.querySelector('.ai-ask input')?.focus()
}

onMounted(() => {
  refresh()
  refreshUnread()
})

const busy = reactive({ id: '' })
function isBusy(id) {
  return Boolean(busy.id) && busy.id === id
}

// 删除后当前页删空且不在第一页时回退一页，避免停留在空白页
async function reloadAfterRemove() {
  await refresh()
  if (!list.value.length && query.pageNum > 1) {
    query.pageNum -= 1
    await refresh()
  }
  tableRef.value?.clearSelection()
  selection.value = []
  refreshUnread()
}

async function markRead(row) {
  if (row.readFlag !== 0) return
  try {
    await markMessageRead(row.id)
    row.readFlag = 1
    refreshUnread()
  } catch {
    // 已读标记失败不阻断查看
  }
}

function handleView(row) {
  detail.value = row
  detailVisible.value = true
  markRead(row)
}

function handleRowClick(row, column) {
  if (column?.type === 'selection') return
  handleView(row)
}

async function handleRowDelete(row) {
  if (!canDelete.value) return
  const ok = await ElMessageBox.confirm('确认删除该条消息吗？该操作不可恢复。', '删除消息', {
    type: 'warning',
    confirmButtonText: '确认删除',
    cancelButtonText: '取消'
  }).then(() => true).catch(() => false)
  if (!ok) return
  busy.id = row.id
  try {
    await deleteMessages([row.id])
    ElMessage.success('消息已删除')
    await reloadAfterRemove()
  } finally {
    busy.id = ''
  }
}

async function handleBatchDelete() {
  if (!canDelete.value || !selection.value.length) return
  const ids = selection.value.map((row) => row.id)
  const ok = await ElMessageBox.confirm('确认删除选中的 ' + ids.length + ' 条消息吗？该操作不可恢复。', '删除消息', {
    type: 'warning',
    confirmButtonText: '确认删除',
    cancelButtonText: '取消'
  }).then(() => true).catch(() => false)
  if (!ok) return
  clearing.value = true
  try {
    await deleteMessages(ids)
    ElMessage.success('已删除选中的 ' + ids.length + ' 条消息')
    await reloadAfterRemove()
  } finally {
    clearing.value = false
  }
}

async function handleMarkAllRead() {
  const ok = await ElMessageBox.confirm('确定将全部消息标记为已读吗？', '全部已读', {
    type: 'info',
    confirmButtonText: '确认',
    cancelButtonText: '取消'
  }).then(() => true).catch(() => false)
  if (!ok) return
  markingAll.value = true
  try {
    await markAllMessagesRead()
    ElMessage.success('已全部标记为已读')
    await refresh()
    refreshUnread()
  } finally {
    markingAll.value = false
  }
}

async function handleClearAll() {
  if (!canClear.value) return
  const ok = await ElMessageBox.confirm('清空后将删除你的全部消息，且无法恢复，确定继续吗？', '清空消息', {
    type: 'warning',
    confirmButtonText: '确认清空',
    cancelButtonText: '取消'
  }).then(() => true).catch(() => false)
  if (!ok) return
  clearing.value = true
  try {
    await clearMessages()
    ElMessage.success('已清空全部消息')
    await reloadAfterRemove()
  } finally {
    clearing.value = false
  }
}

const detailVisible = ref(false)
const detail = ref(null)
</script>

<style scoped>
/* Figma 56:2 几何：页头 68 / AI 栏 72 / 筛选卡 66 / 表格卡（表头 40、行高 40、分页外框 46 内层 34），块间距 20 */
.message-page {
  gap: 20px;
}

.header-ai-btn {
  width: 136px;
  height: 40px;
  gap: 6px;
  padding: 0 12px;
  color: var(--ink-700);
  background: var(--brand-50);
  border: 1px solid var(--border-strong);
  border-radius: 6px;
}

.filter-extra-btn {
  height: 32px;
}

.table-card {
  padding: 16px;
}

/* 窄屏列宽不被压缩：滚动发生在容器内，不撑破 document（Figma 表格 1590 宽于卡片内容 1574，本就横向滚动） */
.table-scroll {
  width: 100%;
  overflow-x: auto;
  -webkit-overflow-scrolling: touch;
}

.table-scroll :deep(.el-table) {
  min-width: 1590px;
}

.table-card :deep(.el-table .el-table__cell) {
  padding: 8px 0;
}

.table-card :deep(.el-table .cell) {
  padding-left: 8px;
  padding-right: 8px;
}

.table-card :deep(.el-table th.el-table__cell) {
  color: var(--ink-700);
  background: #f5f7fa;
}

.table-card :deep(.el-table td.el-table__cell) {
  border-bottom: 1px solid #f1f5f9;
}

.table-card :deep(.el-table td.el-table__cell .cell) {
  color: #13293d;
}

.table-card :deep(.el-table__body tr) {
  cursor: pointer;
}

.table-card :deep(.status-tag) {
  height: 24px;
  padding: 0 9px;
  gap: 0;
  font-size: 12px;
  font-weight: 400;
  line-height: 12px;
  border: 1px solid var(--border-default);
  border-radius: 4px;
}

.table-card :deep(.status-tag .dot) {
  display: none;
}

.table-card :deep(.el-pagination) {
  justify-content: flex-end;
  gap: 8px;
  padding-top: 12px;
}

.table-card :deep(.el-pagination__total) {
  margin-right: 8px;
  font-size: 14px;
  color: var(--neutral-strong);
}

.table-card :deep(.el-pagination__sizes) {
  margin-right: 0;
}

.table-card :deep(.el-pagination__sizes .el-select) {
  width: 128px;
}

.table-card :deep(.el-pagination__sizes .el-select__wrapper) {
  min-height: 32px;
  border-radius: 4px;
}

.table-card :deep(.el-pagination .btn-prev),
.table-card :deep(.el-pagination .btn-next) {
  width: 32px;
  height: 32px;
  margin: 0;
  border-radius: 2px;
  background: var(--surface-sunken);
}

.table-card :deep(.el-pager li) {
  min-width: 32px;
  height: 32px;
  margin: 0;
  font-size: 14px;
  line-height: 32px;
  color: var(--ink-700);
  background: var(--surface-page);
  border-radius: 2px;
}

.table-card :deep(.el-pager li.is-active) {
  color: #fff;
  background: var(--brand-500);
}

.table-card :deep(.el-pagination__jump) {
  width: 130px;
  margin-left: 8px;
  padding-left: 16px;
}

.table-card :deep(.el-pagination__jump .el-input) {
  width: 56px;
}

.table-card :deep(.el-pagination__jump .el-input__wrapper) {
  height: 34px;
}

.unread-dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--border-strong);
}

.unread-dot.is-unread {
  background: var(--brand-500);
  animation: pulse-dot 1.8s ease-in-out infinite;
}

.unread-title {
  font-weight: 600;
  color: var(--ink-900);
}

.op-cell {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  white-space: nowrap;
}

.op-cell :deep(.el-button) {
  margin-left: 0;
  height: 22px;
  padding: 0 4px;
}

.op-danger {
  color: var(--danger-strong);
}

.message-content {
  white-space: pre-wrap;
  word-break: break-word;
}

.skeleton-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 8px 0;
}

.skeleton-row {
  height: 38px;
  border-radius: var(--radius-sm);
}

.table-stagger :deep(.el-table__body tr) {
  animation: rise-in 0.45s cubic-bezier(0.22, 0.8, 0.3, 1) both;
}

.table-stagger :deep(.el-table__body tr:nth-child(2)) { animation-delay: 0.04s; }
.table-stagger :deep(.el-table__body tr:nth-child(3)) { animation-delay: 0.08s; }
.table-stagger :deep(.el-table__body tr:nth-child(4)) { animation-delay: 0.12s; }

.table-card :deep(.el-table__body tr:hover > td.el-table__cell) {
  background: var(--brand-50);
}

.header-ai-btn:hover,
.filter-extra-btn:hover {
  filter: brightness(0.97);
  transition: filter 0.2s ease;
}

@keyframes pulse-dot {
  0%,
  100% {
    opacity: 1;
  }

  50% {
    opacity: 0.45;
  }
}

@media (prefers-reduced-motion: reduce) {
  .table-stagger :deep(.el-table__body tr) {
    animation: none;
  }

  .unread-dot.is-unread {
    animation: none;
  }

  .header-ai-btn:hover,
  .filter-extra-btn:hover {
    transition: none;
  }
}

@media (width <= 900px) {
  .message-page :deep(.filter-bar__actions) {
    flex-wrap: wrap;
    row-gap: 8px;
  }

  .table-card :deep(.el-pagination) {
    justify-content: flex-start;
    flex-wrap: wrap;
    row-gap: 8px;
    max-width: 100%;
  }

  .table-card :deep(.el-pagination__jump) {
    margin-left: 0;
    padding-left: 0;
  }
}
</style>
