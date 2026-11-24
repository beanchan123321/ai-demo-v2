<!-- @AI-GEN:2026-11-24 [FIX] by [Codex] vue_developer - 模板管理对接 data-bi 真实契约（ADV-124）：
     数组列表 + 关键词/分类本地筛选与分页、从大屏创建模板、zip 真实导入、使用模板（panelName/realName）、
     使用记录 403 静默、应用到大屏需选目标并确认覆盖；移除 sessionStorage 覆盖与 mock 兜底分支。
     视觉骨架沿用 Figma 44:2（标题行 + 6 分类 Tab + 5 列卡片网格 312x265）。 -->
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
          aria-label="排序字段"
        >
          <el-option
            label="创建时间"
            value="createTime"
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
        <el-button @click="resetFilters">
          <el-icon><Refresh /></el-icon>
          <span>重置</span>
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
          @click="openImport"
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
        v-if="loading && !list.length"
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
        v-loading="loading"
        class="t-grid"
      >
        <article
          v-for="item in list"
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
              :title="textOrDash(item.name)"
            >
              {{ textOrDash(item.name) }}
            </h3>
            <div class="t-card__tags">
              <span
                class="t-badge"
                :class="isSelfTemplate(item) ? 't-badge--custom' : 't-badge--system'"
              >
                {{ isSelfTemplate(item) ? '自建' : '系统' }}
              </span>
              <span class="t-badge t-badge--cat">
                {{ categoryLabel(item) }}
              </span>
              <span class="t-card__time">
                {{ formatDateTime(item.createTime) }}
              </span>
            </div>
            <div class="t-card__actions">
              <el-button
                class="t-use-btn"
                size="small"
                :loading="isBusy(item, 'use')"
                :disabled="isItemBusy(item)"
                @click="openUse(item)"
              >
                使用
              </el-button>
              <el-dropdown
                trigger="click"
                @command="(cmd) => handleCardCommand(cmd, item)"
              >
                <el-button
                  size="small"
                  :disabled="isItemBusy(item)"
                  aria-label="更多模板操作"
                >
                  更多
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="usages">
                      使用记录
                    </el-dropdown-item>
                    <el-dropdown-item command="apply">
                      应用到大屏
                    </el-dropdown-item>
                    <el-dropdown-item
                      v-if="canDelete(item)"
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
          </div>
        </article>
        <EmptyState
          v-if="!list.length && !loadError"
          class="grid-empty"
          title="暂无模板"
          :description="emptyDescription"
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
            :model-value="useTemplateItem?.name || '-'"
            disabled
          />
        </el-form-item>
        <el-form-item
          label="驾驶舱名称"
          prop="panelName"
        >
          <el-input
            v-model="useForm.panelName"
            maxlength="50"
            show-word-limit
            placeholder="新驾驶舱名称"
            @keyup.enter="submitUse"
          />
          <div class="form-tip">
            将基于模板内容新建一个草稿驾驶舱，可在编辑器中继续调整。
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
      v-model="importVisible"
      title="导入模板"
      width="480px"
      append-to-body
      :close-on-click-modal="false"
      :before-close="handleImportClose"
      class="bi-dialog"
    >
      <el-form
        ref="importFormRef"
        :model="importForm"
        :rules="importRules"
        label-width="96px"
        @submit.prevent
      >
        <el-form-item
          label="模板文件"
          prop="fileName"
        >
          <el-upload
            v-model:file-list="importFileList"
            :auto-upload="false"
            :limit="1"
            accept=".zip"
            :on-change="handleFileChange"
            :on-remove="handleFileRemove"
            :on-exceed="handleFileExceed"
          >
            <el-button>
              选择 zip 文件
            </el-button>
          </el-upload>
          <div class="form-tip">
            仅支持由「导出模板」生成的 zip 压缩包。
          </div>
        </el-form-item>
        <el-form-item label="模板分类">
          <el-select
            v-model="importForm.category"
            clearable
            placeholder="未分类（可选）"
            style="width: 100%"
          >
            <el-option
              v-for="choice in categoryChoices"
              :key="choice.value"
              :label="choice.label"
              :value="choice.value"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button
          :disabled="importing"
          @click="importVisible = false"
        >
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="importing"
          @click="submitImport"
        >
          导入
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
          prop="sourcePanelId"
        >
          <el-select
            v-model="form.sourcePanelId"
            filterable
            :loading="panelOptionsLoading"
            placeholder="选择源大屏"
            style="width: 100%"
          >
            <el-option
              v-for="panel in panelOptions"
              :key="panel.id"
              :label="textOrDash(panel.name)"
              :value="String(panel.id)"
            />
          </el-select>
          <div
            v-if="panelOptionsError"
            class="form-tip form-tip--error"
          >
            {{ panelOptionsError }}
            <el-button
              link
              type="primary"
              size="small"
              @click="loadPanelOptions"
            >
              重试
            </el-button>
          </div>
          <div
            v-else
            class="form-tip"
          >
            模板将复制所选大屏的画布样式、布局与图表配置。
          </div>
        </el-form-item>
        <el-form-item label="模板分类">
          <el-select
            v-model="form.category"
            clearable
            placeholder="未分类（可选）"
            style="width: 100%"
          >
            <el-option
              v-for="choice in categoryChoices"
              :key="choice.value"
              :label="choice.label"
              :value="choice.value"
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

    <el-dialog
      v-model="applyVisible"
      title="应用模板到大屏"
      width="480px"
      append-to-body
      :close-on-click-modal="false"
      :before-close="handleApplyClose"
      class="bi-dialog"
    >
      <el-form
        ref="applyFormRef"
        :model="applyForm"
        :rules="applyRules"
        label-width="96px"
        @submit.prevent
      >
        <el-form-item label="模板">
          <el-input
            :model-value="applyTemplateItem?.name || '-'"
            disabled
          />
        </el-form-item>
        <el-form-item
          label="目标大屏"
          prop="panelId"
        >
          <el-select
            v-model="applyForm.panelId"
            filterable
            :loading="panelOptionsLoading"
            placeholder="选择目标大屏"
            style="width: 100%"
          >
            <el-option
              v-for="panel in panelOptions"
              :key="panel.id"
              :label="textOrDash(panel.name)"
              :value="String(panel.id)"
            />
          </el-select>
          <div
            v-if="panelOptionsError"
            class="form-tip form-tip--error"
          >
            {{ panelOptionsError }}
            <el-button
              link
              type="primary"
              size="small"
              @click="loadPanelOptions"
            >
              重试
            </el-button>
          </div>
          <div
            v-else
            class="form-tip form-tip--warn"
          >
            应用将覆盖目标大屏的画布样式与布局，目标大屏现有图表配置保持不变。
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button
          :disabled="applying"
          @click="applyVisible = false"
        >
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="applying"
          @click="submitApply"
        >
          应用
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="usageVisible"
      :title="usageTemplateItem ? '使用记录 · ' + usageTemplateItem.name : '模板使用记录'"
      width="640px"
      append-to-body
      class="bi-dialog"
    >
      <div
        v-if="usageLoading"
        class="usage-skeleton"
        aria-busy="true"
      >
        <div
          v-for="n in 3"
          :key="n"
          class="usage-skeleton__row shimmer"
        />
      </div>
      <el-alert
        v-else-if="usageError"
        :title="usageError"
        type="warning"
        :closable="false"
        show-icon
      />
      <el-table
        v-else-if="usageList.length"
        :data="usageList"
        size="small"
        max-height="360"
      >
        <el-table-column
          label="使用人"
          min-width="120"
        >
          <template #default="{ row }">
            {{ textOrDash(row.realName || row.username) }}
          </template>
        </el-table-column>
        <el-table-column
          label="生成的大屏"
          min-width="180"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            {{ textOrDash(row.panelName) }}
          </template>
        </el-table-column>
        <el-table-column
          label="使用时间"
          width="170"
        >
          <template #default="{ row }">
            {{ formatDateTime(row.usedAt || row.createTime) }}
          </template>
        </el-table-column>
      </el-table>
      <EmptyState
        v-else
        title="暂无使用记录"
        description="该模板还没有被用于创建驾驶舱。"
      />
      <template #footer>
        <el-button @click="usageVisible = false">
          关闭
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Monitor, Plus, Refresh, Search, Upload } from '@element-plus/icons-vue'
import { EmptyState, formatDateTime, getPermCodes, getUser, useTablePage } from '@web/shared/src'
import {
  applyTemplate,
  deleteTemplate,
  getPanelTree,
  getTemplateList,
  getTemplateUsages,
  importTemplate,
  saveTemplate,
  useTemplate
} from '../api/bi'

const currentUser = getUser()
const isAdmin = getPermCodes().includes('*')

const categoryChoices = [
  { value: 'ops', label: '运营看板' },
  { value: 'overview', label: '数据概览' },
  { value: 'monitor', label: '监控大屏' }
]
const categoryLabels = {
  ops: '运营看板',
  overview: '数据概览',
  monitor: '监控大屏'
}

const tabs = [
  { key: 'all', label: '全部' },
  { key: 'type:system', label: '系统模板' },
  { key: 'type:self', label: '自建模板' },
  { key: 'cat:ops', label: '运营看板' },
  { key: 'cat:overview', label: '数据概览' },
  { key: 'cat:monitor', label: '监控大屏' }
]
const activeTab = ref('all')

const draftSort = ref('createTime')
const draftOrder = ref('desc')
const appliedSort = ref('createTime')
const appliedOrder = ref('desc')

const loadError = ref('')
const actionLoading = reactive({})
const panelOptions = ref([])
const panelOptionsLoading = ref(false)
const panelOptionsError = ref('')

function textOrDash(value) {
  if (value === null || value === undefined) return '-'
  return String(value).trim() ? value : '-'
}

function isSelfTemplate(item) {
  // 后端新增模板默认 templateType=self；历史无该字段的行按自建模板处理
  return String(item?.templateType || 'self').toLowerCase() === 'self'
}

function categoryLabel(item) {
  const code = String(item?.category || '').trim()
  if (!code) return '未分类'
  return categoryLabels[code] || code
}

function canDelete(item) {
  if (!isSelfTemplate(item)) return false
  if (isAdmin) return true
  const owner = String(item?.createBy || '').trim()
  if (!owner) return true
  return owner === currentUser?.username || owner === currentUser?.realName
}

function isBusy(item, action) {
  return Boolean(actionLoading[item.id + ':' + action])
}

function isItemBusy(item) {
  return ['use', 'delete'].some((action) => isBusy(item, action))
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

function matchTab(item) {
  const key = activeTab.value
  if (key === 'all') return true
  if (key.startsWith('type:')) {
    const wantSelf = key.slice(5) === 'self'
    return isSelfTemplate(item) === wantSelf
  }
  if (key.startsWith('cat:')) {
    return String(item?.category || '') === key.slice(4)
  }
  return true
}

function matchKeyword(item, keyword) {
  if (!keyword) return true
  const haystack = [item?.name, categoryLabel(item), item?.createBy].join(' ').toLowerCase()
  return haystack.includes(keyword)
}

function sortRecords(records) {
  const dir = appliedOrder.value === 'asc' ? 1 : -1
  return [...records].sort((a, b) => {
    if (appliedSort.value === 'name') {
      return String(a.name || '').localeCompare(String(b.name || ''), 'zh-CN') * dir
    }
    const av = new Date(a.createTime || 0).getTime() || 0
    const bv = new Date(b.createTime || 0).getTime() || 0
    return (av - bv) * dir
  })
}

let cache = null
let needFetch = true
let loadSeq = 0
let lastResult = { data: { records: [], total: 0 } }

async function loadTemplates(params) {
  const seq = ++loadSeq
  loadError.value = ''
  try {
    if (needFetch || cache === null) {
      const res = await getTemplateList()
      if (seq !== loadSeq) return lastResult
      cache = Array.isArray(res?.data) ? res.data : []
      needFetch = false
    }
    const keyword = String(params.keyword || '').trim().toLowerCase()
    const filtered = cache.filter((item) => matchTab(item) && matchKeyword(item, keyword))
    const sorted = sortRecords(filtered)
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
    if (seq === loadSeq) loadError.value = err?.message || '模板列表加载失败，请重试'
    return lastResult
  }
}

const { loading, list, total, query, load, reset } = useTablePage(
  loadTemplates,
  { keyword: '' },
  { pageSize: 20 }
)

const emptyDescription = computed(() => {
  if (activeTab.value === 'all') return '还没有模板，可从已有大屏创建或导入模板压缩包。'
  return '该分类下暂无模板，可切换分类或调整搜索条件。'
})

function handleSearch() {
  appliedSort.value = draftSort.value
  appliedOrder.value = draftOrder.value
  load(true)
}

function switchTab(key) {
  activeTab.value = key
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

function refreshList() {
  needFetch = true
  return load(true)
}

async function loadPanelOptions() {
  panelOptionsLoading.value = true
  panelOptionsError.value = ''
  try {
    const res = await getPanelTree()
    const nodes = flattenNodes(Array.isArray(res?.data) ? res.data : [])
    panelOptions.value = nodes.filter((node) => node.nodeType === 'panel')
  } catch (err) {
    panelOptions.value = []
    panelOptionsError.value = err?.message || '大屏列表加载失败'
  } finally {
    panelOptionsLoading.value = false
  }
}

function panelNameOf(panelId) {
  const target = panelOptions.value.find((panel) => String(panel.id) === String(panelId))
  return target?.name || ''
}

/* ── 使用模板 ── */
const useVisible = ref(false)
const using = ref(false)
const useTemplateItem = ref(null)
const useFormRef = ref(null)
const useFormSnapshot = ref('')
const useForm = reactive({ panelName: '' })
const useRules = {
  panelName: [
    { required: true, message: '请输入新驾驶舱名称（不超过 50 个字符）', trigger: 'blur' },
    { max: 50, message: '驾驶舱名称不能超过 50 个字符', trigger: 'blur' }
  ]
}

function snapshotUseForm() {
  useFormSnapshot.value = JSON.stringify({ panelName: useForm.panelName })
}

function openUse(item) {
  useTemplateItem.value = item
  useForm.panelName = (item?.name || '模板') + '-副本'
  snapshotUseForm()
  useVisible.value = true
}

async function handleUseClose(done) {
  if (JSON.stringify({ panelName: useForm.panelName }) === useFormSnapshot.value) {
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
  const template = useTemplateItem.value
  if (!template) return
  const panelName = useForm.panelName.trim()
  using.value = true
  setBusy(template, 'use', true)
  try {
    await useTemplate(template.id, {
      panelName,
      realName: currentUser?.realName || currentUser?.username || ''
    })
    ElMessage.success('驾驶舱「' + panelName + '」已创建')
    snapshotUseForm()
    useVisible.value = false
    await refreshList()
  } catch {
    /* 请求层已提示，保留已填名称 */
  } finally {
    using.value = false
    setBusy(template, 'use', false)
  }
}

/* ── 导入模板 ── */
const importVisible = ref(false)
const importing = ref(false)
const importFormRef = ref(null)
const importFile = ref(null)
const importFileList = ref([])
const importFormSnapshot = ref('')
const importForm = reactive({ category: '', fileName: '' })
const importRules = {
  fileName: [{ required: true, message: '请选择要导入的 zip 模板压缩包', trigger: 'change' }]
}

function importSnapshotOf() {
  return { category: importForm.category, fileName: importForm.fileName }
}

function openImport() {
  importFile.value = null
  importFileList.value = []
  Object.assign(importForm, { category: '', fileName: '' })
  importFormSnapshot.value = JSON.stringify(importSnapshotOf())
  importVisible.value = true
}

function handleFileChange(uploadFile) {
  importFile.value = uploadFile?.raw || null
  importForm.fileName = uploadFile?.name || ''
  importFormRef.value?.validateField('fileName').catch(() => {})
}

function handleFileRemove() {
  importFile.value = null
  importForm.fileName = ''
  importFileList.value = []
}

function handleFileExceed() {
  ElMessage.warning('一次只能导入一个模板压缩包，请先移除已选文件')
}

async function handleImportClose(done) {
  if (JSON.stringify(importSnapshotOf()) === importFormSnapshot.value) {
    done()
    return
  }
  const confirmed = await ElMessageBox.confirm('导入内容尚未提交，关闭后将丢失，确认关闭？', '放弃导入', {
    confirmButtonText: '放弃导入',
    cancelButtonText: '继续编辑',
    type: 'warning'
  }).catch(() => false)
  if (confirmed) done()
}

async function submitImport() {
  if (!importFormRef.value || importing.value) return
  const valid = await importFormRef.value.validate().catch(() => false)
  if (!valid) return
  if (!importFile.value) {
    ElMessage.warning('请选择要导入的 zip 模板压缩包')
    return
  }
  importing.value = true
  try {
    const formData = new FormData()
    formData.append('file', importFile.value)
    if (importForm.category) formData.append('category', importForm.category)
    await importTemplate(formData)
    ElMessage.success('模板导入成功')
    importFormSnapshot.value = JSON.stringify(importSnapshotOf())
    importVisible.value = false
    await refreshList()
  } catch {
    /* 请求层已提示，保留已选文件 */
  } finally {
    importing.value = false
  }
}

/* ── 从大屏创建模板 ── */
const formVisible = ref(false)
const formRef = ref(null)
const saving = ref(false)
const formSnapshot = ref('')
const form = reactive({ name: '', sourcePanelId: '', category: '' })
const formRules = {
  name: [
    { required: true, message: '请输入模板名称（不超过 128 个字符）', trigger: 'blur' },
    { max: 128, message: '模板名称不能超过 128 个字符', trigger: 'blur' }
  ],
  sourcePanelId: [{ required: true, message: '请选择来源大屏', trigger: 'change' }]
}

function formSnapshotOf() {
  return { name: form.name, sourcePanelId: form.sourcePanelId, category: form.category }
}

function openCreate() {
  Object.assign(form, { name: '', sourcePanelId: '', category: '' })
  formSnapshot.value = JSON.stringify(formSnapshotOf())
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
  try {
    await saveTemplate({
      name: form.name.trim(),
      sourcePanelId: form.sourcePanelId,
      category: form.category || '',
      templateType: 'self'
    })
    ElMessage.success('模板创建成功')
    formSnapshot.value = JSON.stringify(formSnapshotOf())
    formVisible.value = false
    await refreshList()
  } catch {
    /* 请求层已提示，保留已填内容 */
  } finally {
    saving.value = false
  }
}

/* ── 应用模板到大屏 ── */
const applyVisible = ref(false)
const applying = ref(false)
const applyTemplateItem = ref(null)
const applyFormRef = ref(null)
const applyForm = reactive({ panelId: '' })
const applyRules = {
  panelId: [{ required: true, message: '请选择目标大屏', trigger: 'change' }]
}

function openApply(item) {
  applyTemplateItem.value = item
  applyForm.panelId = ''
  applyVisible.value = true
  loadPanelOptions()
}

async function handleApplyClose(done) {
  if (!applyForm.panelId) {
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

async function submitApply() {
  if (!applyFormRef.value || applying.value) return
  const valid = await applyFormRef.value.validate().catch(() => false)
  if (!valid) return
  const template = applyTemplateItem.value
  if (!template) return
  const targetName = panelNameOf(applyForm.panelId) || '目标大屏'
  const confirmed = await ElMessageBox.confirm(
    '应用后「' + targetName + '」的画布样式与布局将被模板覆盖，且不可撤销。确认应用？',
    '确认覆盖画布',
    { confirmButtonText: '确认覆盖', cancelButtonText: '取消', type: 'warning' }
  ).catch(() => false)
  if (!confirmed) return
  applying.value = true
  try {
    await applyTemplate(template.id, applyForm.panelId)
    ElMessage.success('模板已应用到「' + targetName + '」')
    applyVisible.value = false
  } catch {
    /* 请求层已提示，保留已选目标 */
  } finally {
    applying.value = false
  }
}

/* ── 使用记录 ── */
const usageVisible = ref(false)
const usageLoading = ref(false)
const usageError = ref('')
const usageList = ref([])
const usageTemplateItem = ref(null)
let usageSeq = 0

async function openUsages(item) {
  usageTemplateItem.value = item
  usageList.value = []
  usageError.value = ''
  usageVisible.value = true
  const seq = ++usageSeq
  usageLoading.value = true
  try {
    const res = await getTemplateUsages(item.id)
    if (seq !== usageSeq) return
    usageList.value = Array.isArray(res?.data) ? res.data : []
  } catch (err) {
    if (seq !== usageSeq) return
    const status = err?.response?.status ?? err?.code
    usageError.value = status === 403 ? '仅模板创建者可查看使用记录' : err?.message || '使用记录加载失败，请重试'
  } finally {
    if (seq === usageSeq) usageLoading.value = false
  }
}

/* ── 删除模板 ── */
async function confirmDelete(item) {
  if (isBusy(item, 'delete')) return
  const confirmed = await ElMessageBox.confirm(
    '删除后「' + textOrDash(item.name) + '」将不可再被使用，已用它创建的驾驶舱不受影响。确认删除？',
    '确认删除模板',
    { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
  ).catch(() => false)
  if (!confirmed) return
  setBusy(item, 'delete', true)
  try {
    await deleteTemplate(item.id)
    ElMessage.success('模板已删除')
    await refreshList()
  } catch {
    /* 请求层已提示 */
  } finally {
    setBusy(item, 'delete', false)
  }
}

function handleCardCommand(command, item) {
  if (command === 'usages') openUsages(item)
  else if (command === 'apply') openApply(item)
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

.bi-search {
  width: 200px;
  margin-left: 4px;
}

.bi-sort-field {
  width: 130px;
}

.bi-sort-order {
  width: 78px;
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
  position: relative;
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

.t-card__actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.t-use-btn {
  height: 24px;
  padding: 0 11px;
  border-color: var(--brand-100);
  color: var(--brand-600);
  background: var(--brand-50);
  font-size: 12px;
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

.form-tip--error {
  color: var(--danger-strong);
}

.form-tip--warn {
  color: var(--warning-strong);
}

.usage-skeleton {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 8px 0;
}

.usage-skeleton__row {
  height: 32px;
  border-radius: 6px;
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

