<!-- @AI-GEN:2026-11-24 [FIX] by [Codex] vue_developer - 驾驶舱管理对接 data-bi 真实契约（ADV-124）：
     目录树递归扁平化 + 本地分页、renamePanel 轻量改名、发布/取消发布/删除二次确认、
     canEdit=false 隐藏写操作、详情展示真实摘要；移除 sessionStorage 覆盖与 mock 兜底分支。
     视觉骨架沿用 Figma 43:2（紧凑筛选行 + 5 列卡片网格 312x202）。 -->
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
            aria-label="排序字段"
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
            aria-label="排序方向"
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
        v-if="loading && !list.length"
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
        v-loading="loading"
        class="bi-grid"
      >
        <article
          v-for="item in list"
          :key="item.id"
          class="bi-card panel-card hover-lift"
        >
          <button
            type="button"
            class="bi-card__thumb"
            :aria-label="'查看驾驶舱详情 ' + textOrDash(item.name)"
            @click="openDetail(item)"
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
              :class="statusOf(item) === 'published' ? 'is-published' : 'is-draft'"
            >
              {{ panelStatusMap[statusOf(item)].label }}
            </span>
          </button>
          <footer class="bi-card__footer">
            <h3
              class="bi-card__name"
              :title="textOrDash(item.name)"
            >
              {{ textOrDash(item.name) }}
            </h3>
            <div class="bi-card__actions">
              <button
                v-if="canEditOf(item)"
                type="button"
                class="bi-icon-btn"
                :disabled="isItemBusy(item)"
                aria-label="重命名驾驶舱"
                @click="openRename(item)"
              >
                <el-icon><EditPen /></el-icon>
              </button>
              <button
                type="button"
                class="bi-icon-btn"
                aria-label="查看驾驶舱详情"
                @click="openDetail(item)"
              >
                <el-icon><View /></el-icon>
              </button>
              <el-dropdown
                v-if="canEditOf(item)"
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
                      v-if="statusOf(item) !== 'published'"
                      command="publish"
                      :disabled="isItemBusy(item)"
                    >
                      {{ isBusy(item, 'publish') ? '发布中...' : '发布' }}
                    </el-dropdown-item>
                    <el-dropdown-item
                      v-else
                      command="unpublish"
                      :disabled="isItemBusy(item)"
                    >
                      {{ isBusy(item, 'unpublish') ? '取消发布中...' : '取消发布' }}
                    </el-dropdown-item>
                    <el-dropdown-item
                      command="delete"
                      :disabled="isItemBusy(item)"
                      divided
                    >
                      {{ isBusy(item, 'delete') ? '删除中...' : '删除' }}
                    </el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
          </footer>
        </article>
        <EmptyState
          v-if="!list.length && !loadError"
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
        :page-size="query.pageSize"
        @current-change="load()"
      />
    </div>

    <el-dialog
      v-model="detailVisible"
      :title="detailTitle"
      fullscreen
      append-to-body
      destroy-on-close
      class="bi-preview-dialog"
    >
      <div class="preview-stage">
        <div
          v-if="detailLoading"
          class="preview-skeleton"
          aria-busy="true"
        >
          <div
            v-for="n in 4"
            :key="n"
            class="preview-skeleton__card shimmer"
          />
        </div>
        <div
          v-else-if="detailError"
          class="load-error panel-card"
        >
          <el-alert
            :title="detailError"
            type="error"
            :closable="false"
            show-icon
          />
          <el-button
            size="small"
            @click="loadDetail(detailId)"
          >
            重新加载
          </el-button>
        </div>
        <template v-else-if="detail">
          <header class="preview-head">
            <div>
              <div class="preview-eyebrow">
                <span class="pulse-dot" />驾驶舱详情
              </div>
              <h2>{{ textOrDash(detail.name) }}</h2>
              <p>更新于 {{ formatDateTime(detail.updateTime) }}</p>
            </div>
            <StatusTag
              :value="statusOf(detail)"
              :map="panelStatusMap"
            />
          </header>
          <section class="detail-grid">
            <article class="detail-item panel-card">
              <span class="detail-item__label">创建人</span>
              <span class="detail-item__value">{{ textOrDash(detail.createBy) }}</span>
            </article>
            <article class="detail-item panel-card">
              <span class="detail-item__label">创建时间</span>
              <span class="detail-item__value">{{ formatDateTime(detail.createTime) }}</span>
            </article>
            <article class="detail-item panel-card">
              <span class="detail-item__label">更新时间</span>
              <span class="detail-item__value">{{ formatDateTime(detail.updateTime) }}</span>
            </article>
            <article class="detail-item panel-card">
              <span class="detail-item__label">图表数量</span>
              <span class="detail-item__value">{{ detailChartCount }}</span>
            </article>
            <article class="detail-item panel-card">
              <span class="detail-item__label">发布范围</span>
              <span class="detail-item__value">{{ textOrDash(detail.publishScope) }}</span>
            </article>
            <article class="detail-item panel-card">
              <span class="detail-item__label">首页标记</span>
              <span class="detail-item__value">{{ homeLabelOf(detail) }}</span>
            </article>
            <article class="detail-item detail-item--wide panel-card">
              <span class="detail-item__label">画布配置摘要（panelStyle）</span>
              <pre class="detail-code">{{ panelStyleSummary }}</pre>
            </article>
          </section>
        </template>
      </div>
      <template #footer>
        <el-button @click="detailVisible = false">
          关闭
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="formVisible"
      :title="formMode === 'create' ? '新建驾驶舱' : '重命名驾驶舱'"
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
            @keyup.enter="submitForm"
          />
        </el-form-item>
        <el-form-item
          v-if="formMode === 'create'"
          label="上级目录"
        >
          <el-select
            v-model="form.pid"
            :loading="optionsLoading"
            placeholder="根目录"
            style="width: 100%"
          >
            <el-option
              label="根目录"
              value="0"
            />
            <el-option
              v-for="folder in folderOptions"
              :key="folder.id"
              :label="textOrDash(folder.name)"
              :value="String(folder.id)"
            />
          </el-select>
          <div
            v-if="optionsError"
            class="form-tip form-tip--error"
          >
            {{ optionsError }}
            <el-button
              link
              type="primary"
              size="small"
              @click="loadTreeOptions"
            >
              重试
            </el-button>
          </div>
          <div
            v-else
            class="form-tip"
          >
            新建后为草稿状态，可在驾驶舱编辑器配置图表与布局。
          </div>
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
import { computed, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { EditPen, MoreFilled, Plus, Refresh, Search, View } from '@element-plus/icons-vue'
import { EmptyState, StatusTag, formatDateTime, useTablePage } from '@web/shared/src'
import {
  deletePanel,
  getPanelDetail,
  getPanelTree,
  publishPanel,
  renamePanel,
  savePanel,
  unpublishPanel
} from '../api/bi'

const panelStatusMap = {
  published: { label: '已发布', tone: 'success' },
  draft: { label: '草稿', tone: 'neutral' }
}

const draftSort = ref('createTime')
const draftOrder = ref('desc')
const appliedSort = ref('createTime')
const appliedOrder = ref('desc')

const loadError = ref('')
const allNodes = ref([])
const optionsLoading = ref(false)
const optionsError = ref('')
const actionLoading = reactive({})

function textOrDash(value) {
  if (value === null || value === undefined) return '-'
  return String(value).trim() ? value : '-'
}

function statusOf(item) {
  return String(item?.status ?? '').toLowerCase() === 'published' ? 'published' : 'draft'
}

function canEditOf(item) {
  return item?.canEdit !== false
}

function homeLabelOf(item) {
  if (Number(item?.isHome) === 1) return '系统首页驾驶舱'
  if (Number(item?.isDefault) === 1) return '默认驾驶舱'
  return '-'
}

function isBusy(item, action) {
  return Boolean(actionLoading[item.id + ':' + action])
}

function isItemBusy(item) {
  return ['publish', 'unpublish', 'delete'].some((action) => isBusy(item, action))
}

function setBusy(item, action, value) {
  actionLoading[item.id + ':' + action] = value
}

function flattenNodes(nodes, out = []) {
  if (!Array.isArray(nodes)) return out
  nodes.forEach((node) => {
    if (!node) return
    out.push(node)
    if (Array.isArray(node.children) && node.children.length) {
      flattenNodes(node.children, out)
    }
  })
  return out
}

function sortRecords(records) {
  const dir = appliedOrder.value === 'asc' ? 1 : -1
  return [...records].sort((a, b) => {
    if (appliedSort.value === 'name') {
      return String(a.name || '').localeCompare(String(b.name || ''), 'zh-CN') * dir
    }
    const av = new Date(a[appliedSort.value] || 0).getTime() || 0
    const bv = new Date(b[appliedSort.value] || 0).getTime() || 0
    return (av - bv) * dir
  })
}

let loadSeq = 0
let lastResult = { data: { records: [], total: 0 } }

async function loadPanels(params) {
  const seq = ++loadSeq
  loadError.value = ''
  try {
    const res = await getPanelTree(params.keyword)
    if (seq !== loadSeq) return lastResult
    const nodes = Array.isArray(res?.data) ? res.data : []
    allNodes.value = flattenNodes(nodes)
    const panels = allNodes.value.filter((node) => node.nodeType === 'panel')
    const sorted = sortRecords(panels)
    const size = Math.max(1, Number(params.pageSize) || 20)
    const pageCount = Math.max(1, Math.ceil(sorted.length / size))
    const page = Math.min(Math.max(1, Number(params.pageNum) || 1), pageCount)
    if (page !== query.pageNum) query.pageNum = page
    lastResult = {
      data: {
        records: sorted.slice((page - 1) * size, page * size),
        total: sorted.length
      }
    }
    return lastResult
  } catch (err) {
    if (seq === loadSeq) loadError.value = err?.message || '驾驶舱列表加载失败，请重试'
    return lastResult
  }
}

const { loading, list, total, query, load, reset } = useTablePage(
  loadPanels,
  { keyword: '' },
  { pageSize: 20 }
)

const folderOptions = computed(() => allNodes.value.filter((node) => node.nodeType === 'folder'))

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

const detailVisible = ref(false)
const detailLoading = ref(false)
const detailError = ref('')
const detail = ref(null)
const detailId = ref('')
let detailSeq = 0

const detailTitle = computed(() => (detail.value?.name ? '驾驶舱详情 · ' + detail.value.name : '驾驶舱详情'))
const detailChartCount = computed(() => (Array.isArray(detail.value?.charts) ? detail.value.charts.length : 0))
const panelStyleSummary = computed(() => {
  const raw = detail.value?.panelStyle
  if (raw === null || raw === undefined || String(raw).trim() === '') return '-'
  const text = String(raw)
  try {
    return JSON.stringify(JSON.parse(text), null, 2)
  } catch {
    return text
  }
})

async function loadDetail(id) {
  if (!id) return
  const seq = ++detailSeq
  detailId.value = id
  detailLoading.value = true
  detailError.value = ''
  try {
    const res = await getPanelDetail(id)
    if (seq !== detailSeq) return
    detail.value = res?.data ?? null
    if (!detail.value) detailError.value = '未获取到驾驶舱详情，请重试'
  } catch (err) {
    if (seq !== detailSeq) return
    detail.value = null
    detailError.value = err?.message || '驾驶舱详情加载失败，请重试'
  } finally {
    if (seq === detailSeq) detailLoading.value = false
  }
}

function openDetail(item) {
  detail.value = null
  detailError.value = ''
  detailVisible.value = true
  loadDetail(item.id)
}

const formVisible = ref(false)
const formMode = ref('create')
const formRef = ref(null)
const saving = ref(false)
const formSnapshot = ref('')
const form = reactive({ id: '', name: '', pid: '0' })
const formRules = {
  name: [
    { required: true, message: '请输入驾驶舱名称（不超过 50 个字符）', trigger: 'blur' },
    { max: 50, message: '驾驶舱名称不能超过 50 个字符', trigger: 'blur' }
  ]
}

function formSnapshotOf() {
  return { name: form.name, pid: form.pid }
}

function snapshotForm() {
  formSnapshot.value = JSON.stringify(formSnapshotOf())
}

function isFormDirty() {
  return JSON.stringify(formSnapshotOf()) !== formSnapshot.value
}

async function loadTreeOptions() {
  optionsLoading.value = true
  optionsError.value = ''
  try {
    const res = await getPanelTree()
    const nodes = Array.isArray(res?.data) ? res.data : []
    allNodes.value = flattenNodes(nodes)
  } catch (err) {
    optionsError.value = err?.message || '目录加载失败，可先在根目录创建'
  } finally {
    optionsLoading.value = false
  }
}

function openCreate() {
  formMode.value = 'create'
  Object.assign(form, { id: '', name: '', pid: '0' })
  snapshotForm()
  formVisible.value = true
  loadTreeOptions()
}

function openRename(item) {
  formMode.value = 'rename'
  Object.assign(form, { id: item.id, name: item.name || '', pid: '0' })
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

async function submitForm() {
  if (!formRef.value || saving.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  const name = form.name.trim()
  try {
    if (formMode.value === 'create') {
      await savePanel({ name, pid: Number(form.pid) || 0, nodeType: 'panel', status: 'draft' })
      ElMessage.success('驾驶舱创建成功，当前为草稿状态')
    } else {
      await renamePanel(form.id, name)
      ElMessage.success('驾驶舱名称已更新')
    }
    snapshotForm()
    formVisible.value = false
    await load(true)
  } catch {
    /* 请求层已提示，保留已填内容供修改后重试 */
  } finally {
    saving.value = false
  }
}

async function confirmPublish(item) {
  if (isBusy(item, 'publish')) return
  const confirmed = await ElMessageBox.confirm(
    '发布后，发布范围内的用户可在数据门户查看「' + textOrDash(item.name) + '」的当前画布内容。',
    '确认发布驾驶舱',
    { confirmButtonText: '确认发布', cancelButtonText: '取消', type: 'warning' }
  ).catch(() => false)
  if (!confirmed) return
  setBusy(item, 'publish', true)
  try {
    await publishPanel(item.id, { scope: 'ALL' })
    ElMessage.success('驾驶舱已发布')
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    setBusy(item, 'publish', false)
  }
}

async function confirmUnpublish(item) {
  if (isBusy(item, 'unpublish')) return
  const confirmed = await ElMessageBox.confirm(
    '取消发布后，「' + textOrDash(item.name) + '」将从数据门户的发布列表下线，恢复为草稿状态。',
    '确认取消发布驾驶舱',
    { confirmButtonText: '确认取消发布', cancelButtonText: '保留发布', type: 'warning' }
  ).catch(() => false)
  if (!confirmed) return
  setBusy(item, 'unpublish', true)
  try {
    await unpublishPanel(item.id)
    ElMessage.success('已取消发布，驾驶舱回到草稿状态')
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    setBusy(item, 'unpublish', false)
  }
}

async function confirmDelete(item) {
  if (isBusy(item, 'delete')) return
  const confirmed = await ElMessageBox.confirm(
    '删除后「' + textOrDash(item.name) + '」的图表配置将不可恢复，且已发布链接会失效。确认删除？',
    '确认删除驾驶舱',
    { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
  ).catch(() => false)
  if (!confirmed) return
  setBusy(item, 'delete', true)
  try {
    await deletePanel(item.id)
    ElMessage.success('驾驶舱已删除')
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    setBusy(item, 'delete', false)
  }
}

function handleCardCommand(command, item) {
  if (command === 'publish') confirmPublish(item)
  else if (command === 'unpublish') confirmUnpublish(item)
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
  position: relative;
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

.form-tip--error {
  color: var(--danger-strong);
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
  height: 120px;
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

.detail-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.detail-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-height: 76px;
  padding: 14px 16px;
}

.detail-item--wide {
  grid-column: 1 / -1;
}

.detail-item__label {
  font-size: 12px;
  color: var(--ink-500);
}

.detail-item__value {
  font-size: 14px;
  color: var(--ink-900);
  word-break: break-all;
}

.detail-code {
  max-height: 240px;
  margin: 0;
  overflow: auto;
  font-family: ui-monospace, sfmono-regular, menlo, monospace;
  font-size: 12px;
  line-height: 18px;
  color: var(--ink-700);
  white-space: pre-wrap;
  word-break: break-all;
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

  .detail-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (width <= 900px) {
  .bi-grid,
  .preview-skeleton,
  .detail-grid {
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

