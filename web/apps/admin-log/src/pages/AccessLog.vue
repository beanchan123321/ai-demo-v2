<!-- @AI-GEN:2026-11-23 [UPD] by [Codex] vue_developer - 访问审计页按 Figma 59:2 返工：AI 审计助手 + 内联筛选 + 8 列表格（原因/权限合并结果） -->
<template>
  <div class="page-shell log-page">
    <PageHeader
      title="访问审计"
      subtitle="统一审计系统访问与权限行为"
    >
      <template #actions>
        <el-button
          class="ai-entry"
          @click="focusAi"
        >
          <el-icon :size="16">
            <MagicStick />
          </el-icon>
          <span>AI 审计助手</span>
        </el-button>
      </template>
    </PageHeader>

    <AiAskBar placeholder="例如：查询被拒绝的访问请求" />

    <p class="scroll-hint">
      表格支持横向滚动，查看完整字段与操作
    </p>

    <FilterBar
      class="log-filter"
      :loading="loading"
      @search="reload(true)"
      @reset="handleReset"
    >
      <div class="filter-field">
        <span class="filter-field__label">用户名</span>
        <el-input
          v-model="query.username"
          class="w166"
          clearable
          placeholder="用户名"
          @keyup.enter="reload(true)"
        />
      </div>
      <div class="filter-field">
        <span class="filter-field__label">访问URI</span>
        <el-input
          v-model="query.accessUri"
          class="w218"
          clearable
          placeholder="访问路径"
          @keyup.enter="reload(true)"
        />
      </div>
      <div class="filter-field">
        <span class="filter-field__label">时间范围</span>
        <div class="range-field">
          <el-date-picker
            v-model="query.startTime"
            type="datetime"
            placeholder="开始时间"
            value-format="YYYY-MM-DD HH:mm:ss"
          />
          <span class="range-sep">-</span>
          <el-date-picker
            v-model="query.endTime"
            type="datetime"
            placeholder="结束时间"
            value-format="YYYY-MM-DD HH:mm:ss"
          />
        </div>
      </div>
      <div class="filter-field">
        <span class="filter-field__label">关键词</span>
        <el-input
          v-model="query.keyword"
          class="w186"
          clearable
          placeholder="URI/用户名/权限/IP"
          @keyup.enter="reload(true)"
        />
      </div>
    </FilterBar>

    <el-alert
      v-if="loadError"
      class="load-alert"
      type="error"
      :title="loadError"
      show-icon
      :closable="false"
    >
      <template #default>
        <el-button
          link
          type="primary"
          @click="reload()"
        >
          重试
        </el-button>
      </template>
    </el-alert>

    <section class="panel-card table-card">
      <div class="table-toolbar">
        <el-button
          class="export-btn"
          :loading="exporting"
          @click="handleExport"
        >
          导出
        </el-button>
      </div>

      <div class="table-area">
        <div
          v-if="loading && !list.length"
          class="table-skeleton"
          aria-busy="true"
          aria-label="访问审计加载中"
        >
          <div
            v-for="n in 6"
            :key="n"
            class="skeleton-row shimmer"
          />
        </div>

        <el-table
          v-else-if="list.length"
          :data="list"
          class="log-table"
        >
          <el-table-column
            label="用户ID"
            width="180"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ dash(row.userId) }}
            </template>
          </el-table-column>
          <el-table-column
            label="用户名"
            width="130"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ dash(row.username) }}
            </template>
          </el-table-column>
          <el-table-column
            label="访问URI"
            width="350"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ dash(row.requestUri) }}
            </template>
          </el-table-column>
          <el-table-column
            label="方法"
            width="90"
          >
            <template #default="{ row }">
              {{ dash(row.httpMethod) }}
            </template>
          </el-table-column>
          <el-table-column
            label="原因/权限"
            width="251"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span class="reason-cell">
                <StatusTag
                  :label="row.result === 'DENIED' ? '拒绝' : '放行'"
                  :tone="row.result === 'DENIED' ? 'danger' : 'success'"
                />
                <span class="reason-text">{{ dash(row.reason) }}</span>
              </span>
            </template>
          </el-table-column>
          <el-table-column
            label="IP"
            width="140"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ dash(row.ip) }}
            </template>
          </el-table-column>
          <el-table-column
            label="User-Agent"
            width="263"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ dash(row.userAgent) }}
            </template>
          </el-table-column>
          <el-table-column
            label="时间"
            width="170"
            prop="createTime"
            sortable
            :sort-method="sortByTime"
          >
            <template #default="{ row }">
              {{ formatDateTime(row.createTime) }}
            </template>
          </el-table-column>
        </el-table>

        <EmptyState
          v-else
          title="暂无访问记录"
          description="当前筛选条件下没有审计记录，可重置筛选查看全部。"
        >
          <el-button @click="handleReset">
            重置筛选
          </el-button>
        </EmptyState>
      </div>

      <div
        v-if="total > 0"
        class="pager-row"
      >
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="reload(true)"
          @current-change="reload()"
        />
      </div>
    </section>
  </div>
</template>

<script setup>
// @AI-GEN:2026-11-23 [UPD] by [Codex] vue_developer - 访问审计逻辑：分页/内联筛选/导出，结果与原因合并展示，序号守卫丢弃过期响应
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { MagicStick } from '@element-plus/icons-vue'
import {
  AiAskBar,
  EmptyState,
  FilterBar,
  PageHeader,
  StatusTag,
  formatDateTime,
  useTablePage
} from '@web/shared'
import { fetchAccessLogsForExport, getAccessLogPage } from '../api/log'

const dash = (value) => (value === null || value === undefined || value === '' ? '-' : value)

function focusAi() {
  document.querySelector('.ai-ask__input input')?.focus()
}

// 序号守卫：快速连续搜索时，旧响应不覆盖新结果（SPEC-VUE-DEVELOPMENT-06）
let loadSeq = 0
async function loader(params) {
  const seq = ++loadSeq
  const res = await getAccessLogPage(params)
  if (seq !== loadSeq) return { data: { records: list.value, total: total.value } }
  return res
}

const { loading, list, total, query, load } = useTablePage(
  loader,
  { keyword: '', username: '', accessUri: '', startTime: '', endTime: '' },
  { immediate: false }
)

const loadError = ref('')

async function reload(resetPage = false) {
  loadError.value = ''
  try {
    await load(resetPage)
  } catch (error) {
    loadError.value = error?.message || '访问审计加载失败，请重试'
  }
}

function handleReset() {
  query.keyword = ''
  query.username = ''
  query.accessUri = ''
  query.startTime = ''
  query.endTime = ''
  reload(true)
}

function sortByTime(a, b) {
  const left = new Date(a?.createTime ?? 0).getTime()
  const right = new Date(b?.createTime ?? 0).getTime()
  return left - right
}

const exporting = ref(false)

function buildCsv(rows) {
  const header = ['用户ID', '用户名', '访问URI', '方法', '结果', '原因/权限', 'IP', 'User-Agent', '时间']
  const body = rows.map((row) => [
    row.userId,
    row.username,
    row.requestUri,
    row.httpMethod,
    row.result === 'DENIED' ? '拒绝' : '放行',
    row.reason,
    row.ip,
    row.userAgent,
    formatDateTime(row.createTime)
  ])
  return [header, ...body]
    .map((cols) => cols.map((cell) => '"' + String(cell ?? '').replace(/"/g, '""') + '"').join(','))
    .join('\r\n')
}

async function handleExport() {
  if (exporting.value) return
  exporting.value = true
  const longTaskTip = setTimeout(() => {
    ElMessage.info('导出已提交，可在消息中心查看')
  }, 30000)
  try {
    const rows = await fetchAccessLogsForExport({
      keyword: query.keyword,
      username: query.username,
      accessUri: query.accessUri,
      startTime: query.startTime,
      endTime: query.endTime
    })
    if (!rows.length) {
      ElMessage.warning('当前筛选条件下没有可导出的日志')
      return
    }
    const blob = new Blob(['\ufeff' + buildCsv(rows)], { type: 'text/csv;charset=utf-8' })
    const url = window.URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = '访问审计_' + formatDateTime(new Date()).replace(/[- :]/g, '') + '.csv'
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.URL.revokeObjectURL(url)
    ElMessage.success('已导出 ' + rows.length + ' 条访问审计记录，文件已下载')
  } catch {
    // 失败提示由请求层统一处理，这里保留页面状态
  } finally {
    clearTimeout(longTaskTip)
    exporting.value = false
  }
}

onMounted(() => reload())

onBeforeUnmount(() => {
  loadSeq += 1
})
</script>

<style scoped>
.log-page {
  gap: 20px;
}

.ai-entry {
  width: 136px;
  height: 40px;
  gap: 6px;
  padding: 0 12px;
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-700);
  background: var(--brand-50);
  border: 1px solid var(--border-strong);
  border-radius: var(--radius-sm);
}

.ai-entry:hover {
  color: var(--brand-600);
  background: var(--brand-100);
  border-color: var(--brand-500);
}

.scroll-hint {
  margin: 0;
  font-size: 12px;
  line-height: 18px;
  color: var(--ink-500);
}

.log-filter {
  min-height: 68px;
  padding: 16px;
}

.log-filter :deep(.filter-bar__fields) {
  gap: 16px;
}

.filter-field {
  display: flex;
  align-items: center;
  height: 34px;
}

.filter-field__label {
  padding-right: 12px;
  font-size: 14px;
  line-height: 22px;
  color: var(--ink-700);
  white-space: nowrap;
}

.log-filter :deep(.filter-field .el-input),
.log-filter :deep(.filter-field .el-select) {
  width: 200px;
}

.log-filter :deep(.filter-field .w166) {
  width: 166px;
}

.log-filter :deep(.filter-field .w218) {
  width: 218px;
}

.log-filter :deep(.filter-field .w186) {
  width: 186px;
}

.range-field {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 292px;
}

.log-filter :deep(.range-field .el-date-editor.el-input) {
  width: 140px;
}

.range-sep {
  font-size: 14px;
  color: var(--ink-400);
}

.table-card {
  padding: 16px;
}

.table-toolbar {
  display: flex;
  align-items: center;
  height: 32px;
  margin-bottom: 12px;
}

.export-btn {
  min-width: 74px;
  height: 32px;
  padding: 0 12px;
  font-size: 14px;
  font-weight: 500;
  color: #fff;
  background: var(--brand-500);
  border: 1px solid var(--brand-500);
  border-radius: var(--radius-sm);
}

.export-btn:hover {
  background: var(--brand-600);
  border-color: var(--brand-600);
}

.table-area {
  min-height: 440px;
}

.table-skeleton {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-top: 8px;
}

.skeleton-row {
  height: 32px;
  border-radius: 6px;
}

.log-table {
  width: 100%;
}

.log-table :deep(.el-table__cell) {
  height: 40px;
  padding: 0;
  border-bottom: 1px solid #ebeef5;
}

.log-table :deep(th.el-table__cell) {
  background: #f8fafc;
  font-size: 12px;
  font-weight: 500;
  color: #1f2937;
}

.log-table :deep(.cell) {
  padding: 0 8px;
  font-size: 14px;
  line-height: 22px;
  color: #1f2937;
}

.log-table :deep(.status-tag) {
  height: 20px;
  padding: 0 6px;
  gap: 4px;
  border: 1px solid transparent;
  border-radius: 4px;
  font-size: 12px;
  font-weight: 500;
}

.log-table :deep(.status-tag.tone-success) {
  color: #047857;
  background: #f0f9eb;
  border-color: #e1f3d8;
}

.log-table :deep(.status-tag.tone-danger) {
  color: #b91c1c;
  background: #fef2f2;
  border-color: #fecaca;
}

.log-table :deep(.status-tag .dot) {
  width: 5px;
  height: 5px;
}

.reason-cell {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  max-width: 100%;
}

.reason-text {
  overflow: hidden;
  color: var(--ink-700);
  font-size: 14px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pager-row {
  display: flex;
  align-items: center;
  height: 46px;
  padding-top: 12px;
}

.pager-row :deep(.el-pagination) {
  width: 100%;
  justify-content: flex-start;
  gap: 8px;
  padding: 0;
  font-size: 14px;
  color: var(--ink-700);
}

.pager-row :deep(.el-pagination__total) {
  height: 19px;
  line-height: 19px;
  color: var(--ink-700);
}

.pager-row :deep(.el-pagination__sizes .el-select) {
  width: 128px;
  height: 32px;
}

.pager-row :deep(.el-pagination__sizes .el-select__wrapper) {
  min-height: 32px;
}

.pager-row :deep(.btn-prev),
.pager-row :deep(.btn-next),
.pager-row :deep(.el-pager li) {
  width: 32px;
  min-width: 32px;
  height: 32px;
  margin: 0 4px;
  border-radius: 6px;
  background: #f1f5f9;
  color: var(--ink-700);
  font-size: 14px;
}

.pager-row :deep(.el-pager li.is-active) {
  border-radius: 2px;
  background: var(--brand-500);
  color: #fff;
}

.pager-row :deep(.el-pagination__jump) {
  margin-left: auto;
  color: var(--ink-700);
}

.load-alert {
  border-radius: var(--radius-md);
}

@media (width <= 900px) {
  .log-filter :deep(.filter-bar__fields) {
    flex-direction: column;
    align-items: stretch;
  }

  .filter-field {
    width: 100%;
  }

  .log-filter :deep(.filter-field .el-input),
  .log-filter :deep(.filter-field .el-select),
  .log-filter :deep(.range-field .el-date-editor.el-input) {
    width: 100%;
  }

  .range-field {
    width: 100%;
  }
}
</style>

