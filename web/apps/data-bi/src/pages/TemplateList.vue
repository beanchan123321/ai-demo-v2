<!-- @AI-GEN:2026-11-23 [REWORK] by [Codex] vue_developer - 模板管理对齐 Figma 44:2：标题行 + 6分类Tab + 5列卡片网格（312x265），移除 PageHeader/StatCard/AiAskBar -->
<template>
  <div class="page-shell bi-page">
    <div class="bi-toolbar">
      <h2 class="bi-title">
        大屏模板市场
      </h2>
      <div class="bi-toolbar__filters">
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
        <el-input
          v-model="query.keyword"
          class="bi-search"
          :prefix-icon="Search"
          placeholder="搜索模板"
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
          type="primary"
          @click="openCreate"
        >
          <el-icon><Plus /></el-icon>
          <span>新建模板</span>
        </el-button>
        <el-button
          type="primary"
          @click="handleImport"
        >
          <el-icon><Upload /></el-icon>
          <span>导入模板</span>
        </el-button>
      </div>
    </div>

    <div
      class="bi-tabs"
      role="tablist"
      aria-label="模板分类"
    >
      <button
        v-for="tab in tabs"
        :key="tab.key"
        type="button"
        role="tab"
        class="bi-tab"
        :class="{ 'is-active': activeTab === tab.key }"
        :aria-selected="activeTab === tab.key"
        @click="switchTab(tab.key)"
      >
        {{ tab.label }}
      </button>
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
        class="t-grid"
        aria-busy="true"
      >
        <div
          v-for="n in 10"
          :key="n"
          class="t-card skeleton-card"
        >
          <div class="skeleton-thumb" />
          <div class="skeleton-line shimmer" />
          <div class="skeleton-line skeleton-line--short shimmer" />
        </div>
      </div>
      <div
        v-else
        class="t-grid"
      >
        <article
          v-for="item in filteredList"
          :key="item.id"
          class="t-card hover-lift"
        >
          <div class="t-card__thumb">
            <el-icon
              class="t-card__icon"
              :size="36"
            >
              <Monitor />
            </el-icon>
          </div>
          <div class="t-card__body">
            <h3
              class="t-card__name"
              :title="item.name"
            >
              {{ textOrDash(item.name) }}
            </h3>
            <div class="t-card__tags">
              <span
                class="t-badge"
                :class="isCustom(item) ? 't-badge--custom' : 't-badge--system'"
              >
                {{ isCustom(item) ? '自建' : '系统' }}
              </span>
              <span class="t-badge t-badge--cat">
                {{ textOrDash(item.category) }}
              </span>
              <span class="t-card__time">
                {{ formatDateTime(item.updateTime) }}
              </span>
            </div>
            <div class="t-card__actions">
              <el-button
                class="t-use-btn"
                size="small"
                :loading="isBusy(item, 'use')"
                :disabled="isItemBusy(item)"
                @click="openUseDialog(item)"
              >
                使用
              </el-button>
              <el-button
                v-if="isCustom(item)"
                class="t-del-btn"
                size="small"
                :loading="isBusy(item, 'delete')"
                :disabled="isItemBusy(item)"
                @click="confirmDelete(item)"
              >
                删除
              </el-button>
            </div>
          </div>
        </article>
        <EmptyState
          v-if="!filteredList.length"
          class="grid-empty"
          title="暂无模板"
          description="该分类下暂无模板，可切换分类或调整搜索条件。"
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
      v-model="useVisible"
      title="使用模板创建驾驶舱"
      width="480px"
      append-to-body
      :close-on-click-modal="false"
      :before-close="handleUseClose"
      class="bi-dialog"
    >
      <el-form
        ref="useFormRef"
        :model="useForm"
        :rules="useRules"
        label-width="96px"
        @submit.prevent
      >
        <el-form-item label="模板">
          <el-input
            :model-value="usingTemplate?.name || ''"
            disabled
          />
        </el-form-item>
        <el-form-item
          label="目标驾驶舱"
          prop="targetName"
        >
          <el-select
            v-model="useForm.targetName"
            filterable
            allow-create
            default-first-option
            :loading="panelLoading"
            placeholder="选择已有驾驶舱或输入新名称"
            style="width: 100%"
          >
            <el-option
              v-for="name in panelOptions"
              :key="name"
              :label="name"
              :value="name"
            />
          </el-select>
          <div class="form-tip">
            选择已有驾驶舱将追加模板图表；输入新名称将创建新驾驶舱。
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button
          :disabled="using"
          @click="useVisible = false"
        >
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="using"
          @click="submitUse"
        >
          创建驾驶舱
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="formVisible"
      title="从大屏创建模板"
      width="480px"
      append-to-body
      :close-on-click-modal="false"
      :before-close="handleFormClose"
      class="bi-dialog bi-figma-dialog"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="formRules"
        label-width="80px"
        class="tpl-create-form"
        @submit.prevent
      >
        <el-form-item
          label="模板名称"
          prop="name"
        >
          <el-input
            v-model="form.name"
            maxlength="128"
            show-word-limit
            placeholder="输入模板名称"
          />
        </el-form-item>
        <el-form-item
          label="来源大屏"
          prop="sourcePanel"
        >
          <el-select
            v-model="form.sourcePanel"
            filterable
            :loading="panelLoading"
            placeholder="选择大屏"
            style="width: 100%"
          >
            <el-option
              v-for="panel in panelOptions"
              :key="panel"
              :label="panel"
              :value="panel"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="模板分类"
          prop="category"
        >
          <el-select
            v-model="form.category"
            filterable
            allow-create
            default-first-option
            clearable
            placeholder="未分类（可选）"
            style="width: 100%"
          >
            <el-option
              v-for="category in categoryOptions"
              :key="category"
              :label="category"
              :value="category"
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
          创建
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Monitor, Plus, Search, Upload } from '@element-plus/icons-vue'
import { EmptyState, formatDateTime, useTablePage } from '@web/shared/src'
import {
  deleteTemplate,
  getPanelPage,
  getTemplatePage,
  saveTemplate,
  useTemplate
} from '../api/bi'

const loadError = ref('')
const categoryOptions = ref([])
const actionLoading = reactive({})
const draftSort = ref('createTime')
const draftOrder = ref('desc')
const appliedSort = ref('createTime')
const appliedOrder = ref('desc')

const tabs = [
  { key: 'all', label: '全部' },
  { key: 'system', label: '系统模板' },
  { key: 'custom', label: '自建模板' },
  { key: 'category:运营', label: '运营看板' },
  { key: 'category:数据', label: '数据概览' },
  { key: 'category:安全', label: '监控大屏' }
]
const activeTab = ref('all')

function textOrDash(value) {
  if (value === null || value === undefined) return '-'
  return String(value).trim() ? value : '-'
}

// 系统/自建区分：mock 预置模板视为系统模板，页面本地创建（id 以 local- 开头）视为自建；
// 后端接入后应改用 templateType 字段（system/custom）。
function isCustom(item) {
  return item.templateType === 'custom' || String(item.id).startsWith('local-')
}

function isBusy(item, action) {
  return Boolean(actionLoading[item.id + ':' + action])
}

function isItemBusy(item) {
  return Boolean(actionLoading[item.id + ':use'] || actionLoading[item.id + ':delete'])
}

function setBusy(item, action, value) {
  actionLoading[item.id + ':' + action] = value
}

function isMockMissing(err) {
  return err?.code === 404 && /mock 未实现/.test(String(err?.message || ''))
}

// mock 写接口缺失时的会话级演示覆盖，保证删除/使用次数在刷新后仍可验证。
const OVERRIDE_KEY = 'data-bi:template-overrides'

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

function rememberCategories(records) {
  const merged = new Set(categoryOptions.value)
  records.forEach((record) => {
    if (record.category) merged.add(record.category)
  })
  categoryOptions.value = [...merged]
}

let loadSeq = 0
let lastResult = { data: { records: [], total: 0 } }

async function loadTemplates(params) {
  const seq = ++loadSeq
  loadError.value = ''
  try {
    const res = await getTemplatePage(params)
    if (seq !== loadSeq) return lastResult
    const data = res?.data ?? {}
    const rawRecords = Array.isArray(data.records) ? data.records : []
    rememberCategories(rawRecords)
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
    if (seq === loadSeq) loadError.value = err?.message || '模板列表加载失败，请重试'
    return { data: { records: [], total: 0 } }
  }
}

const { loading, list, total, query, load, reset } = useTablePage(
  loadTemplates,
  { keyword: '' },
  { pageSize: 50 }
)

const filteredList = computed(() => {
  const dir = appliedOrder.value === 'asc' ? 1 : -1
  const sorted = [...list.value].sort((a, b) => {
    if (appliedSort.value === 'name') {
      return String(a.name || '').localeCompare(String(b.name || ''), 'zh-CN') * dir
    }
    const av = new Date(a[appliedSort.value] || 0).getTime()
    const bv = new Date(b[appliedSort.value] || 0).getTime()
    return (av - bv) * dir
  })
  if (activeTab.value === 'all') return sorted
  if (activeTab.value === 'system') return sorted.filter((item) => !isCustom(item))
  if (activeTab.value === 'custom') return sorted.filter((item) => isCustom(item))
  const category = String(activeTab.value).replace('category:', '')
  return sorted.filter((item) => item.category === category)
})

function switchTab(key) {
  activeTab.value = key
  appliedSort.value = draftSort.value
  appliedOrder.value = draftOrder.value
  load(true)
}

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
  activeTab.value = 'all'
  reset()
}

function handleImport() {
  // Figma 有「导入模板」入口；当前 API/mock 均无导入契约，明确提示待接入，不冒充成功。
  ElMessage.info('导入模板接口待接入')
}

const useVisible = ref(false)
const using = ref(false)
const usingTemplate = ref(null)
const panelLoading = ref(false)
const panelOptions = ref([])
const useFormRef = ref(null)
const useFormSnapshot = ref('')
const useForm = reactive({ targetName: '' })
const useRules = {
  targetName: [
    { required: true, message: '请选择或输入目标驾驶舱名称（不超过 50 个字符）', trigger: 'change' },
    { max: 50, message: '驾驶舱名称不能超过 50 个字符', trigger: 'change' }
  ]
}

function snapshotUseForm() {
  useFormSnapshot.value = JSON.stringify({ targetName: useForm.targetName })
}

async function openUseDialog(item) {
  usingTemplate.value = item
  useForm.targetName = String(item.name || '').replace(/模板$/, '') + '驾驶舱'
  snapshotUseForm()
  useVisible.value = true
  await loadPanelOptions()
}

async function loadPanelOptions() {
  panelLoading.value = true
  try {
    const res = await getPanelPage({ pageNum: 1, pageSize: 50 })
    panelOptions.value = (res?.data?.records ?? []).map((panel) => panel.name).filter(Boolean)
  } catch {
    panelOptions.value = []
  } finally {
    panelLoading.value = false
  }
}

async function handleUseClose(done) {
  if (JSON.stringify({ targetName: useForm.targetName }) === useFormSnapshot.value) {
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

async function submitUse() {
  if (!useFormRef.value || using.value) return
  const valid = await useFormRef.value.validate().catch(() => false)
  if (!valid) return
  const name = useForm.targetName.trim()
  const template = usingTemplate.value
  if (!template) return
  using.value = true
  setBusy(template, 'use', true)
  try {
    let demo = false
    try {
      await useTemplate(template.id, name)
    } catch (err) {
      if (!isMockMissing(err)) throw err
      demo = true
    }
    template.usageCount = Number(template.usageCount || 0) + 1
    writeOverride(template.id, { usageCount: template.usageCount })
    ElMessage.success(demo ? '驾驶舱「' + name + '」创建成功（演示模式）' : '驾驶舱「' + name + '」创建成功')
    snapshotUseForm()
    useVisible.value = false
  } catch (err) {
    ElMessage.error(err?.message || '创建驾驶舱失败，请重试')
  } finally {
    using.value = false
    setBusy(template, 'use', false)
  }
}

const formVisible = ref(false)
const formRef = ref(null)
const saving = ref(false)
const formSnapshot = ref('')
const form = reactive({ id: '', name: '', sourcePanel: '', category: '' })
const formRules = {
  name: [
    { required: true, message: '请输入模板名称（不超过 128 个字符）', trigger: 'blur' },
    { max: 128, message: '模板名称不能超过 128 个字符', trigger: 'blur' }
  ],
  sourcePanel: [{ required: true, message: '请选择来源大屏', trigger: 'change' }]
}

function formSnapshotOf() {
  return { name: form.name, sourcePanel: form.sourcePanel, category: form.category }
}

function snapshotForm() {
  formSnapshot.value = JSON.stringify(formSnapshotOf())
}

function openCreate() {
  Object.assign(form, { id: '', name: '', sourcePanel: '', category: '' })
  snapshotForm()
  formVisible.value = true
  loadPanelOptions()
}

async function handleFormClose(done) {
  if (JSON.stringify(formSnapshotOf()) === formSnapshot.value) {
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
  const payload = {
    name: form.name.trim(),
    sourcePanel: form.sourcePanel,
    category: form.category.trim()
  }
  try {
    try {
      await saveTemplate({ ...payload, chartCount: 0 })
      ElMessage.success('模板创建成功')
      await load(true)
    } catch (err) {
      if (!isMockMissing(err)) throw err
      list.value.unshift({
        id: 'local-' + Date.now(),
        ...payload,
        chartCount: 0,
        usageCount: 0,
        status: 1,
        owner: '我',
        createTime: new Date().toISOString(),
        updateTime: new Date().toISOString()
      })
      total.value += 1
      ElMessage.warning('后端保存接口未接入，已按本地演示创建')
    }
    snapshotForm()
    formVisible.value = false
  } catch (err) {
    ElMessage.error(err?.message || '保存失败，请重试')
  } finally {
    saving.value = false
  }
}

async function confirmDelete(item) {
  const confirmed = await ElMessageBox.confirm(
    '删除后「' + item.name + '」将不可再被使用，已用它创建的驾驶舱不受影响。确认删除？',
    '确认删除模板',
    { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
  ).catch(() => false)
  if (!confirmed) return
  setBusy(item, 'delete', true)
  try {
    try {
      await deleteTemplate(item.id)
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
  flex-wrap: wrap;
}

.bi-title {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  color: var(--ink-900);
}

.bi-toolbar__filters {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.bi-toolbar__filters :deep(.el-button + .el-button) {
  margin-left: 4px;
}

.bi-toolbar__filters :deep(.el-button + .el-button) {
  margin-left: 4px;
}

.bi-search {
  margin-left: 4px;
}

.bi-sort-field {
  width: 130px;
}

.bi-sort-order {
  width: 78px;
}

.bi-search {
  width: 200px;
}

.bi-tabs {
  position: relative;
  display: flex;
  align-items: center;
  height: 40px;
  margin-top: -4px;
  border-bottom: 2px solid #dce6f2;
}

.bi-tab {
  position: relative;
  height: 40px;
  padding: 0 20px;
  border: 0;
  background: transparent;
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-900);
  cursor: pointer;
}

.bi-tab:first-child {
  padding-left: 0;
}

.bi-tab.is-active {
  color: var(--brand-600);
}

.bi-tab.is-active::after {
  content: '';
  position: absolute;
  right: 20px;
  bottom: -2px;
  left: 0;
  height: 2px;
  background: var(--brand-500);
}

.bi-tab:first-child.is-active::after {
  left: 0;
}

.bi-tab:last-child.is-active::after {
  right: 0;
}

.bi-tab:focus-visible {
  outline: 2px solid var(--brand-500);
  outline-offset: -4px;
}

.t-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 16px;
  margin-top: 16px;
}

.t-card {
  display: flex;
  flex-direction: column;
  min-width: 0;
  height: 265px;
  overflow: hidden;
  border-radius: 8px;
  background: var(--surface-card);
  box-shadow: 0 1px 4px rgb(0 0 0 / 8%);
}

.t-card__thumb {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  height: 160px;
  background: linear-gradient(152.85deg, #131e3a 0%, #1a2a50 100%);
}

.t-card__icon {
  color: rgb(255 255 255 / 50%);
}

.t-card__body {
  display: flex;
  flex: 1;
  flex-direction: column;
  padding: 12px;
}

.t-card__name {
  margin: 0;
  overflow: hidden;
  font-size: 14px;
  font-weight: 600;
  line-height: 19px;
  color: var(--ink-900);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.t-card__tags {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 28px;
  min-width: 0;
  padding-top: 8px;
}

.t-badge {
  flex: none;
  padding: 3px 7px;
  border-radius: 4px;
  font-size: 12px;
  line-height: 12px;
}

.t-badge--system {
  color: var(--success-strong);
  background: #f0f9eb;
  border: 1px solid #e1f3d8;
}

.t-badge--custom {
  color: var(--ink-500);
  background: #f4f4f5;
  border: 1px solid #e9e9eb;
}

.t-badge--cat {
  color: var(--warning-strong);
  background: #fff;
  border: 1px solid #f3d19e;
}

.t-card__time {
  overflow: hidden;
  font-size: 12px;
  color: var(--ink-500);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.t-card__actions {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 34px;
  padding-top: 10px;
}

.t-use-btn {
  height: 24px;
  padding: 0 11px;
  border-color: var(--brand-100);
  color: var(--brand-600);
  background: var(--brand-50);
  font-size: 12px;
}

.t-del-btn {
  height: 24px;
  padding: 0 11px;
  border-color: #fab6b6;
  color: var(--danger-strong);
  background: #fef0f0;
  font-size: 12px;
}

.t-del-btn:hover,
.t-del-btn:focus {
  border-color: #f56c6c;
  color: var(--danger-strong);
  background: #fef0f0;
}

.t-use-btn:hover,
.t-use-btn:focus {
  border-color: var(--brand-500);
  color: var(--brand-600);
  background: var(--brand-50);
}

.skeleton-card {
  padding: 0;
}

.skeleton-thumb {
  height: 160px;
}

.skeleton-line {
  height: 12px;
  margin: 12px;
  border-radius: 999px;
}

.skeleton-line--short {
  width: 52%;
}

.grid-empty {
  grid-column: 1 / -1;
}

.pager {
  display: flex;
  justify-content: flex-end;
  padding: 8px 16px;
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

.form-tip {
  margin-top: 4px;
  font-size: 12px;
  line-height: 18px;
  color: var(--ink-500);
}

/* Figma 71:2 从大屏创建模板弹窗：w480 / label 80 宽 12px / 名称 0-128 计数 */
.tpl-create-form :deep(.el-form-item__label) {
  font-size: 12px;
}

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

@media (width <= 1280px) {
  .t-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (width <= 900px) {
  .t-grid {
    grid-template-columns: 1fr;
  }

  .bi-toolbar {
    align-items: stretch;
  }
}
</style>
