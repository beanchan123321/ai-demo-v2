<!-- @AI-GEN:2026-11-24 [UPDATE] by [Codex] vue_developer - 物化表列表页：对齐 data-warehouse 后端真实契约（全量列表+前端筛选分页、tableName/sortOrder/refreshInterval/enabled）；Figma 62:2 骨架保留（ADV-124） -->
<template>
  <div class="page-shell dw-page dw-page--flush">
    <section class="panel-card table-card">
      <div class="table-toolbar">
        <el-button
          type="primary"
          @click="openCreate"
        >
          <el-icon>
            <Plus />
          </el-icon>
          <span>新增物化表</span>
        </el-button>
        <el-button
          :loading="refreshingAll"
          :disabled="refreshingAll || !list.length"
          @click="handleRefreshAll"
        >
          <el-icon v-if="!refreshingAll">
            <Refresh />
          </el-icon>
          <span>刷新全部</span>
        </el-button>
        <el-input
          v-model="keyword"
          class="toolbar-search"
          placeholder="搜索表名或说明"
          clearable
        />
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
          :data="pagedList"
          row-key="id"
          class="data-table"
          element-loading-text="加载中..."
        >
          <el-table-column
            label="序号"
            width="70"
            align="center"
          >
            <template #default="{ $index }">
              <span class="muted">{{ (query.pageNum - 1) * query.pageSize + $index + 1 }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="排序"
            width="90"
            align="center"
          >
            <template #default="{ row }">
              {{ row.sortOrder ?? '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="tableName"
            label="表名"
            min-width="304"
          >
            <template #default="{ row }">
              <span class="strong mono">{{ row.tableName || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="description"
            label="说明"
            min-width="252"
          >
            <template #default="{ row }">
              <span
                class="cell-ellipsis"
                :title="row.description"
              >{{ row.description || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="启用"
            width="80"
            align="center"
          >
            <template #default="{ row }">
              <el-switch
                :model-value="Number(row.enabled) === 1"
                :loading="acting === row.id"
                :disabled="acting !== '' && acting !== row.id"
                @change="handleToggle(row, $event)"
              />
            </template>
          </el-table-column>
          <el-table-column
            label="间隔(秒)"
            width="90"
            align="right"
          >
            <template #default="{ row }">
              {{ row.refreshInterval ?? '-' }}
            </template>
          </el-table-column>
          <el-table-column
            label="刷新 SQL"
            min-width="504"
          >
            <template #default="{ row }">
              <span
                class="mono cell-ellipsis"
                :title="row.refreshSql"
              >{{ row.refreshSql || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="200"
            fixed="right"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <el-button
                  link
                  type="primary"
                  :loading="refreshingId === row.id"
                  :disabled="refreshingId !== '' && refreshingId !== row.id"
                  @click="handleRefresh(row)"
                >
                  刷新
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
              :title="emptyTitle"
              :description="emptyDescription"
            >
              <el-button
                v-if="loadError"
                type="primary"
                plain
                @click="load"
              >
                重新加载
              </el-button>
              <el-button
                v-else-if="keyword"
                link
                type="primary"
                @click="keyword = ''"
              >
                清空搜索
              </el-button>
            </EmptyState>
          </template>
        </el-table>
        <el-pagination
          v-if="filteredTotal > 0"
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="filteredTotal"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleSizeChange"
        />
      </div>
    </section>

    <el-dialog
      v-model="dialogVisible"
      class="dw-materialized-dialog"
      :title="editingId ? '编辑物化表' : '新增物化表'"
      width="800px"
      top="4vh"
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
          label="表名"
          prop="tableName"
        >
          <el-input
            v-model="form.tableName"
            maxlength="100"
            show-word-limit
            placeholder="Doris 中的物化表名（字母/数字/下划线，非数字开头）"
          />
        </el-form-item>
        <el-form-item label="说明">
          <el-input
            v-model="form.description"
            maxlength="500"
            show-word-limit
            placeholder="物化表用途说明"
          />
        </el-form-item>
        <div class="num-row">
          <el-form-item
            class="num-row__item"
            label="排序"
            prop="sortOrder"
          >
            <el-input-number
              v-model="form.sortOrder"
              :min="0"
              :max="9999"
              :precision="0"
              controls-position="right"
              style="width: 160px"
            />
          </el-form-item>
          <el-form-item
            class="num-row__item"
            label="刷新间隔(秒)"
            prop="refreshInterval"
          >
            <el-input-number
              v-model="form.refreshInterval"
              :min="1"
              :max="604800"
              :precision="0"
              controls-position="right"
              style="width: 160px"
            />
          </el-form-item>
        </div>
        <el-form-item label="启用">
          <el-switch v-model="form.enabled" />
        </el-form-item>
        <el-form-item
          label="刷新 SQL"
          prop="refreshSql"
        >
          <el-input
            v-model="form.refreshSql"
            type="textarea"
            :rows="8"
            class="mono"
            placeholder="INSERT INTO table_name SELECT ...（TRUNCATE 后执行）"
          />
          <div class="sql-counter">
            {{ sqlBytes }} / 65535 字节（中文每字按 3 字节计，超出数据库 TEXT 上限将无法保存）
          </div>
          <div class="form-help">
            保存时会自动创建或同步 Doris 表结构；SQL 新增列会自动添加，移除的非 Key 列会自动删除；刷新时覆盖数据，请确保 SQL 至少返回一个字段，且输出列名唯一。
          </div>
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
            {{ editingId ? '保存' : '创建' }}
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import { EmptyState } from '@web/shared/src'
import {
  createMaterializedConfig,
  deleteMaterializedConfig,
  getMaterializedConfigList,
  refreshAllMaterialized,
  refreshMaterialized,
  updateMaterializedConfig
} from '../api/warehouse'

const list = ref([])
const loading = ref(false)
const loadError = ref(false)
const keyword = ref('')
const acting = ref('')
const refreshingAll = ref(false)
const refreshingId = ref('')
const deletingId = ref('')
const query = reactive({ pageNum: 1, pageSize: 10 })

let loadSeq = 0

function toNum(value, fallback = 0) {
  const parsed = Number(value)
  return Number.isFinite(parsed) ? parsed : fallback
}

function normalizeRow(row) {
  return {
    ...row,
    enabled: Number(row?.enabled) === 1 ? 1 : 0
  }
}

const sortedList = computed(() => [...list.value].sort((a, b) => toNum(a.sortOrder) - toNum(b.sortOrder)))

const filteredList = computed(() => {
  const text = keyword.value.trim().toLowerCase()
  if (!text) return sortedList.value
  return sortedList.value.filter((row) => {
    const haystack = `${row.tableName ?? ''} ${row.description ?? ''}`.toLowerCase()
    return haystack.includes(text)
  })
})

const filteredTotal = computed(() => filteredList.value.length)

const pagedList = computed(() => {
  const start = (query.pageNum - 1) * query.pageSize
  return filteredList.value.slice(start, start + query.pageSize)
})

const emptyTitle = computed(() => {
  if (loadError.value) return '物化表加载失败'
  return keyword.value.trim() ? '没有匹配的物化表' : '暂无物化表'
})

const emptyDescription = computed(() => {
  if (loadError.value) return '请检查网络或稍后重试。'
  return keyword.value.trim() ? '尝试更换关键词或清空搜索。' : '点击“新增物化表”配置第一张预计算表。'
})

watch(keyword, () => {
  query.pageNum = 1
})

watch(() => query.pageSize, () => {
  query.pageNum = 1
})

watch(filteredTotal, (count) => {
  const maxPage = Math.max(1, Math.ceil(count / query.pageSize))
  if (query.pageNum > maxPage) query.pageNum = maxPage
})

async function load() {
  const seq = ++loadSeq
  loading.value = true
  try {
    const res = await getMaterializedConfigList()
    if (seq !== loadSeq) return
    const data = res?.data ?? res
    const rows = Array.isArray(data) ? data : Array.isArray(data?.records) ? data.records : []
    list.value = rows.map(normalizeRow)
    loadError.value = false
  } catch {
    if (seq !== loadSeq) return
    loadError.value = true
    list.value = []
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

function handleSizeChange() {
  query.pageNum = 1
}

async function handleToggle(row, next) {
  if (acting.value) return
  const target = next ? 1 : 0
  const previous = Number(row.enabled) === 1 ? 1 : 0
  if (previous === target) return
  acting.value = row.id
  row.enabled = target
  try {
    await updateMaterializedConfig({ id: row.id, enabled: target })
    ElMessage.success(target === 1 ? '物化表已启用' : '物化表已停用')
  } catch {
    row.enabled = previous
    await load()
  } finally {
    acting.value = ''
  }
}

async function handleRefresh(row) {
  if (refreshingId.value) return
  try {
    await ElMessageBox.confirm(
      '将提交「' + (row.tableName || row.id) + '」的刷新任务，刷新在后台异步执行，提交成功不代表数据已刷新完成。',
      '刷新物化表？',
      { type: 'warning', confirmButtonText: '立即刷新', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  refreshingId.value = row.id
  try {
    await refreshMaterialized(row.tableName)
    ElMessage.success('刷新任务已提交')
  } catch {
    /* 请求层已提示，保持当前列表状态 */
  } finally {
    refreshingId.value = ''
  }
}

async function handleRefreshAll() {
  if (refreshingAll.value) return
  try {
    await ElMessageBox.confirm(
      '将一次性提交全部物化表的刷新任务，刷新在后台异步执行，提交成功不代表数据已刷新完成。',
      '刷新全部物化表？',
      { type: 'warning', confirmButtonText: '刷新全部', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  refreshingAll.value = true
  try {
    await refreshAllMaterialized()
    ElMessage.success('刷新任务已提交')
  } catch {
    /* 请求层已提示，保持当前列表状态 */
  } finally {
    refreshingAll.value = false
  }
}

const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref(null)
const editingId = ref('')
const snapshot = ref('')

function nextSortOrder() {
  const max = list.value.reduce((acc, row) => Math.max(acc, toNum(row.sortOrder)), 0)
  return max + 1
}

function defaultForm() {
  return {
    tableName: '',
    description: '',
    sortOrder: nextSortOrder(),
    enabled: true,
    refreshInterval: 300,
    refreshSql: ''
  }
}

const form = reactive(defaultForm())

const sqlBytes = computed(() => new TextEncoder().encode(form.refreshSql || '').length)

function validateTableName(rule, value, callback) {
  if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(String(value || '').trim())) {
    callback(new Error('表名仅支持字母、数字、下划线，且不能以数字开头'))
    return
  }
  callback()
}

function validateSql(rule, value, callback) {
  const text = String(value || '').trim()
  if (!text) {
    callback(new Error('请输入刷新 SQL'))
    return
  }
  if (new TextEncoder().encode(text).length > 65535) {
    callback(new Error('SQL 超出 65535 字节上限，请精简后保存'))
    return
  }
  callback()
}

function validateSortOrder(rule, value, callback) {
  const parsed = Number(value)
  if (!Number.isInteger(parsed)) {
    callback(new Error('排序需为整数'))
    return
  }
  callback()
}

function validateInterval(rule, value, callback) {
  const parsed = Number(value)
  if (!Number.isInteger(parsed) || parsed < 1 || parsed > 604800) {
    callback(new Error('刷新间隔需为 1-604800 秒的整数'))
    return
  }
  callback()
}

const rules = {
  tableName: [
    { required: true, message: '请输入表名', trigger: 'blur' },
    { validator: validateTableName, trigger: 'blur' }
  ],
  sortOrder: [
    { required: true, message: '请输入排序值', trigger: 'change' },
    { validator: validateSortOrder, trigger: 'change' }
  ],
  refreshInterval: [
    { required: true, message: '请输入刷新间隔', trigger: 'change' },
    { validator: validateInterval, trigger: 'change' }
  ],
  refreshSql: [{ validator: validateSql, trigger: 'blur' }]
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
    tableName: row.tableName ?? '',
    description: row.description ?? '',
    sortOrder: toNum(row.sortOrder, 1),
    enabled: Number(row.enabled) === 1,
    refreshInterval: toNum(row.refreshInterval, 300),
    refreshSql: row.refreshSql ?? ''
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
  const isEdit = !!editingId.value
  try {
    const payload = {
      tableName: form.tableName.trim(),
      description: form.description.trim(),
      sortOrder: Number(form.sortOrder),
      enabled: form.enabled ? 1 : 0,
      refreshInterval: Number(form.refreshInterval),
      refreshSql: form.refreshSql.trim()
    }
    const res = isEdit
      ? await updateMaterializedConfig({ id: editingId.value, ...payload })
      : await createMaterializedConfig(payload)
    snapshot.value = JSON.stringify(form)
    dialogVisible.value = false
    ElMessage.success(res?.message || (isEdit ? '物化表已更新' : '物化表已创建'))
    await load()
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
      '删除后「' + (row.tableName || '该物化表') + '」的配置与预计算结果将不再维护，且不可恢复。',
      '删除物化表？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  deletingId.value = row.id
  try {
    const res = await deleteMaterializedConfig(row.id)
    ElMessage.success(res?.message || '物化表已删除')
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    deletingId.value = ''
  }
}

onMounted(() => {
  load()
})
</script>

<style scoped>
/* Figma 62:2：卡片圆角 12（ADV-110 自校） */
.panel-card {
  border-radius: 12px;
}

.dw-page--flush {
  gap: 0;
}

.table-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 16px 0;
  flex-wrap: wrap;
}

.toolbar-search {
  width: 240px;
  margin-left: auto;
}

.table-body {
  padding: 12px 16px 16px;
}

/* Figma 62:2 表头：40 高 / #f5f7fa / 12px Medium #1f2937；单元格 px8 */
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

.dw-page :deep(.el-pagination) {
  padding-top: 12px;
  min-height: 46px;
  align-items: center;
}

/* Figma 60:752「共 38 条」14px #475569 */
.dw-page :deep(.el-pagination__total) {
  color: #475569;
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

.num-row {
  display: flex;
  gap: 24px;
}

.num-row__item {
  width: 240px;
}

.sql-counter {
  width: 100%;
  margin-top: 4px;
  font-size: 12px;
  color: var(--ink-400);
}

.form-help {
  width: 100%;
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--ink-500);
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.data-table :deep(.el-table__body tr) {
  animation: row-rise 0.38s cubic-bezier(0.22, 0.8, 0.3, 1) both;
}

@keyframes row-rise {
  from { opacity: 0; transform: translateY(6px); }
  to { opacity: 1; transform: translateY(0); }
}

:global(.dw-materialized-dialog) {
  max-height: 90vh;
}

:global(.dw-materialized-dialog .el-dialog__body) {
  max-height: calc(90vh - 152px);
  overflow-y: auto;
}

:global(.dw-materialized-dialog .el-dialog__footer) {
  border-top: 1px solid var(--border-default);
  padding: 14px 24px;
}

@media (width <= 900px) {
  .table-body {
    padding: 12px 12px 16px;
  }

  .table-toolbar {
    padding: 16px 12px 0;
  }

  .toolbar-search {
    width: 100%;
    margin-left: 0;
  }

  /* 窄屏：固定右列随表横向滚动，避免 sticky 覆盖首列 */
  .data-table :deep(.el-table-fixed-column--right) {
    /* Element Plus 用 position: sticky !important 实现固定列，需同等优先级覆盖 */
    position: static !important;
  }

  .num-row {
    flex-direction: column;
    gap: 0;
  }
}
</style>
