<!-- @AI-GEN:2026-11-23 [REWORK] by [Codex] vue_developer - 驾驶舱管理对齐 Figma 43:2：紧凑筛选行 + 5列卡片网格（312x202），移除 PageHeader/StatCard/AiAskBar/表格视图 -->
<template>
  <div class="page-shell bi-page">
    <div class="bi-toolbar">
      <div class="bi-toolbar__filters">
        <el-input
          v-model="query.keyword"
          class="bi-search"
          :prefix-icon="Search"
          placeholder="搜索驾驶舱..."
          clearable
          @keyup.enter="handleSearch"
        />
        <el-button
          type="primary"
          @click="handleSearch"
        >
          <el-icon><Search /></el-icon>
          <span>搜索</span>
        </el-button>
        <el-button
          class="bi-reset-btn"
          @click="resetFilters"
        >
          <el-icon><Refresh /></el-icon>
          <span>重置</span>
        </el-button>
        <div class="bi-sort-group">
          <el-select
            v-model="draftSort"
            class="bi-sort-field"
          >
            <el-option
              label="创建时间"
              value="createTime"
            />
            <el-option
              label="更新时间"
              value="updateTime"
            />
            <el-option
              label="名称"
              value="name"
            />
          </el-select>
          <el-select
            v-model="draftOrder"
            class="bi-sort-order"
          >
            <el-option
              label="降序"
              value="desc"
            />
            <el-option
              label="升序"
              value="asc"
            />
          </el-select>
        </div>
      </div>
      <el-button
        type="primary"
        @click="openCreate"
      >
        <el-icon><Plus /></el-icon>
        <span>新建大屏</span>
      </el-button>
    </div>

    <div
      v-if="loadError"
      class="load-error panel-card"
    >
      <el-alert
        :title="loadError"
        type="error"
        :closable="false"
        show-icon
      />
      <el-button
        size="small"
        @click="load(true)"
      >
        重新加载
      </el-button>
    </div>

    <section class="content-card">
      <div
        v-if="loading"
        class="bi-grid"
        aria-busy="true"
      >
        <div
          v-for="n in 10"
          :key="n"
          class="bi-card skeleton-card"
        >
          <div class="skeleton-thumb shimmer" />
          <div class="skeleton-line shimmer" />
        </div>
      </div>
      <div
        v-else
        class="bi-grid"
      >
        <article
          v-for="item in sortedList"
          :key="item.id"
          class="bi-card panel-card hover-lift"
        >
          <button
            type="button"
            class="bi-card__thumb"
            :aria-label="'预览驾驶舱 ' + item.name"
            @click="openPreview(item)"
          >
            <span
              class="snap"
              aria-hidden="true"
            >
              <span class="snap__panel">
                <i
                  v-for="n in 7"
                  :key="n"
                  class="snap__row"
                  :style="{ width: rowWidth(item, n) }"
                />
              </span>
              <span class="snap__panel snap__panel--chart">
                <span class="snap__bars">
                  <i
                    v-for="n in 6"
                    :key="n"
                    class="snap__bar"
                    :style="{ height: barHeight(item, n) }"
                  />
                </span>
              </span>
            </span>
            <span
              class="bi-card__badge"
              :class="statusOf(item) === 1 ? 'is-published' : 'is-draft'"
            >
              {{ statusOf(item) === 1 ? '已发布' : '草稿' }}
            </span>
          </button>
          <footer class="bi-card__footer">
            <h3
              class="bi-card__name"
              :title="item.name"
            >
              {{ textOrDash(item.name) }}
            </h3>
            <div class="bi-card__actions">
              <button
                type="button"
                class="bi-icon-btn"
                :disabled="isItemBusy(item)"
                aria-label="编辑"
                @click="openEdit(item)"
              >
                <el-icon><EditPen /></el-icon>
              </button>
              <button
                type="button"
                class="bi-icon-btn"
                aria-label="预览"
                @click="openPreview(item)"
              >
                <el-icon><View /></el-icon>
              </button>
              <el-dropdown
                trigger="click"
                @command="(cmd) => handleCardCommand(cmd, item)"
              >
                <button
                  type="button"
                  class="bi-icon-btn"
                  :disabled="isItemBusy(item)"
                  aria-label="更多操作"
                >
                  <el-icon><MoreFilled /></el-icon>
                </button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item
                      v-if="statusOf(item) !== 1"
                      command="publish"
                    >
                      发布
                    </el-dropdown-item>
                    <el-dropdown-item command="delete">
                      删除
                    </el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
          </footer>
        </article>
        <EmptyState
          v-if="!sortedList.length"
          class="grid-empty"
          title="暂无驾驶舱"
          description="调整搜索条件后重试，或先创建一个驾驶舱。"
        >
          <el-button
            size="small"
            @click="resetFilters"
          >
            重置筛选
          </el-button>
        </EmptyState>
      </div>
    </section>

    <div
      v-if="total > query.pageSize"
      class="pager panel-card"
    >
      <el-pagination
        v-model:current-page="query.pageNum"
        background
        layout="total, prev, pager, next"
        :total="total"
        @current-change="load()"
      />
    </div>

    <el-dialog
      v-model="previewVisible"
      :title="previewPanel ? '驾驶舱预览 · ' + previewPanel.name : '驾驶舱预览'"
      fullscreen
      append-to-body
      destroy-on-close
      class="bi-preview-dialog"
    >
      <div class="preview-stage">
        <div
          v-if="previewLoading"
          class="preview-skeleton"
          aria-busy="true"
        >
          <div
            v-for="n in 6"
            :key="n"
            class="preview-skeleton__card shimmer"
          />
        </div>
        <template v-else-if="previewPanel">
          <header class="preview-head">
            <div>
              <div class="preview-eyebrow">
                <span class="pulse-dot" />全屏预览 · 模拟图表数据
              </div>
              <h2>{{ previewPanel.name }}</h2>
              <p>更新于 {{ formatDateTime(previewPanel.updateTime) }}</p>
            </div>
            <StatusTag
              :value="statusOf(previewPanel)"
              :map="panelStatusMap"
            />
          </header>
          <div class="preview-grid">
            <article
              v-for="chart in previewCharts"
              :key="chart.title"
              class="preview-chart panel-card"
            >
              <div class="preview-chart__head">
                <span>{{ chart.title }}</span>
                <em>{{ chart.value }}</em>
              </div>
              <div class="preview-chart__canvas">
                <div
                  v-if="chart.type === 'bar'"
                  class="demo-bars"
                >
                  <i
                    v-for="(h, i) in chart.bars"
                    :key="i"
                    :style="{ height: chart.barStyle(h) }"
                  />
                </div>
                <svg
                  v-else
                  viewBox="0 0 200 80"
                  preserveAspectRatio="none"
                  class="demo-line"
                >
                  <polyline
                    :points="chart.points"
                    fill="none"
                    stroke="#2563eb"
                    stroke-width="2.4"
                    stroke-linecap="round"
                  />
                </svg>
              </div>
            </article>
          </div>
        </template>
      </div>
      <template #footer>
        <el-button @click="previewVisible = false">
          关闭预览
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="formVisible"
      :title="formMode === 'create' ? '新建驾驶舱' : '编辑驾驶舱'"
      width="420px"
      append-to-body
      :close-on-click-modal="false"
      :before-close="handleFormClose"
      class="bi-dialog bi-figma-dialog"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="formRules"
        label-width="100px"
        @submit.prevent
      >
        <el-form-item
          label="驾驶舱名称"
          prop="name"
        >
          <el-input
            v-model="form.name"
            maxlength="50"
            show-word-limit
            placeholder="如 经营分析驾驶舱"
          />
        </el-form-item>
        <el-form-item
          v-if="formMode === 'create'"
          label="创建方式"
        >
          <el-radio-group
            v-model="form.createMode"
            class="bi-create-mode"
          >
            <el-radio value="blank">
              空白画布
            </el-radio>
            <el-radio value="template">
              通过模板创建
            </el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item
          v-if="formMode === 'create' && form.createMode === 'template'"
          label="选择模板"
        >
          <el-select
            v-model="form.templateId"
            filterable
            :loading="templateLoading"
            placeholder="选择模板"
            style="width: 100%"
          >
            <el-option
              v-for="tpl in templateOptions"
              :key="tpl.id"
              :label="tpl.name"
              :value="tpl.id"
            />
          </el-select>
          <div class="form-tip">
            模板选择为设计扩展能力，用于从已有模板初始化驾驶舱内容。
          </div>
        </el-form-item>
        <el-form-item
          v-if="formMode === 'create'"
          label="画布尺寸"
        >
          <el-select
            v-model="form.canvasSize"
            style="width: 100%"
          >
            <el-option
              label="1920 × 1080 (推荐)"
              value="1920x1080"
            />
            <el-option
              label="2560 × 1440"
              value="2560x1440"
            />
            <el-option
              label="3840 × 2160"
              value="3840x2160"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button
          :disabled="saving"
          @click="formVisible = false"
        >
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="saving"
          @click="submitForm"
        >
          {{ formMode === 'create' ? '创建' : '保存' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { EditPen, MoreFilled, Plus, Refresh, Search, View } from '@element-plus/icons-vue'
import { EmptyState, StatusTag, formatDateTime, useTablePage } from '@web/shared/src'
import { deletePanel, getPanelPage, getTemplatePage, publishPanel, savePanel, updatePanel } from '../api/bi'

const panelStatusMap = {
  1: { label: '已发布', tone: 'success' },
  0: { label: '草稿', tone: 'neutral' }
}

const loadError = ref('')
const folderOptions = ref([])
const templateOptions = ref([])
const templateLoading = ref(false)
const actionLoading = reactive({})
const draftSort = ref('createTime')
const draftOrder = ref('desc')
const appliedSort = ref('createTime')
const appliedOrder = ref('desc')

function statusOf(item) {
  if (!item) return 0
  if (item.status !== undefined && item.status !== null && item.status !== '') return Number(item.status)
  return item.published ? 1 : 0
}

function textOrDash(value) {
  if (value === null || value === undefined) return '-'
  return String(value).trim() ? value : '-'
}

function isItemBusy(item) {
  return Boolean(actionLoading[item.id + ':publish'] || actionLoading[item.id + ':delete'])
}

function setBusy(item, action, value) {
  actionLoading[item.id + ':' + action] = value
}

// mock 写接口尚未提供时，用会话级覆盖让发布/删除结果在刷新后仍可验证；后端接入后不再写入。
const OVERRIDE_KEY = 'data-bi:panel-overrides'

function readOverrides() {
  try {
    return JSON.parse(sessionStorage.getItem(OVERRIDE_KEY) || '{}') || {}
  } catch {
    return {}
  }
}

function writeOverride(id, patch) {
  const all = readOverrides()
  all[String(id)] = { ...(all[String(id)] || {}), ...patch }
  sessionStorage.setItem(OVERRIDE_KEY, JSON.stringify(all))
}

function applyOverrides(records) {
  const all = readOverrides()
  let removed = 0
  const result = []
  records.forEach((record) => {
    const override = all[String(record.id)]
    if (override?.deleted) {
      removed += 1
      return
    }
    result.push(override ? { ...record, ...override } : record)
  })
  return { records: result, removed }
}

function rememberFolders(records) {
  const merged = new Set(folderOptions.value)
  records.forEach((record) => {
    if (record.folder) merged.add(record.folder)
  })
  folderOptions.value = [...merged]
}

let loadSeq = 0
let lastResult = { data: { records: [], total: 0 } }

async function loadPanels(params) {
  const seq = ++loadSeq
  loadError.value = ''
  try {
    const res = await getPanelPage(params)
    if (seq !== loadSeq) return lastResult
    const data = res?.data ?? {}
    const rawRecords = Array.isArray(data.records) ? data.records : []
    rememberFolders(rawRecords)
    const { records, removed } = applyOverrides(rawRecords)
    lastResult = {
      data: {
        ...data,
        records,
        total: Math.max(0, Number(data.total ?? rawRecords.length) - removed)
      }
    }
    return lastResult
  } catch (err) {
    if (seq === loadSeq) loadError.value = err?.message || '驾驶舱列表加载失败，请重试'
    return { data: { records: [], total: 0 } }
  }
}

const { loading, list, total, query, load, reset } = useTablePage(
  loadPanels,
  { keyword: '' },
  { pageSize: 50 }
)

const sortedList = computed(() => {
  const dir = appliedOrder.value === 'asc' ? 1 : -1
  return [...list.value].sort((a, b) => {
    if (appliedSort.value === 'name') {
      return String(a.name || '').localeCompare(String(b.name || ''), 'zh-CN') * dir
    }
    const av = new Date(a[appliedSort.value] || 0).getTime()
    const bv = new Date(b[appliedSort.value] || 0).getTime()
    return (av - bv) * dir
  })
})

function handleSearch() {
  appliedSort.value = draftSort.value
  appliedOrder.value = draftOrder.value
  load(true)
}

function resetFilters() {
  draftSort.value = 'createTime'
  draftOrder.value = 'desc'
  appliedSort.value = 'createTime'
  appliedOrder.value = 'desc'
  reset()
}

function hashOf(item) {
  return String(item?.id ?? item?.name ?? '')
    .split('')
    .reduce((sum, char) => sum + char.charCodeAt(0), 0)
}

function barHeight(item, index) {
  return 24 + ((hashOf(item) + index * 17) % 58) + '%'
}

function rowWidth(item, index) {
  return 52 + ((hashOf(item) + index * 13) % 42) + '%'
}

const previewVisible = ref(false)
const previewLoading = ref(false)
const previewPanel = ref(null)
let previewTimer = null

function openPreview(item) {
  previewPanel.value = item
  previewVisible.value = true
  previewLoading.value = true
  clearTimeout(previewTimer)
  previewTimer = setTimeout(() => {
    previewLoading.value = false
  }, 420)
}

onBeforeUnmount(() => clearTimeout(previewTimer))

const PREVIEW_TITLES = ['营收趋势', '订单结构', '区域分布', '客户增长', '渠道效率', '库存周转']
const PREVIEW_BARS = [
  [38, 62, 48, 76, 54, 88, 66],
  [46, 34, 58, 42, 72, 60, 82],
  [30, 48, 64, 52, 74, 58, 90]
]
const PREVIEW_POINTS = [
  '0,64 30,52 60,58 90,36 120,44 150,22 200,28',
  '0,58 30,60 60,42 90,50 120,30 150,36 200,16',
  '0,66 30,54 60,62 90,40 120,48 150,30 200,20'
]

const previewCharts = computed(() => {
  const count = Math.min(Math.max(Number(previewPanel.value?.chartCount) || 4, 4), 6)
  return Array.from({ length: count }, (_, index) => ({
    title: PREVIEW_TITLES[index],
    type: index % 2 === 0 ? 'bar' : 'line',
    bars: PREVIEW_BARS[index % PREVIEW_BARS.length],
    points: PREVIEW_POINTS[index % PREVIEW_POINTS.length],
    value: ['¥ 1.28M', '3,240', '6 区域', '+18.6%', '92.4%', '4.8 次'][index],
    barStyle(h) {
      return h + '%'
    }
  }))
})

const formVisible = ref(false)
const formMode = ref('create')
const formRef = ref(null)
const saving = ref(false)
const formSnapshot = ref('')
const form = reactive({
  id: '',
  name: '',
  folder: '',
  createMode: 'blank',
  canvasSize: '1920x1080',
  templateId: '',
  status: 0
})
const formRules = {
  name: [
    { required: true, message: '请输入驾驶舱名称（不超过 50 个字符）', trigger: 'blur' },
    { max: 50, message: '驾驶舱名称不能超过 50 个字符', trigger: 'blur' }
  ]
}

function formSnapshotOf() {
  return {
    name: form.name,
    folder: form.folder,
    createMode: form.createMode,
    canvasSize: form.canvasSize,
    templateId: form.templateId
  }
}

function snapshotForm() {
  formSnapshot.value = JSON.stringify(formSnapshotOf())
}

function isFormDirty() {
  return JSON.stringify(formSnapshotOf()) !== formSnapshot.value
}

function openCreate() {
  formMode.value = 'create'
  Object.assign(form, {
    id: '',
    name: '',
    folder: '',
    createMode: 'blank',
    canvasSize: '1920x1080',
    templateId: '',
    status: 0
  })
  snapshotForm()
  formVisible.value = true
  loadTemplateOptions()
}

async function loadTemplateOptions() {
  templateLoading.value = true
  try {
    const res = await getTemplatePage({ pageNum: 1, pageSize: 50 })
    templateOptions.value = res?.data?.records ?? []
  } catch {
    templateOptions.value = []
  } finally {
    templateLoading.value = false
  }
}

function openEdit(item) {
  formMode.value = 'edit'
  Object.assign(form, {
    id: item.id,
    name: item.name || '',
    folder: item.folder || '',
    status: statusOf(item)
  })
  snapshotForm()
  formVisible.value = true
}

async function handleFormClose(done) {
  if (!isFormDirty()) {
    done()
    return
  }
  const confirmed = await ElMessageBox.confirm('表单有未保存的修改，关闭后将丢失，确认关闭？', '放弃修改', {
    confirmButtonText: '放弃修改',
    cancelButtonText: '继续编辑',
    type: 'warning'
  }).catch(() => false)
  if (confirmed) done()
}

function isMockMissing(err) {
  return err?.code === 404 && /mock 未实现/.test(String(err?.message || ''))
}

async function submitForm() {
  if (!formRef.value || saving.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  if (formMode.value === 'create' && form.createMode === 'template' && !form.templateId) {
    ElMessage.warning('请选择用于初始化驾驶舱的模板')
    return
  }
  saving.value = true
  const payload = {
    name: form.name.trim(),
    folder: form.folder || '未分组',
    createMode: form.createMode,
    canvasSize: form.canvasSize
  }
  if (formMode.value === 'create' && form.createMode === 'template') {
    payload.templateId = form.templateId
  }
  try {
    if (formMode.value === 'create') {
      try {
        await savePanel({ ...payload, status: 0 })
        ElMessage.success('驾驶舱创建成功')
        await load(true)
      } catch (err) {
        if (!isMockMissing(err)) throw err
        list.value.unshift({
          id: 'local-' + Date.now(),
          ...payload,
          status: 0,
          published: false,
          chartCount: 0,
          viewCount: 0,
          owner: '我',
          updateTime: new Date().toISOString()
        })
        total.value += 1
        ElMessage.warning('后端保存接口未接入，已按本地演示创建')
      }
    } else {
      try {
        await updatePanel({ id: form.id, ...payload })
      } catch (err) {
        if (!isMockMissing(err)) throw err
        writeOverride(form.id, { ...payload, updateTime: new Date().toISOString() })
        ElMessage.warning('后端更新接口未接入，已按本地演示保存')
      }
      const target = list.value.find((item) => String(item.id) === String(form.id))
      if (target) Object.assign(target, payload, { updateTime: new Date().toISOString() })
      ElMessage.success('驾驶舱已更新')
    }
    snapshotForm()
    formVisible.value = false
  } catch (err) {
    ElMessage.error(err?.message || '保存失败，请重试')
  } finally {
    saving.value = false
  }
}

async function confirmPublish(item) {
  const confirmed = await ElMessageBox.confirm(
    '发布后，有权限的用户将在数据门户看到「' + item.name + '」，当前草稿内容将对外可见。',
    '确认发布驾驶舱',
    { confirmButtonText: '确认发布', cancelButtonText: '取消', type: 'warning' }
  ).catch(() => false)
  if (!confirmed) return
  setBusy(item, 'publish', true)
  try {
    try {
      await publishPanel(item.id)
      ElMessage.success('发布成功')
    } catch (err) {
      if (!isMockMissing(err)) throw err
      writeOverride(item.id, { status: 1, published: true, updateTime: new Date().toISOString() })
      ElMessage.warning('后端发布接口未接入，已按本地演示状态更新')
    }
    item.status = 1
    item.published = true
    item.updateTime = new Date().toISOString()
  } catch (err) {
    ElMessage.error(err?.message || '发布失败，请重试')
  } finally {
    setBusy(item, 'publish', false)
  }
}

async function confirmDelete(item) {
  const confirmed = await ElMessageBox.confirm(
    '删除后「' + item.name + '」的图表配置将不可恢复，且已发布链接会失效。确认删除？',
    '确认删除驾驶舱',
    { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
  ).catch(() => false)
  if (!confirmed) return
  setBusy(item, 'delete', true)
  try {
    try {
      await deletePanel(item.id)
      ElMessage.success('删除成功')
    } catch (err) {
      if (!isMockMissing(err)) throw err
      writeOverride(item.id, { deleted: true })
      ElMessage.warning('后端删除接口未接入，已按本地演示移除')
    }
    list.value = list.value.filter((record) => String(record.id) !== String(item.id))
    total.value = Math.max(0, total.value - 1)
  } catch (err) {
    ElMessage.error(err?.message || '删除失败，请重试')
  } finally {
    setBusy(item, 'delete', false)
  }
}

function handleCardCommand(command, item) {
  if (command === 'publish') confirmPublish(item)
  else if (command === 'delete') confirmDelete(item)
}
</script>
<style scoped>
.bi-page {
  min-width: 0;
  gap: 16px;
}

.bi-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.bi-toolbar__filters {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
}

.bi-sort-group {
  display: flex;
  align-items: center;
  gap: 12px;
}

.bi-toolbar__filters :deep(.el-button + .el-button) {
  margin-left: 0;
}

.bi-search {
  width: 220px;
}

.bi-sort-field {
  width: 130px;
}

.bi-sort-order {
  width: 78px;
}

.load-error {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 16px;
}

.load-error :deep(.el-alert) {
  flex: 1;
  padding: 6px 12px;
}

.bi-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 16px;
  align-items: stretch;
}

.bi-card {
  display: flex;
  flex-direction: column;
  min-width: 0;
  height: 202px;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  overflow: hidden;
}

.bi-card__thumb {
  position: relative;
  display: block;
  width: 100%;
  height: 160px;
  padding: 0;
  border: 0;
  overflow: hidden;
  background: #f1f5f9;
  cursor: pointer;
}

.bi-card__thumb:focus-visible {
  outline: 2px solid var(--brand-500);
  outline-offset: -2px;
}

.snap {
  position: absolute;
  inset: 10px 10px 8px;
  display: flex;
  gap: 6px;
}

.snap__panel {
  position: relative;
  flex: 1.2;
  padding: 8px 7px;
  overflow: hidden;
  border-radius: 4px;
  background: #fff;
  box-shadow: 0 1px 2px rgb(15 23 42 / 8%);
}

.snap__panel--chart {
  flex: 1;
}

.snap__row {
  display: block;
  height: 4px;
  margin-bottom: 6px;
  border-radius: 999px;
  background: #e2e8f0;
}

.snap__bars {
  position: absolute;
  right: 6px;
  bottom: 6px;
  left: 6px;
  display: flex;
  align-items: flex-end;
  gap: 4px;
  height: 64%;
}

.snap__bar {
  flex: 1;
  min-height: 4px;
  border-radius: 3px 3px 1px 1px;
  background: linear-gradient(180deg, #93c5fd, #dbeafe);
}

.bi-card__badge {
  position: absolute;
  top: 11px;
  right: 8px;
  padding: 3px 7px;
  border-radius: 4px;
  font-size: 12px;
  line-height: 12px;
}

.bi-card__badge.is-published {
  color: var(--success-strong);
  background: #f0f9eb;
  border: 1px solid #e1f3d8;
}

.bi-card__badge.is-draft {
  color: var(--ink-500);
  background: #f4f4f5;
  border: 1px solid var(--border-default);
}

.bi-card__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex: 1;
  padding: 10px 12px;
}

.bi-card__name {
  flex: 1;
  min-width: 0;
  max-width: 140px;
  margin: 0;
  overflow: hidden;
  font-size: 14px;
  font-weight: 500;
  line-height: 19px;
  color: var(--ink-900);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.bi-card__actions {
  display: flex;
  align-items: center;
  gap: 4px;
}

.bi-icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  padding: 0;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--ink-500);
  font-size: 14px;
  cursor: pointer;
  transition: color 0.18s ease, background 0.18s ease;
}

.bi-icon-btn:hover:not(:disabled) {
  color: var(--brand-600);
  background: var(--brand-50);
}

.bi-icon-btn:focus-visible {
  outline: 2px solid var(--brand-500);
  outline-offset: 1px;
}

.bi-icon-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.skeleton-card {
  padding: 0;
}

.skeleton-thumb {
  height: 160px;
  border-radius: 0;
}

.skeleton-line {
  height: 12px;
  margin: 12px;
  border-radius: 999px;
}

.grid-empty {
  grid-column: 1 / -1;
}

.form-tip {
  margin-top: 4px;
  font-size: 12px;
  line-height: 18px;
  color: var(--ink-500);
}

.pager {
  display: flex;
  justify-content: flex-end;
  padding: 8px 16px;
}

.preview-stage {
  min-height: calc(100vh - 132px);
  padding: 22px 26px 30px;
  background: var(--surface-page);
}

.preview-skeleton {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.preview-skeleton__card {
  height: 190px;
  border-radius: var(--radius-lg);
}

.preview-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  margin-bottom: 18px;
}

.preview-eyebrow {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--ink-500);
}

.preview-head h2 {
  margin: 6px 0 4px;
  font-size: 22px;
  color: var(--ink-900);
}

.preview-head p {
  margin: 0;
  font-size: 12px;
  color: var(--ink-500);
}

.preview-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.preview-chart {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-height: 190px;
  padding: 14px 16px;
}

.preview-chart__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-700);
}

.preview-chart__head em {
  font-size: 16px;
  font-style: normal;
  color: var(--ink-900);
}

.preview-chart__canvas {
  display: flex;
  align-items: flex-end;
  flex: 1;
  min-height: 96px;
}

.demo-bars {
  display: flex;
  align-items: flex-end;
  gap: 8px;
  width: 100%;
  height: 100px;
}

.demo-bars i {
  flex: 1;
  border-radius: 5px 5px 2px 2px;
  background: linear-gradient(180deg, rgb(37 99 235 / 82%), rgb(56 189 248 / 26%));
}

.demo-line {
  width: 100%;
  height: 110px;
}

:global(.bi-dialog) {
  display: flex;
  flex-direction: column;
  max-height: 85vh;
  margin-top: 162px;
}

:global(.bi-dialog .el-dialog__header) {
  flex: none;
}

:global(.bi-dialog .el-dialog__body) {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

:global(.bi-dialog .el-dialog__footer) {
  flex: none;
  padding-top: 12px;
  border-top: 1px solid var(--border-default);
}

/* Figma 70:2 新建驾驶舱弹窗口径：w420 / radius 14 / border #dbeafe / shadow 0 12px 32px rgba(15,23,42,0.16) */
:global(.bi-figma-dialog) {
  border: 1px solid var(--brand-100);
  border-radius: var(--radius-lg);
  box-shadow: 0 12px 32px rgb(15 23 42 / 16%);
}

:global(.bi-figma-dialog .el-dialog__title) {
  font-size: 18px;
  line-height: 24px;
  color: var(--ink-900);
}

:global(.bi-figma-dialog .el-dialog__header) {
  padding: 0 32px 16px 0;
  margin-right: 0;
  border-bottom: 0;
}

:global(.bi-figma-dialog .el-dialog__body) {
  padding: 0;
}

:global(.bi-figma-dialog .el-dialog__footer) {
  padding-top: 18px;
  padding-bottom: 0;
  border-top: 0;
}

:global(.bi-preview-dialog) {
  display: flex;
  flex-direction: column;
  height: 100vh;
  margin: 0;
}

:global(.bi-preview-dialog .el-dialog__body) {
  flex: 1;
  min-height: 0;
  padding: 0;
  overflow-y: auto;
}

@media (width <= 1280px) {
  .bi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (width <= 900px) {
  .bi-grid,
  .preview-grid,
  .preview-skeleton {
    grid-template-columns: 1fr;
  }

  .bi-toolbar {
    flex-direction: column;
    align-items: stretch;
  }

  .preview-head {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>

