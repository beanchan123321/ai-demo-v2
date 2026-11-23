<!-- @AI-GEN:2026-11-23 [R3] by [Codex] vue_developer - 微服务管理：严格按 47:2 骨架派生（页头+AI栏+筛选+表格，无统计卡） -->
<template>
  <div class="page-shell micro-page">
    <PageHeader
      title="微服务管理"
      subtitle="维护微应用注册中心，Shell 依据启用清单动态加载路由与远程入口"
      :breadcrumb="['系统管理', '微服务管理']"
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

    <AiAskBar placeholder="例如：列出当前启用的微应用" />

    <p class="scroll-hint">
      表格支持横向滚动，查看完整字段与操作
    </p>

    <FilterBar
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
    >
      <el-form-item label="关键字">
        <el-input
          v-model="query.keyword"
          placeholder="appCode / 应用名称"
          clearable
          aria-label="微应用关键字筛选"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="状态">
        <el-select
          v-model="query.status"
          placeholder="全部状态"
          clearable
          aria-label="微应用状态筛选"
        >
          <el-option
            label="启用"
            :value="1"
          />
          <el-option
            label="停用"
            :value="0"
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
          @click="refresh()"
        >
          重试
        </el-button>
      </template>
    </el-alert>

    <section class="panel-card table-card">
      <div class="table-toolbar">
        <el-button
          v-if="canEdit"
          type="primary"
          :icon="Plus"
          class="tb-btn"
          @click="openCreate"
        >
          注册微应用
        </el-button>
      </div>

      <div
        v-if="loading && !list.length"
        class="skeleton-list"
        aria-busy="true"
        aria-label="微应用列表加载中"
      >
        <div
          v-for="i in 5"
          :key="i"
          class="skeleton-row shimmer"
        />
      </div>

      <template v-else>
        <el-table
          v-loading="loading"
          :data="list"
          row-key="id"
          class="table-stagger"
        >
          <el-table-column
            prop="appCode"
            label="appCode"
            min-width="130"
          >
            <template #default="{ row }">
              <span class="mono app-code">{{ row.appCode || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="appName"
            label="应用名称"
            min-width="130"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ row.appName || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="version"
            label="版本"
            width="96"
            align="center"
          >
            <template #default="{ row }">
              <span class="mono">{{ row.version || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="routePrefix"
            label="路由前缀"
            min-width="120"
          >
            <template #default="{ row }">
              <span class="mono">{{ row.routePrefix || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="entryUrl"
            label="入口地址"
            min-width="260"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <div class="entry-cell">
                <span class="mono entry-text">{{ row.entryUrl || '-' }}</span>
                <el-button
                  v-if="row.entryUrl"
                  link
                  :icon="CopyDocument"
                  class="copy-btn"
                  aria-label="复制入口地址"
                  @click="copyEntry(row.entryUrl)"
                />
              </div>
            </template>
          </el-table-column>
          <el-table-column
            prop="description"
            label="描述"
            min-width="220"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ row.description || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="sortOrder"
            label="排序"
            width="76"
            align="center"
          >
            <template #default="{ row }">
              {{ row.sortOrder ?? 0 }}
            </template>
          </el-table-column>
          <el-table-column
            prop="status"
            label="状态"
            width="96"
            align="center"
          >
            <template #default="{ row }">
              <el-switch
                :model-value="Number(row.status)"
                :active-value="1"
                :inactive-value="0"
                :loading="busy.id === row.id && busy.action === 'status'"
                :disabled="isBusy(row.id) || !canEdit"
                :aria-label="'切换 ' + row.appName + ' 状态'"
                @change="(value) => toggleStatus(row, value)"
              />
            </template>
          </el-table-column>
          <el-table-column
            prop="updateTime"
            label="更新时间"
            width="170"
            align="center"
          >
            <template #default="{ row }">
              {{ formatDateTime(row.updateTime) }}
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="130"
            fixed="right"
            align="center"
          >
            <template #default="{ row }">
              <div class="op-cell">
                <el-button
                  v-if="canEdit"
                  link
                  class="op-edit"
                  :disabled="isBusy(row.id)"
                  @click="openEdit(row)"
                >
                  编辑
                </el-button>
                <el-button
                  v-if="canEdit"
                  link
                  class="op-danger"
                  :disabled="isBusy(row.id)"
                  @click="removeApp(row)"
                >
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              title="暂无微应用"
              description="调整筛选条件，或先注册一个微应用。"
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

    <el-dialog
      v-model="formVisible"
      :title="isEdit ? '编辑微应用' : '注册微应用'"
      width="600px"
      top="6vh"
      :close-on-click-modal="false"
      :before-close="handleDialogClose"
      @closed="resetForm"
    >
      <div class="dialog-scroll">
        <el-form
          ref="formRef"
          :model="form"
          :rules="formRules"
          label-width="96px"
          @submit.prevent
        >
          <el-form-item
            label="appCode"
            prop="appCode"
          >
            <el-input
              v-model="form.appCode"
              maxlength="32"
              :disabled="isEdit"
              placeholder="小写字母/数字/中划线，如 data-bi"
              @input="onAppCodeInput"
            />
            <p class="form-tip">
              唯一标识，需与前端 vite base 一致；创建后不可修改。
            </p>
          </el-form-item>
          <el-form-item
            label="应用名称"
            prop="appName"
          >
            <el-input
              v-model="form.appName"
              maxlength="32"
              placeholder="如：数据分析（≤32 字）"
            />
          </el-form-item>
          <el-form-item
            label="入口地址"
            prop="entryUrl"
          >
            <el-input
              v-model="form.entryUrl"
              maxlength="200"
              placeholder="/micro/&lt;appCode&gt;/remoteEntry.js"
              @input="onEntryInput"
            />
            <p class="form-tip">
              约定格式：/micro/&lt;appCode&gt;/remoteEntry.js，同源部署由网关转发。
            </p>
          </el-form-item>
          <el-form-item
            label="路由前缀"
            prop="routePrefix"
          >
            <el-input
              v-model="form.routePrefix"
              maxlength="32"
              placeholder="如：/bi"
            />
          </el-form-item>
          <el-form-item
            label="版本"
            prop="version"
          >
            <el-input
              v-model="form.version"
              maxlength="16"
              placeholder="语义化版本，如 1.0.0"
            />
          </el-form-item>
          <el-form-item
            label="描述"
            prop="description"
          >
            <el-input
              v-model="form.description"
              type="textarea"
              :rows="3"
              maxlength="200"
              show-word-limit
              placeholder="说明该微应用承载的能力（≤200 字）"
            />
          </el-form-item>
          <el-form-item
            label="排序"
            prop="sortOrder"
          >
            <el-input-number
              v-model="form.sortOrder"
              :min="0"
              :max="9999"
              controls-position="right"
            />
            <span class="form-tip form-tip--inline">数值越小越靠前</span>
          </el-form-item>
          <el-form-item
            label="状态"
            prop="status"
          >
            <el-radio-group v-model="form.status">
              <el-radio :value="1">
                启用
              </el-radio>
              <el-radio :value="0">
                停用
              </el-radio>
            </el-radio-group>
          </el-form-item>
        </el-form>
      </div>
      <template #footer>
        <el-button
          :disabled="submitting"
          @click="formVisible = false"
        >
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="submitting"
          @click="submitForm"
        >
          确定
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CopyDocument, MagicStick, Plus } from '@element-plus/icons-vue'
import { AiAskBar, EmptyState, FilterBar, PageHeader, formatDateTime, hasPermission, useTablePage } from '@web/shared/src'
import { deleteMicroApp, getMicroAppPage, saveMicroApp, updateMicroApp, updateMicroAppStatus } from '../api/admin'

const canEdit = computed(() => hasPermission('micro:edit') || hasPermission('micro-app:edit'))

const loadError = ref('')

let seq = 0
const STALE = Symbol('stale')

async function loadApps(params) {
  const current = ++seq
  const res = await getMicroAppPage(params)
  if (current !== seq) throw STALE
  return res
}

const { loading, list, total, query, load } = useTablePage(
  loadApps,
  { keyword: '', status: '' },
  { immediate: false }
)

async function refresh(resetPage = false) {
  loadError.value = ''
  try {
    await load(resetPage)
  } catch (error) {
    if (error !== STALE) loadError.value = error?.message || '微应用列表加载失败，请重试'
  }
}

function handleSearch() {
  refresh(true)
}

function handleReset() {
  query.keyword = ''
  query.status = ''
  refresh(true)
}

function focusAi() {
  document.querySelector('.ai-ask input')?.focus()
}

onMounted(() => {
  refresh()
})

const busy = reactive({ id: '', action: '' })
function isBusy(id) {
  return Boolean(busy.id) && busy.id === id
}

async function toggleStatus(row, next) {
  const target = Number(next)
  const label = target === 1 ? '启用' : '停用'
  const tip = target === 1
    ? '启用后 Shell 刷新将加载该微应用路由。'
    : '停用后 Shell 刷新不再加载该微应用，已打开页面需刷新浏览器生效。'
  const ok = await ElMessageBox.confirm('确认' + label + '微应用「' + row.appName + '」？' + tip, label + '确认', {
    type: target === 1 ? 'info' : 'warning',
    confirmButtonText: '确认' + label,
    cancelButtonText: '取消'
  }).then(() => true).catch(() => false)
  if (!ok) return
  busy.id = row.id
  busy.action = 'status'
  try {
    await updateMicroAppStatus(row.id, target)
    ElMessage.success('微应用已' + label)
    await refresh()
  } finally {
    busy.id = ''
    busy.action = ''
  }
}

async function removeApp(row) {
  const ok = await ElMessageBox.confirm(
    '删除微应用「' + row.appName + '（' + row.appCode + '）」后，Shell 将不再加载其路由与页面，操作不可撤销。',
    '删除微应用',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
  ).then(() => true).catch(() => false)
  if (!ok) return
  busy.id = row.id
  busy.action = 'delete'
  try {
    await deleteMicroApp(row.id)
    ElMessage.success('微应用已删除')
    await refresh()
  } finally {
    busy.id = ''
    busy.action = ''
  }
}

async function copyEntry(text) {
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('入口地址已复制')
  } catch {
    ElMessage.warning('当前浏览器不支持自动复制，请手动选择复制')
  }
}

const formVisible = ref(false)
const isEdit = ref(false)
const submitting = ref(false)
const formRef = ref(null)
const form = reactive(emptyForm())
let formSnapshot = ''
let entryTouched = false

function emptyForm() {
  return {
    id: '',
    appCode: '',
    appName: '',
    entryUrl: '',
    routePrefix: '',
    version: '1.0.0',
    description: '',
    sortOrder: 1,
    status: 1
  }
}

const formRules = {
  appCode: [
    { required: true, message: '请输入 appCode', trigger: 'blur' },
    { pattern: /^[a-z][a-z0-9-]{1,31}$/, message: '2-32 位小写字母开头，仅允许小写字母、数字、中划线', trigger: 'blur' }
  ],
  appName: [
    { required: true, message: '请输入应用名称', trigger: 'blur' },
    { max: 32, message: '应用名称不能超过 32 个字符', trigger: 'blur' }
  ],
  entryUrl: [
    { required: true, message: '请输入入口地址', trigger: 'blur' },
    { pattern: /^\/micro\/[a-z0-9-]+\/remoteEntry\.js$/, message: '格式应为 /micro/<appCode>/remoteEntry.js', trigger: 'blur' }
  ],
  routePrefix: [
    { required: true, message: '请输入路由前缀', trigger: 'blur' },
    { pattern: /^\/[a-z0-9-]+$/, message: '路由前缀需以 / 开头，仅允许小写字母、数字、中划线', trigger: 'blur' }
  ],
  version: [
    { required: true, message: '请输入版本号', trigger: 'blur' },
    { pattern: /^\d+\.\d+\.\d+$/, message: '版本号格式应为 1.0.0', trigger: 'blur' }
  ],
  description: [{ max: 200, message: '描述不能超过 200 个字符', trigger: 'blur' }]
}

function onAppCodeInput() {
  if (isEdit.value || entryTouched) return
  form.entryUrl = form.appCode ? '/micro/' + form.appCode + '/remoteEntry.js' : ''
}

function onEntryInput() {
  entryTouched = true
}

function openCreate() {
  isEdit.value = false
  entryTouched = false
  Object.assign(form, emptyForm())
  formVisible.value = true
  formSnapshot = JSON.stringify(form)
}

function openEdit(row) {
  isEdit.value = true
  entryTouched = true
  Object.assign(form, {
    id: row.id,
    appCode: row.appCode || '',
    appName: row.appName || '',
    entryUrl: row.entryUrl || '',
    routePrefix: row.routePrefix || '',
    version: row.version || '1.0.0',
    description: row.description || '',
    sortOrder: Number(row.sortOrder ?? 0),
    status: Number(row.status ?? 1)
  })
  formVisible.value = true
  formSnapshot = JSON.stringify(form)
}

function handleDialogClose(done) {
  if (submitting.value) return
  if (JSON.stringify(form) === formSnapshot) {
    done()
    return
  }
  ElMessageBox.confirm('表单存在未保存的修改，关闭后将丢失，确认关闭？', '未保存修改', {
    type: 'warning',
    confirmButtonText: '放弃修改',
    cancelButtonText: '继续编辑'
  }).then(() => done()).catch(() => {})
}

function resetForm() {
  Object.assign(form, emptyForm())
  formSnapshot = ''
  entryTouched = false
  formRef.value?.clearValidate()
}

async function submitForm() {
  if (submitting.value) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  try {
    const payload = {
      appCode: form.appCode,
      appName: form.appName,
      entryUrl: form.entryUrl,
      routePrefix: form.routePrefix,
      version: form.version,
      description: form.description,
      sortOrder: form.sortOrder,
      status: form.status
    }
    if (isEdit.value) {
      await updateMicroApp(form.id, payload)
      ElMessage.success('微应用已更新')
    } else {
      await saveMicroApp(payload)
      ElMessage.success('微应用已注册')
    }
    formVisible.value = false
    await refresh()
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
/* 47:2 骨架派生：页头 68 / AI 栏 72 / KPI 卡 / 提示行 / 筛选卡 68 / 表格卡，块间距 20 */
.micro-page {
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

.scroll-hint {
  margin: 0;
  font-size: 12px;
  line-height: 18px;
  color: var(--ink-400);
}

.table-card {
  padding: 16px;
}

.table-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
}

.tb-btn {
  height: 32px;
  min-width: 102px;
}

.table-card :deep(.el-table .el-table__cell) {
  padding: 8px 0;
}

.table-card :deep(.el-table .cell) {
  padding-left: 8px;
  padding-right: 8px;
}

.table-card :deep(.el-table td.el-table__cell .cell) {
  color: #13293d;
}

.table-card :deep(.el-table__header .el-table__cell) {
  padding: 8px 0;
}

.table-card :deep(.el-switch) {
  height: 22px;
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

.app-code {
  font-weight: 600;
  color: var(--brand-600);
}

.entry-cell {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}

.entry-cell :deep(.el-button) {
  height: 22px;
}

.entry-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.copy-btn {
  padding: 0 2px;
  color: var(--ink-400);
}

.copy-btn:hover {
  color: var(--brand-600);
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

.op-edit {
  color: var(--brand-600);
}

.op-danger {
  color: var(--danger-strong);
}

.form-tip {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 18px;
  color: var(--ink-400);
}

.form-tip--inline {
  margin: 0 0 0 12px;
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
.table-stagger :deep(.el-table__body tr:nth-child(5)) { animation-delay: 0.16s; }

.dialog-scroll {
  max-height: 62vh;
  overflow-y: auto;
  padding-right: 6px;
}

@media (width <= 900px) {
  .table-toolbar {
    flex-wrap: wrap;
  }
}
</style>
