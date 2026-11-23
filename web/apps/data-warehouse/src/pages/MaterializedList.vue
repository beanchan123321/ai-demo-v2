<!-- @AI-GEN:2026-11-23 [UPDATE] by [Codex] vue_developer - 物化表列表页：Figma 62:2 无筛选骨架，工具栏+表格+启用开关+新增弹窗 79:443（ADV-110） -->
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
            label="序号"
            width="70"
            align="center"
          >
            <template #default="{ $index }">
              <span class="muted">{{ (query.pageNum - 1) * query.pageSize + $index + 1 }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="刷新顺序"
            width="90"
            align="center"
          >
            <template #default="{ row }">
              {{ row.refreshOrder ?? '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="name"
            label="表名"
            min-width="304"
          >
            <template #default="{ row }">
              <span class="strong mono">{{ row.name || '-' }}</span>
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
                :model-value="row.enabled ?? true"
                :loading="acting === row.id + ':toggle'"
                :disabled="acting !== '' && acting !== row.id + ':toggle'"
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
              {{ row.intervalSeconds ?? '-' }}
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
              :title="loadError ? '物化表加载失败' : '暂无物化表'"
              :description="loadError ? '请检查网络或稍后重试。' : '点击“新增物化表”配置第一张预计算表。'"
            >
              <el-button
                v-if="loadError"
                type="primary"
                plain
                @click="handleReload"
              >
                重新加载
              </el-button>
            </EmptyState>
          </template>
        </el-table>
        <el-pagination
          v-if="total > query.pageSize"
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
          prop="name"
        >
          <el-input
            v-model="form.name"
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
            label="刷新顺序"
          >
            <el-input-number
              v-model="form.refreshOrder"
              :min="1"
              :max="9999"
              :precision="0"
              controls-position="right"
              style="width: 160px"
            />
          </el-form-item>
          <el-form-item
            class="num-row__item"
            label="刷新间隔(秒)"
            prop="intervalSeconds"
          >
            <el-input-number
              v-model="form.intervalSeconds"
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
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import { EmptyState, useTablePage } from '@web/shared/src'
import {
  createMaterialized,
  getMaterializedPage,
  refreshMaterialized,
  updateMaterialized
} from '../api/warehouse'

const loadError = ref(false)
const acting = ref('')
const refreshingAll = ref(false)
const refreshingId = ref('')
const deletingId = ref('')

async function loader(params) {
  try {
    const res = await getMaterializedPage(params)
    loadError.value = false
    return res
  } catch {
    loadError.value = true
    return { data: { records: [], total: 0 } }
  }
}

const { loading, list, total, query, load } = useTablePage(loader, {})

function handleReload() {
  load()
}

function handlePageChange() {
  load()
}

function handleSizeChange() {
  load(true)
}

async function handleToggle(row, next) {
  if (acting.value) return
  acting.value = row.id + ':toggle'
  try {
    await updateMaterialized(row.id, { enabled: next })
    row.enabled = next
    ElMessage.info(next ? '物化表已启用，调度刷新中' : '物化表已停用')
    await load()
  } catch {
    /* 请求层已提示，开关保持当前状态 */
  } finally {
    acting.value = ''
  }
}

async function handleRefresh(row) {
  if (refreshingId.value) return
  try {
    await ElMessageBox.confirm(
      '刷新将重新计算「' + (row.name || row.id) + '」并写入物化结果，期间可能占用较多计算资源，耗时可能较长。',
      '立即刷新物化表？',
      { type: 'warning', confirmButtonText: '立即刷新', cancelButtonText: '取消' }
    )
  } catch {
    return
  }

  refreshingId.value = row.id
  const beforeRefreshTime = row.lastRefreshTime
  try {
    await refreshMaterialized(row.id)
    await load()
    const current = list.value.find((item) => item.id === row.id)
    if (current && current.lastRefreshTime !== beforeRefreshTime) {
      ElMessage.success('刷新完成')
    } else {
      ElMessage.info('刷新指令已提交，结果刷新中')
    }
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
      '将按顺序刷新当前页 ' + list.value.length + ' 张物化表，期间会占用计算资源且耗时可能较长。是否继续？',
      '刷新全部物化表？',
      { type: 'warning', confirmButtonText: '刷新全部', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  refreshingAll.value = true
  let submitted = 0
  try {
    for (const row of list.value) {
      await refreshMaterialized(row.id)
      submitted += 1
    }
    ElMessage.info(submitted + ' 个刷新指令已提交，结果刷新中')
    await load()
  } catch {
    /* 请求层已提示，已提交部分保持指令生效 */
  } finally {
    refreshingAll.value = false
  }
}

const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref(null)
const editingId = ref('')
const snapshot = ref('')

function defaultForm() {
  return {
    name: '',
    description: '',
    refreshOrder: 99,
    intervalSeconds: 300,
    enabled: true,
    refreshSql: ''
  }
}

const form = reactive(defaultForm())

const sqlBytes = computed(() => new TextEncoder().encode(form.refreshSql || '').length)

function validateName(rule, value, callback) {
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

function validateInterval(rule, value, callback) {
  const value2 = Number(value)
  if (!Number.isInteger(value2) || value2 < 1 || value2 > 604800) {
    callback(new Error('刷新间隔需为 1-604800 秒的整数'))
    return
  }
  callback()
}

const rules = {
  name: [
    { required: true, message: '请输入表名', trigger: 'blur' },
    { validator: validateName, trigger: 'blur' }
  ],
  intervalSeconds: [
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
    name: row.name ?? '',
    description: row.description ?? '',
    refreshOrder: Number(row.refreshOrder) || 99,
    intervalSeconds: Number(row.intervalSeconds) || 300,
    enabled: row.enabled ?? true,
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
  try {
    const payload = {
      ...form,
      name: form.name.trim(),
      description: form.description.trim(),
      refreshOrder: Number(form.refreshOrder),
      intervalSeconds: Number(form.intervalSeconds),
      refreshSql: form.refreshSql.trim()
    }
    const res = editingId.value
      ? await updateMaterialized(editingId.value, payload)
      : await createMaterialized(payload)
    snapshot.value = JSON.stringify(form)
    dialogVisible.value = false
    ElMessage.success(res?.message || (editingId.value ? '物化表已更新' : '物化表已创建'))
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
      '删除后「' + (row.name || '该物化表') + '」的预计算结果将不再更新，且不可恢复。',
      '删除物化表？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  deletingId.value = row.id
  try {
    const res = await updateMaterialized(row.id, { deleted: true })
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
