<!-- @AI-GEN:2026-11-23 [UPD] by [Codex] vue_developer - 异常日志页按 Figma 58:2 返工：AI 指令栏 + 内联筛选 + 10 列紧凑表格 + 800 详情弹窗（参数/堆栈） -->
<template>
  <div class="page-shell log-page">
    <PageHeader
      title="异常日志"
      subtitle="统一追踪与分析系统异常"
    >
      <template #actions>
        <el-button
          class="ai-entry"
          @click="focusAi"
        >
          <el-icon :size="16">
            <MagicStick />
          </el-icon>
          <span>AI 日志助手</span>
        </el-button>
      </template>
    </PageHeader>

    <AiAskBar placeholder="例如：查询今天的异常堆栈" />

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
        <span class="filter-field__label">模块</span>
        <el-select
          v-model="query.module"
          class="w180"
          clearable
          placeholder="全部模块"
        >
          <el-option
            v-for="item in MODULE_OPTIONS"
            :key="item"
            :label="item"
            :value="item"
          />
        </el-select>
      </div>
      <div class="filter-field">
        <span class="filter-field__label">操作人</span>
        <el-input
          v-model="query.operatorName"
          class="w126"
          clearable
          placeholder="操作人"
          @keyup.enter="reload(true)"
        />
      </div>
      <div class="filter-field">
        <span class="filter-field__label">异常类型</span>
        <el-input
          v-model="query.exceptionType"
          class="w200"
          clearable
          placeholder="异常类名"
          @keyup.enter="reload(true)"
        />
      </div>
      <div class="filter-field">
        <span class="filter-field__label">时间范围</span>
        <div class="range-field">
          <el-date-picker
            v-model="timeRange"
            type="datetimerange"
            range-separator="-"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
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
          placeholder="操作/描述/URI"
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
          <el-icon :size="16">
            <Download />
          </el-icon>
          <span>导出</span>
        </el-button>
      </div>

      <div class="table-area">
        <div
          v-if="loading && !list.length"
          class="table-skeleton"
          aria-busy="true"
          aria-label="异常日志加载中"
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
          row-class-name="log-row"
          @row-click="openDetail"
        >
          <el-table-column
            label="模块"
            width="130"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ dash(row.module) }}
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="160"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ dash(row.operation) }}
            </template>
          </el-table-column>
          <el-table-column
            label="异常类型"
            width="200"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ dash(row.exceptionType) }}
            </template>
          </el-table-column>
          <el-table-column
            label="异常消息"
            width="250"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ exceptionMessage(row) }}
            </template>
          </el-table-column>
          <el-table-column
            label="操作人ID"
            width="160"
            align="right"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ dash(row.operatorId) }}
            </template>
          </el-table-column>
          <el-table-column
            label="操作人"
            width="110"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ dash(row.operatorName) }}
            </template>
          </el-table-column>
          <el-table-column
            label="请求URI"
            width="190"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ dash(row.requestUri) }}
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
            label="时间"
            width="160"
            prop="createTime"
            sortable
            :sort-method="sortByTime"
          >
            <template #default="{ row }">
              {{ formatDateTime(row.createTime) }}
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="74"
            align="center"
          >
            <template #default="{ row }">
              <button
                type="button"
                class="link-btn"
                aria-label="查看详情"
                @click.stop="openDetail(row)"
              >
                详情
              </button>
            </template>
          </el-table-column>
        </el-table>

        <EmptyState
          v-else
          title="暂无异常日志"
          description="当前筛选条件下没有异常记录，可重置筛选查看全部。"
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

    <el-dialog
      v-model="detailVisible"
      modal-class="log-dialog-overlay"
      width="800px"
      :show-close="false"
      :close-on-click-modal="false"
      @closed="closeDetail"
    >
      <template #header>
        <div class="dlg-head">
          <h3 class="dlg-title">
            异常日志详情
          </h3>
          <span class="error-chip">ERROR</span>
          <button
            type="button"
            class="dlg-close"
            aria-label="关闭详情"
            @click="detailVisible = false"
          >
            <el-icon :size="16">
              <Close />
            </el-icon>
          </button>
        </div>
      </template>

      <div class="dlg-body">
        <div
          v-if="detailLoading"
          class="detail-skeleton"
          aria-busy="true"
        >
          <div
            v-for="n in 4"
            :key="n"
            class="detail-skeleton__row shimmer"
          />
        </div>
        <el-alert
          v-else-if="detailError"
          type="error"
          :title="detailError"
          show-icon
          :closable="false"
        >
          <template #default>
            <el-button
              link
              type="primary"
              @click="retryDetail"
            >
              重试
            </el-button>
          </template>
        </el-alert>
        <template v-else-if="detail">
          <table class="meta-table">
            <tbody>
              <tr>
                <th>所属模块</th>
                <td>{{ dash(detail.module) }}</td>
                <th>异常类型</th>
                <td class="mono">
                  {{ dash(detail.exceptionType) }}
                </td>
              </tr>
              <tr>
                <th>操作人</th>
                <td>{{ dash(detail.operatorName) }}</td>
                <th>追踪 ID</th>
                <td class="mono">
                  {{ dash(detail.requestId) }}
                </td>
              </tr>
              <tr>
                <th>客户端 IP</th>
                <td class="mono">
                  {{ dash(detail.ip) }}
                </td>
                <th>异常时间</th>
                <td>{{ formatDateTime(detail.createTime) }}</td>
              </tr>
              <tr>
                <th>异常描述</th>
                <td colspan="3">
                  {{ exceptionMessage(detail) }}
                </td>
              </tr>
              <tr>
                <th>请求接口</th>
                <td colspan="3">
                  <div class="uri-row">
                    <span class="method-chip">{{ dash(detail.httpMethod) }}</span>
                    <span class="mono uri-text">{{ dash(detail.requestUri) }}</span>
                    <button
                      type="button"
                      class="link-btn link-btn--brand"
                      @click="copyUri"
                    >
                      复制路径
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>

          <section class="code-card code-card--params">
            <div class="code-bar">
              <span class="code-title">请求参数 (JSON)</span>
              <span class="code-meta">{{ paramKeyCount }}</span>
              <span class="code-actions">
                <button
                  type="button"
                  @click="copyParams"
                >
                  复制参数
                </button>
                <button
                  type="button"
                  @click="paramsOpen = !paramsOpen"
                >
                  {{ paramsOpen ? '折叠' : '展开' }}
                </button>
              </span>
            </div>
            <div
              v-show="paramsOpen"
              class="code-body"
            >
              <p
                v-if="!paramLines.length"
                class="code-empty"
              >
                无请求参数
              </p>
              <div
                v-for="(line, index) in paramLines"
                v-else
                :key="index"
                class="code-line"
              >
                <span class="code-ln">{{ index + 1 }}</span>
                <span class="code-text"><span
                  v-for="(tk, ti) in line"
                  :key="ti"
                  :class="'tk-' + tk.cls"
                >{{ tk.text }}</span></span>
              </div>
            </div>
          </section>

          <section class="code-card code-card--stack">
            <div class="code-bar">
              <span class="code-title">异常堆栈</span>
              <span class="code-actions">
                <button
                  type="button"
                  @click="copyStack"
                >
                  复制堆栈
                </button>
                <button
                  type="button"
                  @click="stackOpen = !stackOpen"
                >
                  {{ stackOpen ? '折叠' : '展开' }}
                </button>
              </span>
            </div>
            <div
              v-show="stackOpen"
              class="code-body"
            >
              <div
                v-for="(line, index) in stackLines"
                :key="index"
                class="code-line"
              >
                <span class="code-ln">{{ index + 1 }}</span>
                <span
                  class="code-text"
                  :class="index === 0 ? 'stack-first' : 'stack-rest'"
                >{{ line }}</span>
              </div>
            </div>
          </section>
        </template>
      </div>

      <template #footer>
        <div class="dlg-foot">
          <el-button
            class="btn-secondary"
            @click="copyFullLog"
          >
            复制完整日志
          </el-button>
          <el-button
            type="primary"
            class="btn-primary"
            @click="detailVisible = false"
          >
            关闭
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
// @AI-GEN:2026-11-23 [UPD] by [Codex] vue_developer - 异常日志逻辑：分页/内联筛选/导出/详情弹窗（参数+堆栈复制），序号守卫丢弃过期响应
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Close, Download, MagicStick } from '@element-plus/icons-vue'
import {
  AiAskBar,
  EmptyState,
  FilterBar,
  PageHeader,
  formatDateTime,
  useTablePage
} from '@web/shared'
import { fetchExceptionLogsForExport, getExceptionLogDetail, getExceptionLogPage } from '../api/log'

const MODULE_OPTIONS = ['用户管理', '角色管理', '数据仓库', '驾驶舱', '系统配置', '日志管理']

const dash = (value) => (value === null || value === undefined || value === '' ? '-' : value)
const exceptionMessage = (row) => dash(row?.message ?? row?.exceptionMessage)

function focusAi() {
  document.querySelector('.ai-ask__input input')?.focus()
}

// 序号守卫：快速连续搜索时，旧响应不覆盖新结果（SPEC-VUE-DEVELOPMENT-06）
let loadSeq = 0
async function loader(params) {
  const seq = ++loadSeq
  const res = await getExceptionLogPage(params)
  if (seq !== loadSeq) return { data: { records: list.value, total: total.value } }
  return res
}

const { loading, list, total, query, load } = useTablePage(
  loader,
  { keyword: '', module: '', operatorName: '', exceptionType: '', startTime: '', endTime: '' },
  { immediate: false }
)

const loadError = ref('')

const timeRange = computed({
  get() {
    return query.startTime && query.endTime ? [query.startTime, query.endTime] : null
  },
  set(value) {
    query.startTime = value?.[0] ?? ''
    query.endTime = value?.[1] ?? ''
  }
})

async function reload(resetPage = false) {
  loadError.value = ''
  try {
    await load(resetPage)
  } catch (error) {
    loadError.value = error?.message || '异常日志加载失败，请重试'
  }
}

function handleReset() {
  query.keyword = ''
  query.module = ''
  query.operatorName = ''
  query.exceptionType = ''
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
  const header = ['模块', '操作', '异常类型', '异常消息', '操作人ID', '操作人', '请求URI', 'IP', '时间']
  const body = rows.map((row) => [
    row.module,
    row.operation,
    row.exceptionType,
    row.message ?? row.exceptionMessage,
    row.operatorId,
    row.operatorName,
    row.requestUri,
    row.ip,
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
    const rows = await fetchExceptionLogsForExport({
      keyword: query.keyword,
      module: query.module,
      operatorName: query.operatorName,
      exceptionType: query.exceptionType,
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
    link.download = '异常日志_' + formatDateTime(new Date()).replace(/[- :]/g, '') + '.csv'
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.URL.revokeObjectURL(url)
    ElMessage.success('已导出 ' + rows.length + ' 条异常日志，文件已下载')
  } catch {
    // 失败提示由请求层统一处理，这里保留页面状态
  } finally {
    clearTimeout(longTaskTip)
    exporting.value = false
  }
}

const detailVisible = ref(false)
const detailLoading = ref(false)
const detailError = ref('')
const detail = ref(null)
const activeRow = ref(null)
const paramsOpen = ref(true)
const stackOpen = ref(true)
let detailSeq = 0

async function openDetail(row) {
  activeRow.value = row
  detail.value = row
  detailError.value = ''
  paramsOpen.value = true
  stackOpen.value = true
  detailVisible.value = true
  const seq = ++detailSeq
  detailLoading.value = true
  try {
    const res = await getExceptionLogDetail(row.id)
    if (seq === detailSeq) detail.value = res?.data ?? row
  } catch (error) {
    if (seq === detailSeq) detailError.value = error?.message || '详情加载失败，请重试'
  } finally {
    if (seq === detailSeq) detailLoading.value = false
  }
}

function retryDetail() {
  if (activeRow.value) openDetail(activeRow.value)
}

function closeDetail() {
  detailSeq += 1
  detailLoading.value = false
  detailError.value = ''
}

const paramText = computed(() => {
  const value = detail.value?.requestParams
  if (value === null || value === undefined || value === '') return ''
  try {
    return JSON.stringify(JSON.parse(value), null, 2)
  } catch {
    return String(value)
  }
})

const paramKeyCount = computed(() => {
  try {
    const parsed = JSON.parse(paramText.value || '{}')
    if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
      return Object.keys(parsed).length + ' keys'
    }
  } catch {
    // 非 JSON 文本不展示 key 统计
  }
  return '-'
})

function tokenizeLine(line) {
  const tokens = []
  const re = /("(?:\\.|[^"\\])*")(\s*:)?|(-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)|\b(true|false|null)\b|([{}[\],:])/g
  let last = 0
  let match = re.exec(line)
  while (match) {
    if (match.index > last) tokens.push({ text: line.slice(last, match.index), cls: 'plain' })
    if (match[1]) tokens.push({ text: match[1], cls: match[2] ? 'key' : 'str' })
    else if (match[3]) tokens.push({ text: match[3], cls: 'num' })
    else if (match[4]) tokens.push({ text: match[4], cls: 'lit' })
    else tokens.push({ text: match[0], cls: 'punct' })
    last = re.lastIndex
    match = re.exec(line)
  }
  if (last < line.length) tokens.push({ text: line.slice(last), cls: 'plain' })
  return tokens
}

const paramLines = computed(() => {
  if (!paramText.value) return []
  return paramText.value.split('\n').map((line) => tokenizeLine(line))
})

const stackLines = computed(() => {
  const value = detail.value?.stackTrace
  if (!value) return []
  return String(value).split('\n')
})

async function copyText(text, okMessage) {
  if (!text) {
    ElMessage.warning('当前没有可复制的内容')
    return
  }
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
    } else {
      const area = document.createElement('textarea')
      area.value = text
      area.style.position = 'fixed'
      area.style.opacity = '0'
      document.body.appendChild(area)
      area.select()
      document.execCommand('copy')
      area.remove()
    }
    ElMessage.success(okMessage)
  } catch {
    ElMessage.error('复制失败，请手动选择文本')
  }
}

function copyParams() {
  copyText(paramText.value, '请求参数已复制')
}

function copyStack() {
  copyText(detail.value?.stackTrace, '异常堆栈已复制')
}

function copyUri() {
  copyText(detail.value?.requestUri, '请求路径已复制')
}

function copyFullLog() {
  const row = detail.value
  if (!row) return
  const lines = [
    '异常日志详情',
    '所属模块：' + dash(row.module),
    '异常类型：' + dash(row.exceptionType),
    '操作人：' + dash(row.operatorName) + '（' + dash(row.operatorId) + '）',
    '追踪 ID：' + dash(row.requestId),
    '客户端 IP：' + dash(row.ip),
    '异常时间：' + formatDateTime(row.createTime),
    '异常描述：' + exceptionMessage(row),
    '请求接口：' + dash(row.httpMethod) + ' ' + dash(row.requestUri),
    '请求参数：' + (paramText.value || '-'),
    '异常堆栈：',
    dash(row.stackTrace)
  ]
  copyText(lines.join('\n'), '完整日志已复制')
}

onMounted(() => reload())

onBeforeUnmount(() => {
  loadSeq += 1
  detailSeq += 1
})
</script>

<style scoped>
.log-page {
  gap: 20px;
  background: #f4f8fc;
  min-width: 0;
  overflow-x: clip;
}

/* AI 栏局部覆盖（Figma 58:2）：label Medium、badge Regular、placeholder #64748b */
.log-page :deep(.ai-ask .ai-ask__label) {
  font-weight: 500;
}

.log-page :deep(.ai-ask .ai-ask__badge) {
  font-weight: 400;
}

.log-page :deep(.ai-ask .ai-ask__input .el-input__inner::placeholder) {
  color: #64748b;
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
  line-height: 32px;
  color: #606266;
  text-align: right;
  white-space: nowrap;
}

.log-filter :deep(.filter-field .el-input__wrapper),
.log-filter :deep(.filter-field .el-select__wrapper) {
  border-radius: 4px;
}

.log-filter :deep(.filter-field .el-input),
.log-filter :deep(.filter-field .el-select) {
  width: 200px;
}

.log-filter :deep(.filter-field .w180) {
  width: 180px;
}

.log-filter :deep(.filter-field .w126) {
  width: 126px;
}

.log-filter :deep(.filter-field .w186) {
  width: 186px;
}

.range-field {
  display: flex;
  align-items: center;
}

.log-filter :deep(.range-field .el-date-editor.el-range-editor) {
  width: 292px;
  height: 32px;
  border-radius: 6px;
  padding: 0 10px;
  box-shadow: 0 0 0 1px var(--border-strong) inset;
}

.log-filter :deep(.range-field .el-range-input) {
  width: 115px;
  font-size: 14px;
  text-align: center;
}

.log-filter :deep(.range-field .el-range-separator) {
  padding: 0 5px;
  color: #30343b;
  font-size: 14px;
}

.table-card {
  height: 562px;
  padding: 16px;
  overflow: hidden;
  border-color: #dce6f2;
  border-radius: 12px;
}

.table-toolbar {
  display: flex;
  align-items: center;
  height: 32px;
  margin-bottom: 12px;
}

.export-btn {
  width: 74px;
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
  --el-table-border-color: #ebeef5;
}

.log-table :deep(.el-table__cell) {
  height: 40px;
  border-bottom: 1px solid #ebeef5;
}

.log-table :deep(th.el-table__cell) {
  font-size: 12px;
  font-weight: 500;
  color: #1f2937;
}

.log-table :deep(.cell) {
  padding: 0 8px;
  font-size: 14px;
  line-height: 23px;
  color: #1f2937;
}

.log-table :deep(.el-table__row) {
  cursor: pointer;
}

.link-btn {
  padding: 0;
  border: none;
  background: none;
  font-size: 14px;
  line-height: 22px;
  color: var(--ink-500);
  cursor: pointer;
}

.link-btn:hover {
  color: var(--brand-600);
}

.link-btn--brand {
  margin-left: 8px;
  color: var(--brand-500);
  font-size: 12px;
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
  color: #606266;
}

.pager-row :deep(.el-pagination__sizes .el-select) {
  width: 128px;
  height: 32px;
}

.pager-row :deep(.el-pagination__sizes .el-select__wrapper) {
  min-height: 32px;
  border-radius: 4px;
  box-shadow: 0 0 0 1px var(--border-strong) inset;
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
  color: #30343b;
  font-size: 14px;
}

.pager-row :deep(.el-pager li.is-active) {
  border-radius: 2px;
  background: var(--brand-500);
  color: #fff;
}

.pager-row :deep(.el-pagination__jump) {
  margin-left: auto;
  color: #606266;
}

.pager-row :deep(.el-pagination__jump .el-input) {
  width: 56px;
}

.pager-row :deep(.el-pagination__jump .el-input__wrapper) {
  height: 32px;
  border-radius: 4px;
  box-shadow: 0 0 0 1px var(--border-strong) inset;
}

.pager-row :deep(.el-pagination__jump .el-input__inner) {
  color: #606266;
  text-align: center;
}

.load-alert {
  border-radius: var(--radius-md);
}

.dlg-head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.dlg-title {
  margin: 0;
  font-size: 15px;
  font-weight: 500;
  color: var(--ink-900);
}

.error-chip {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border: 1px solid transparent;
  border-radius: 4px;
  background: #fef2f2;
  color: #dc2626;
  font-family: 'JetBrains Mono', 'SFMono-Regular', Consolas, monospace;
  font-size: 11px;
  font-weight: 500;
}

.dlg-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  margin-left: auto;
  padding: 0;
  color: var(--ink-500);
  background: none;
  border: none;
  border-radius: 6px;
  cursor: pointer;
}

.dlg-close:hover {
  color: var(--ink-900);
  background: #f1f5f9;
}

.dlg-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 20px 24px;
}

.detail-skeleton {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.detail-skeleton__row {
  height: 41px;
  border-radius: 6px;
}

.mono {
  font-family: 'JetBrains Mono', 'SFMono-Regular', Consolas, monospace;
}

.method-chip {
  display: inline-flex;
  align-items: center;
  height: 20px;
  padding: 0 6px;
  border-radius: 3px;
  background: var(--brand-50);
  color: var(--brand-500);
  font-family: 'JetBrains Mono', 'SFMono-Regular', Consolas, monospace;
  font-size: 10.5px;
  font-weight: 600;
}

.uri-text {
  font-size: 12.5px;
  color: #1e293b;
  word-break: break-all;
}

.uri-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.uri-row .link-btn--brand {
  margin-left: auto;
  font-size: 12px;
}

.code-card {
  overflow: hidden;
  border: 1px solid #1e293b;
  border-radius: 8px;
  background: #0f172a;
}

.code-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 36px;
  padding: 0 14px;
  background: #1e293b;
}

.code-title {
  font-size: 12.5px;
  font-weight: 500;
  color: #e2e8f0;
}

.code-meta {
  font-size: 11px;
  color: #94a3b8;
}

.code-actions {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-left: auto;
}

.code-actions button {
  padding: 0;
  border: none;
  background: none;
  color: #cbd5e1;
  font-size: 11.5px;
  cursor: pointer;
}

.code-actions button:hover {
  color: #fff;
}

.code-card--params .code-body {
  max-height: 129px;
}

.code-card--stack .code-body {
  max-height: 108px;
}

.code-body {
  overflow: auto;
  padding: 12px 14px;
}

.code-line {
  display: flex;
  gap: 12px;
  height: 21px;
  font-family: 'JetBrains Mono', 'SFMono-Regular', Consolas, monospace;
  font-size: 12.5px;
  line-height: 21px;
  white-space: pre;
}

.code-ln {
  width: 18px;
  flex-shrink: 0;
  color: #94a3b8;
  font-size: 11px;
  text-align: right;
}

.code-text {
  color: #e2e8f0;
}

.tk-key { color: #7dd3fc; }
.tk-str { color: #6ee7b7; }
.tk-num { color: #fcd34d; }
.tk-lit { color: #d8b4fe; }
.tk-punct { color: #94a3b8; }
.tk-plain { color: #e2e8f0; }

.stack-first {
  color: #6ee7b7;
  font-size: 12.5px;
}

.stack-rest {
  color: #e2e8f0;
  font-size: 12px;
}

.code-empty {
  margin: 0;
  padding: 0;
  font-size: 12.5px;
  color: #94a3b8;
}

.dlg-foot {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  height: 64px;
  padding: 0 24px;
  background: #f8fafc;
  border-top: 1px solid var(--border-default);
}

.btn-secondary,
.btn-primary {
  height: 32px;
  padding: 0 12px;
  font-size: 13px;
  font-weight: 500;
  border-radius: var(--radius-sm);
}

.btn-secondary {
  min-width: 108px;
  color: var(--ink-700);
  background: #fff;
  border: 1px solid var(--border-strong);
}

.btn-primary {
  min-width: 76px;
  color: #fff;
  background: var(--brand-500);
  border: 1px solid var(--brand-500);
}

@media (width <= 900px) {
  .table-card {
    height: auto;
    overflow: hidden;
  }

  /* 表格保持 Figma 列宽，横向滚动收敛在卡片内，不撑破 document */
  .table-area {
    overflow-x: auto;
    -webkit-overflow-scrolling: touch;
  }

  .log-table {
    min-width: 1574px;
  }

  .log-filter :deep(.filter-bar__fields) {
    flex-direction: column;
    align-items: stretch;
  }

  .filter-field {
    flex-direction: column;
    align-items: stretch;
    height: auto;
    gap: 6px;
    width: 100%;
  }

  .filter-field__label {
    padding-right: 0;
    text-align: left;
  }

  .log-filter :deep(.filter-field .el-input),
  .log-filter :deep(.filter-field .el-select),
  .log-filter :deep(.range-field .el-date-editor.el-range-editor) {
    width: 100%;
    min-width: 0;
  }

  .range-field {
    width: 100%;
    min-width: 0;
  }

  .pager-row {
    height: auto;
    flex-wrap: wrap;
    padding-bottom: 12px;
  }

  .pager-row :deep(.el-pagination) {
    flex-wrap: wrap;
    row-gap: 8px;
  }

  .pager-row :deep(.el-pagination__jump) {
    margin-left: 0;
  }

  .log-page :deep(.page-header__actions) {
    flex-wrap: wrap;
    max-width: 100%;
  }

  .ai-entry {
    width: auto;
    max-width: 100%;
  }
}
</style>

<style>
/* 弹窗被 teleport 到 body，结构样式走全局并限定在本次弹窗遮罩内 */
.log-dialog-overlay .el-dialog {
  width: 800px;
  padding: 0;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  box-shadow: 0 18px 40px -8px rgb(15 23 41 / 18%);
}

.log-dialog-overlay .el-dialog__header {
  margin: 0;
  padding: 0 24px;
  height: 56px;
  display: flex;
  align-items: center;
  border-bottom: 1px solid #f1f5f9;
}

.log-dialog-overlay .el-dialog__headerbtn {
  display: none;
}

.log-dialog-overlay .el-dialog__body {
  padding: 0;
}

.log-dialog-overlay .el-dialog__footer {
  padding: 0;
}

.log-dialog-overlay .meta-table {
  width: 100%;
  table-layout: fixed;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  border-collapse: separate;
  border-spacing: 0;
  overflow: hidden;
}

.log-dialog-overlay .meta-table th,
.log-dialog-overlay .meta-table td {
  height: 41px;
  padding: 8px 14px;
  border-bottom: 1px solid #e2e8f0;
  border-right: 1px solid #e2e8f0;
  font-size: 13px;
  text-align: left;
  vertical-align: middle;
  word-break: break-all;
}

.log-dialog-overlay .meta-table tr:last-child th,
.log-dialog-overlay .meta-table tr:last-child td {
  border-bottom: none;
}

.log-dialog-overlay .meta-table th {
  width: 112px;
  background: #f8fafc;
  font-weight: 400;
  color: #64748b;
}

.log-dialog-overlay .meta-table td {
  background: #fff;
  color: #1e293b;
}

.log-dialog-overlay .meta-table td:last-child,
.log-dialog-overlay .meta-table th:last-child {
  border-right: none;
}

@media (width <= 860px) {
  .log-dialog-overlay .el-dialog {
    width: calc(100vw - 32px) !important;
  }
}
</style>

