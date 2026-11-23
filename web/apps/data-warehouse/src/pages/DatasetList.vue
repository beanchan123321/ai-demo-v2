<!-- @AI-GEN:2026-11-23 [UPDATE] by [Codex] vue_developer - 数据集列表页：Figma 64:2 左侧分组树+右侧筛选/工具栏/表格，新建弹窗 81:1048，保留预览抽屉（ADV-110） -->
<template>
  <div class="page-shell dw-page dataset-layout">
    <aside class="panel-card dataset-panel">
      <div class="dataset-panel__head">
        <span class="dataset-panel__title">数据集分组</span>
        <el-button
          class="dataset-panel__add"
          link
          type="primary"
          aria-label="新增分组"
          @click="handleAddGroup"
        >
          <el-icon>
            <Plus />
          </el-icon>
        </el-button>
      </div>
      <nav
        class="dataset-panel__body"
        aria-label="数据集分组导航"
      >
        <button
          class="group-item"
          :class="{ 'is-active': !query.groupName }"
          type="button"
          @click="selectGroup('')"
        >
          全部数据集
        </button>
        <button
          v-for="item in groupOptions"
          :key="item"
          class="group-item"
          :class="{ 'is-active': query.groupName === item }"
          type="button"
          :title="item"
          @click="selectGroup(item)"
        >
          {{ item }}
        </button>
        <div
          v-if="!groupOptions.length"
          class="group-empty"
        >
          暂无分组
        </div>
      </nav>
    </aside>

    <div class="dataset-main">
      <FilterBar
        :loading="loading"
        @search="handleSearch"
        @reset="handleReset"
      >
        <el-form-item label="关键词">
          <el-input
            v-model="query.keyword"
            placeholder="搜索数据集名称"
            clearable
            style="width: 220px"
            @keyup.enter="handleSearch"
          />
        </el-form-item>
      </FilterBar>

      <section class="panel-card table-card">
        <div class="table-toolbar">
          <el-button
            type="primary"
            @click="openCreate"
          >
            <el-icon>
              <Plus />
            </el-icon>
            <span>新建数据集</span>
          </el-button>
        </div>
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
            row-key="id"
            class="data-table"
            element-loading-text="加载中..."
          >
            <el-table-column
              prop="name"
              label="名称"
              min-width="296"
            >
              <template #default="{ row }">
                <span class="strong">{{ row.name || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column
              label="类型"
              width="100"
            >
              <template #default="{ row }">
                <el-tag
                  effect="plain"
                  size="small"
                >
                  {{ typeLabel(row) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column
              prop="datasourceName"
              label="数据源"
              min-width="203"
            >
              <template #default="{ row }">
                <span class="cell-ellipsis">{{ row.datasourceName || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column
              label="创建人"
              width="90"
            >
              <template #default="{ row }">
                <span class="cell-ellipsis">{{ row.owner || row.creator || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column
              prop="createTime"
              label="创建时间"
              width="165"
              sortable
            >
              <template #default="{ row }">
                <span class="muted">{{ formatDateTime(row.createTime) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              label="操作"
              width="480"
              fixed="right"
            >
              <template #default="{ row }">
                <div class="row-actions">
                  <el-button
                    link
                    type="primary"
                    @click="openPreview(row)"
                  >
                    预览
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    @click="handleUnsupported('发布接口', 'API 网关接口')"
                  >
                    发布接口
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    @click="handleUnsupported('字段管理', '元数据接口')"
                  >
                    字段
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    @click="handleUnsupported('引用关系', '数据血缘接口')"
                  >
                    引用关系
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    @click="handleUnsupported('AI 智能分析', 'AI 分析服务')"
                  >
                    AI 智能
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    @click="openEdit(row)"
                  >
                    编辑
                  </el-button>
                  <el-button
                    link
                    type="danger"
                    :loading="deletingId === row.id"
                    :disabled="deletingId !== '' && deletingId !== row.id"
                    @click="handleDelete(row)"
                  >
                    删除
                  </el-button>
                </div>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState
                :title="loadError ? '数据集加载失败' : '暂无数据集'"
                :description="loadError ? '请检查网络或稍后重试，已保留当前筛选条件。' : '点击“新建数据集”沉淀第一个分析口径。'"
              >
                <el-button
                  v-if="loadError"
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

    <el-drawer
      v-model="previewVisible"
      :title="previewTitle"
      size="min(620px, 94vw)"
      destroy-on-close
    >
      <div
        v-loading="previewLoading"
        class="preview"
        element-loading-text="加载中..."
      >
        <div class="preview-meta">
          <div class="meta-item">
            <span class="meta-label">数据源</span>
            <span class="meta-value">{{ previewRow?.datasourceName || '-' }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">分组</span>
            <span class="meta-value">{{ previewRow?.groupName || '-' }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">行数</span>
            <span class="meta-value mono">{{ num(previewRow?.rowCount) }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">创建人</span>
            <span class="meta-value">{{ previewRow?.owner || '-' }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">创建时间</span>
            <span class="meta-value">{{ formatDateTime(previewRow?.createTime) }}</span>
          </div>
        </div>

        <section class="preview-section">
          <h4 class="preview-title">
            查询 SQL
          </h4>
          <pre class="sql-block mono">{{ previewRow?.sqlText || '-' }}</pre>
        </section>

        <section class="preview-section">
          <h4 class="preview-title">
            字段说明
          </h4>
          <el-table
            :data="previewFields"
            size="small"
            class="field-table"
          >
            <el-table-column
              prop="name"
              label="字段"
              min-width="140"
            >
              <template #default="{ row }">
                <span class="mono">{{ row.name || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column
              prop="type"
              label="类型"
              width="110"
            >
              <template #default="{ row }">
                {{ row.type || '-' }}
              </template>
            </el-table-column>
            <el-table-column
              prop="description"
              label="说明"
              min-width="160"
            >
              <template #default="{ row }">
                {{ row.description || '-' }}
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState
                title="暂无字段说明"
                description="该数据集尚未维护字段元数据。"
              />
            </template>
          </el-table>
        </section>
      </div>
    </el-drawer>

    <el-dialog
      v-model="dialogVisible"
      class="dw-dataset-dialog"
      :title="editingId ? '编辑数据集' : '新建数据集'"
      width="800px"
      top="8vh"
      :close-on-click-modal="false"
      :before-close="handleBeforeClose"
      @closed="handleDialogClosed"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        @submit.prevent
      >
        <el-form-item
          label="数据集名称"
          prop="name"
        >
          <el-input
            v-model="form.name"
            maxlength="100"
            show-word-limit
            placeholder="请输入数据集名称"
          />
        </el-form-item>
        <el-form-item
          label="所属分组"
          prop="groupName"
        >
          <el-select
            v-model="form.groupName"
            placeholder="选择分组"
            filterable
            allow-create
          >
            <el-option
              v-for="item in groupOptions"
              :key="item"
              :label="item"
              :value="item"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="数据源"
          prop="datasourceName"
        >
          <el-select
            v-model="form.datasourceName"
            placeholder="选择数据源"
            filterable
          >
            <el-option
              v-for="item in datasourceOptions"
              :key="item"
              :label="item"
              :value="item"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="数据集类型"
          prop="datasetType"
        >
          <el-radio-group v-model="form.datasetType">
            <el-radio-button value="TABLE">
              数据库表
            </el-radio-button>
            <el-radio-button value="SQL">
              自定义 SQL
            </el-radio-button>
            <el-radio-button value="API">
              API 数据
            </el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item
          v-if="sqlVisible"
          label="查询 SQL"
          prop="sqlText"
        >
          <el-input
            v-model="form.sqlText"
            type="textarea"
            :rows="7"
            class="mono"
            placeholder="SELECT ..."
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="closeDialog">
            取消
          </el-button>
          <el-button
            type="primary"
            :loading="submitting"
            :disabled="submitting"
            @click="submitForm"
          >
            确定
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { EmptyState, FilterBar, formatDateTime, formatNumber, useTablePage } from '@web/shared/src'
import {
  createDataset,
  deleteDataset,
  getDatasetDetail,
  getDatasetPage,
  getDatasourcePage,
  updateDataset
} from '../api/warehouse'

const groupOptions = ref([])
const datasourceOptions = ref([])
const loadError = ref(false)

function num(value) {
  return value === null || value === undefined || value === '' ? '-' : formatNumber(value)
}

function typeLabel(row) {
  return row.datasetType || row.type || '-'
}

async function loader(params) {
  try {
    const res = await getDatasetPage(params)
    loadError.value = false
    return res
  } catch {
    loadError.value = true
    return { data: { records: [], total: 0 } }
  }
}

const { loading, list, total, query, load, reset } = useTablePage(loader, { keyword: '', groupName: '' })

async function loadGroups() {
  try {
    const res = await getDatasetPage({ pageNum: 1, pageSize: 500 }, { silent: true })
    const rows = res?.data?.records ?? []
    groupOptions.value = [...new Set(rows.map((item) => item.groupName).filter(Boolean))]
  } catch {
    /* 分组加载失败不阻塞列表主流程 */
  }
}

async function loadDatasourceOptions() {
  try {
    const res = await getDatasourcePage({ pageNum: 1, pageSize: 200 }, { silent: true })
    datasourceOptions.value = [...new Set((res?.data?.records ?? []).map((item) => item.name).filter(Boolean))]
  } catch {
    /* 数据源选项加载失败不阻塞列表主流程 */
  }
}

function selectGroup(name) {
  query.groupName = name
  load(true)
}

function handleAddGroup() {
  ElMessage.info('新增分组依赖分组管理接口，当前环境未接入')
}

function handleUnsupported(action, dependency) {
  ElMessage.info(action + '依赖' + dependency + '，当前环境未接入')
}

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

const previewVisible = ref(false)
const previewLoading = ref(false)
const previewRow = ref(null)

const previewTitle = computed(() => '数据集预览 · ' + (previewRow.value?.name || ''))

const previewFields = computed(() => {
  const row = previewRow.value
  if (!row) return []
  if (Array.isArray(row.fields) && row.fields.length) {
    return row.fields.map((field) => ({
      name: field.name ?? field.fieldName ?? '-',
      type: field.type ?? field.dataType ?? '-',
      description: field.description ?? field.comment ?? '-'
    }))
  }
  const aliases = [...String(row.sqlText || '').matchAll(/\bAS\s+([A-Za-z_][\w]*)/gi)].map((match) => match[1])
  return aliases.map((name) => ({ name, type: '-', description: '查询结果字段' }))
})

async function openPreview(row) {
  previewRow.value = { ...row }
  previewVisible.value = true
  previewLoading.value = true
  try {
    const res = await getDatasetDetail(row.id)
    if (res?.data && typeof res.data === 'object') {
      previewRow.value = { ...row, ...res.data }
    }
  } catch {
    /* mock 未实现详情接口时使用列表行数据，保持预览可用 */
  } finally {
    previewLoading.value = false
  }
}

const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref(null)
const editingId = ref('')
const snapshot = ref('')
const deletingId = ref('')

function defaultForm() {
  return { name: '', groupName: '', datasourceName: '', datasetType: 'TABLE', sqlText: '' }
}

const form = reactive(defaultForm())

const sqlVisible = computed(() => form.datasetType === 'SQL' || !!editingId.value)

function validateSqlText(rule, value, callback) {
  if (!sqlVisible.value) {
    callback()
    return
  }
  if (!String(value || '').trim()) {
    callback(new Error('请输入查询 SQL'))
    return
  }
  callback()
}

const rules = {
  name: [{ required: true, message: '请输入数据集名称', trigger: 'blur' }],
  groupName: [{ required: true, message: '请选择或输入分组', trigger: 'change' }],
  datasourceName: [{ required: true, message: '请选择数据源', trigger: 'change' }],
  datasetType: [{ required: true, message: '请选择数据集类型', trigger: 'change' }],
  sqlText: [{ validator: validateSqlText, trigger: 'blur' }]
}

function isDirty() {
  return JSON.stringify(form) !== snapshot.value
}

function confirmDiscard() {
  return ElMessageBox.confirm('表单存在未保存修改，关闭后本次输入将丢失。', '放弃修改？', {
    type: 'warning',
    confirmButtonText: '放弃修改',
    cancelButtonText: '继续编辑'
  })
}

function handleBeforeClose(done) {
  if (!isDirty()) {
    done()
    return
  }
  confirmDiscard().then(() => done()).catch(() => {})
}

async function closeDialog() {
  if (isDirty()) {
    try {
      await confirmDiscard()
    } catch {
      return
    }
  }
  dialogVisible.value = false
}

function handleDialogClosed() {
  editingId.value = ''
  Object.assign(form, defaultForm())
  snapshot.value = ''
  formRef.value?.clearValidate()
}

function openCreate() {
  editingId.value = ''
  Object.assign(form, defaultForm())
  snapshot.value = JSON.stringify(form)
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row) {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name ?? '',
    groupName: row.groupName ?? '',
    datasourceName: row.datasourceName ?? '',
    datasetType: row.datasetType || (row.sqlText ? 'SQL' : 'TABLE'),
    sqlText: row.sqlText ?? ''
  })
  snapshot.value = JSON.stringify(form)
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

async function submitForm() {
  if (submitting.value) return
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  submitting.value = true
  try {
    const payload = {
      ...form,
      name: form.name.trim(),
      groupName: String(form.groupName).trim(),
      datasourceName: form.datasourceName,
      sqlText: sqlVisible.value ? form.sqlText.trim() : ''
    }
    const res = editingId.value
      ? await updateDataset(editingId.value, payload)
      : await createDataset(payload)
    snapshot.value = JSON.stringify(form)
    dialogVisible.value = false
    ElMessage.success(res?.message || (editingId.value ? '数据集已更新' : '数据集已创建'))
    await Promise.all([load(), loadGroups()])
  } catch {
    /* 请求层已提示，保留弹窗内容供修改后重试 */
  } finally {
    submitting.value = false
  }
}

async function handleDelete(row) {
  if (deletingId.value) return
  try {
    await ElMessageBox.confirm(
      '删除后「' + (row.name || '该数据集') + '」将被引用它的驾驶舱与接口停用，且不可恢复。',
      '删除数据集？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  deletingId.value = row.id
  try {
    const res = await deleteDataset(row.id)
    ElMessage.success(res?.message || '数据集已删除')
    await Promise.all([load(), loadGroups()])
  } catch {
    /* 请求层已提示 */
  } finally {
    deletingId.value = ''
  }
}

onMounted(() => {
  loadDatasourceOptions()
})
</script>

<style scoped>
/* Figma 64:2：卡片圆角 12；筛选卡边框 #cbd5e1、高 66（ADV-110 自校） */
.panel-card {
  border-radius: 12px;
}

.dw-page :deep(.filter-bar) {
  min-height: 66px;
  border-color: var(--border-strong);
  border-radius: 12px;
}

.dataset-layout {
  flex-direction: row;
  align-items: stretch;
  gap: 16px;
}

.dataset-panel {
  display: flex;
  flex-direction: column;
  width: 240px;
  flex: none;
  overflow: hidden;
}

.dataset-panel__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 16px 8px;
}

.dataset-panel__title {
  font-size: 15px;
  font-weight: 600;
  color: var(--ink-900);
}

.dataset-panel__body {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 4px 8px 16px;
  overflow-y: auto;
}

.group-item {
  width: 100%;
  padding: 8px 10px;
  border: none;
  border-radius: var(--radius-md);
  background: transparent;
  color: var(--ink-700);
  font-size: 13px;
  font-family: inherit;
  text-align: left;
  cursor: pointer;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.group-item:hover {
  background: var(--surface-sunken);
  color: var(--ink-900);
}

.group-item.is-active {
  background: var(--brand-50);
  color: var(--brand-600);
  font-weight: 600;
}

.group-empty {
  padding: 8px 10px;
  font-size: 12px;
  color: var(--ink-400);
}

.dataset-main {
  display: flex;
  flex-direction: column;
  gap: 16px;
  flex: 1;
  min-width: 0;
}

.table-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 16px 0;
  flex-wrap: wrap;
}

.table-body {
  padding: 12px 16px 16px;
}

/* Figma 64:2 表头：40 高 / #f5f7fa / 12px Medium #1f2937；单元格 px8 */
.data-table :deep(th.el-table__cell) {
  font-weight: 500;
  color: #1f2937;
}

.data-table :deep(.el-table__cell .cell) {
  padding: 0 8px;
}

.data-table :deep(.el-tag) {
  height: 20px;
  padding: 0 7px;
  border: 1px solid var(--border-default);
  border-radius: 4px;
  font-size: 12px;
  font-weight: 400;
  line-height: 12px;
  background: var(--success-soft);
  color: var(--success-strong);
}

.data-table :deep(.el-tag.el-tag--warning) {
  background: #fffbeb;
  color: #b45309;
}

.dw-page :deep(.el-pagination) {
  padding-top: 12px;
  min-height: 46px;
  align-items: center;
}

/* Figma 60:752「共 38 条」14px #475569 */
.dw-page :deep(.el-pagination__total) {
  color: #475569;
}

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
  gap: 2px;
  flex-wrap: nowrap;
}

.row-actions :deep(.el-button + .el-button) {
  margin-left: 6px;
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

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.preview {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.preview-meta {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 18px;
  padding: 14px 16px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-sunken);
}

.meta-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.meta-label {
  font-size: 12px;
  color: var(--ink-400);
}

.meta-value {
  font-size: 13px;
  color: var(--ink-700);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.preview-title {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-700);
}

.sql-block {
  margin: 0;
  padding: 16px;
  max-height: 260px;
  overflow: auto;
  border-radius: var(--radius-md);
  font-size: 12px;
  line-height: 1.7;
  color: #d7e3f4;
  background: linear-gradient(160deg, #0b1a2b, #102a45);
  border: 1px solid rgb(255 255 255 / 8%);
  white-space: pre-wrap;
  word-break: break-word;
}

.data-table :deep(.el-table__body tr) {
  animation: row-rise 0.38s cubic-bezier(0.22, 0.8, 0.3, 1) both;
}

@keyframes row-rise {
  from { opacity: 0; transform: translateY(6px); }
  to { opacity: 1; transform: translateY(0); }
}

:global(.dw-dataset-dialog) {
  max-height: 85vh;
}

:global(.dw-dataset-dialog .el-dialog__body) {
  max-height: calc(85vh - 152px);
  overflow-y: auto;
}

:global(.dw-dataset-dialog .el-dialog__footer) {
  border-top: 1px solid var(--border-default);
  padding: 14px 24px;
}

:global(.dw-dataset-dialog .el-select),
:global(.dw-dataset-dialog .el-radio-group) {
  width: 100%;
}

@media (width <= 1100px) {
  .dataset-layout {
    flex-direction: column;
  }

  .dataset-panel {
    width: 100%;
  }

  .dataset-panel__body {
    flex-direction: row;
    flex-wrap: wrap;
  }

  .group-item {
    width: auto;
  }
}

@media (width <= 900px) {
  .table-body {
    padding: 12px 12px 16px;
  }

  .table-toolbar {
    padding: 16px 12px 0;
  }

  /* 窄屏：固定右列随表横向滚动，避免 sticky 覆盖首列 */
  .data-table :deep(.el-table-fixed-column--right) {
    /* Element Plus 用 position: sticky !important 实现固定列，需同等优先级覆盖 */
    position: static !important;
  }

  .preview-meta {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
