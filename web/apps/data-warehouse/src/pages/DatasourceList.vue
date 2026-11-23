<!-- @AI-GEN:2026-11-23 [UPDATE] by [Codex] vue_developer - 数据源列表页：Figma 63:2 骨架（无统计卡/AI栏），筛选+工具栏+表格+新增/编辑弹窗 80:814（ADV-110） -->
<template>
  <div class="page-shell dw-page">
    <FilterBar
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
    >
      <el-form-item label="数据源类型">
        <el-select
          v-model="query.type"
          placeholder="全部类型"
          clearable
          style="width: 140px"
        >
          <el-option
            v-for="item in typeOptions"
            :key="item"
            :label="item"
            :value="item"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="关键词">
        <el-input
          v-model="query.keyword"
          placeholder="搜索名称或描述"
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
          <span>新增数据源</span>
        </el-button>
        <el-button @click="handleExcelImport">
          <el-icon>
            <Upload />
          </el-icon>
          <span>Excel 导入</span>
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
            min-width="220"
          >
            <template #default="{ row }">
              <div class="name-cell">
                <el-icon class="name-icon">
                  <Connection />
                </el-icon>
                <span class="strong">{{ row.name || '-' }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            prop="type"
            label="类型"
            width="100"
          >
            <template #default="{ row }">
              <el-tag
                effect="plain"
                size="small"
              >
                {{ row.type || '-' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            prop="description"
            label="描述"
            min-width="550"
          >
            <template #default="{ row }">
              <span
                class="cell-ellipsis"
                :title="row.description"
              >{{ row.description || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="状态"
            width="100"
          >
            <template #default="{ row }">
              <StatusTag
                :value="row.status"
                :map="statusMap"
              />
            </template>
          </el-table-column>
          <el-table-column
            prop="createTime"
            label="创建时间"
            width="170"
            sortable
          >
            <template #default="{ row }">
              <span class="muted">{{ formatDateTime(row.createTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="450"
            fixed="right"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <el-button
                  link
                  type="primary"
                  @click="openEdit(row)"
                >
                  编辑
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
                  @click="handleUnsupported('复制数据源', '后端复制接口')"
                >
                  复制
                </el-button>
                <el-button
                  link
                  type="primary"
                  :loading="testingId === row.id"
                  :disabled="testingId !== '' && testingId !== row.id"
                  @click="handleTest(row)"
                >
                  测试
                </el-button>
                <el-button
                  link
                  type="primary"
                  @click="handleUnsupported('数据表浏览', '元数据接口')"
                >
                  数据表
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
              :title="loadError ? '数据源加载失败' : '暂无数据源'"
              :description="loadError ? '请检查网络或稍后重试，已保留当前筛选条件。' : '点击“新增数据源”接入第一个业务连接。'"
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

    <el-dialog
      v-model="dialogVisible"
      class="dw-datasource-dialog"
      :title="editingId ? '编辑数据源' : '新增数据源'"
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
          label="数据源名称"
          prop="name"
        >
          <el-input
            v-model="form.name"
            maxlength="100"
            show-word-limit
            placeholder="请输入数据源名称"
          />
        </el-form-item>
        <el-form-item label="描述">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="4"
            maxlength="1000"
            show-word-limit
            placeholder="可选，描述该数据源用途（不超过1000字）"
          />
        </el-form-item>
        <el-form-item
          label="数据源类型"
          prop="type"
        >
          <el-radio-group v-model="form.type">
            <el-radio-button
              v-for="item in dialogTypeOptions"
              :key="item.value"
              :value="item.value"
            >
              <el-icon class="type-icon">
                <component :is="item.icon" />
              </el-icon>
              <span>{{ item.value }}</span>
            </el-radio-button>
          </el-radio-group>
        </el-form-item>
        <div class="form-divider">
          <span>{{ form.type }} 连接配置</span>
        </div>
        <el-form-item label="连接方式">
          <el-radio-group v-model="form.connectionType">
            <el-radio-button value="host">
              主机名
            </el-radio-button>
            <el-radio-button value="jdbc">
              JDBC 连接
            </el-radio-button>
          </el-radio-group>
        </el-form-item>
        <div
          v-if="form.connectionType === 'host'"
          class="conn-row"
        >
          <el-form-item
            class="conn-row__main"
            label="主机地址"
            prop="host"
          >
            <el-input
              v-model="form.host"
              placeholder="如 192.168.1.100 或 db.example.com"
            />
          </el-form-item>
          <el-form-item
            class="conn-row__port"
            label="端口"
            prop="port"
          >
            <el-input-number
              v-model="form.port"
              :min="1"
              :max="65535"
              :precision="0"
              controls-position="right"
              style="width: 180px"
            />
          </el-form-item>
        </div>
        <el-form-item
          v-else
          label="JDBC URL"
          prop="jdbcUrl"
        >
          <el-input
            v-model="form.jdbcUrl"
            placeholder="jdbc:mysql://host:3306/db?useSSL=false"
          />
        </el-form-item>
        <el-form-item
          label="数据库名"
          prop="database"
        >
          <el-input
            v-model="form.database"
            placeholder="要连接的数据库名称"
          />
        </el-form-item>
        <div class="conn-row">
          <el-form-item
            class="conn-row__main"
            label="用户名"
            prop="username"
          >
            <el-input
              v-model="form.username"
              placeholder="数据库用户名"
              autocomplete="off"
            />
          </el-form-item>
          <el-form-item
            class="conn-row__main"
            label="密码"
            prop="password"
          >
            <el-input
              v-model="form.password"
              type="password"
              show-password
              autocomplete="new-password"
              placeholder="不修改请保持 ******"
            />
          </el-form-item>
        </div>
        <el-collapse class="advanced-collapse">
          <el-collapse-item
            title="高级配置"
            name="advanced"
          >
            <div class="conn-row">
              <el-form-item
                class="conn-row__main"
                label="字符集"
              >
                <el-select v-model="form.charset">
                  <el-option
                    label="utf8mb4"
                    value="utf8mb4"
                  />
                  <el-option
                    label="utf8"
                    value="utf8"
                  />
                </el-select>
              </el-form-item>
              <el-form-item
                class="conn-row__main"
                label="连接超时(秒)"
              >
                <el-input-number
                  v-model="form.connectTimeout"
                  :min="1"
                  :max="600"
                  controls-position="right"
                  style="width: 180px"
                />
              </el-form-item>
            </div>
          </el-collapse-item>
        </el-collapse>
      </el-form>
      <template #footer>
        <div class="dialog-footer dialog-footer--split">
          <el-button
            :loading="testingDraft"
            @click="handleTestFromDialog"
          >
            测试连接
          </el-button>
          <div class="dialog-footer__main">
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
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Coin, Connection, Cpu, Histogram, Link, Plus, Upload } from '@element-plus/icons-vue'
import { EmptyState, FilterBar, StatusTag, formatDateTime, useTablePage } from '@web/shared/src'
import {
  createDatasource,
  deleteDatasource,
  getDatasourcePage,
  testDatasource,
  updateDatasource
} from '../api/warehouse'

const typeOptions = ['MySQL', 'PostgreSQL', 'OpenGauss', 'Doris', 'API', 'Elasticsearch', 'Redis', 'Milvus']
const dialogTypeOptions = [
  { value: 'MySQL', icon: Coin },
  { value: 'PostgreSQL', icon: Connection },
  { value: 'OpenGauss', icon: Cpu },
  { value: 'Doris', icon: Histogram },
  { value: 'API', icon: Link }
]
const statusMap = {
  1: { label: '正常', tone: 'success' },
  0: { label: '离线', tone: 'neutral' }
}

const loadError = ref(false)

async function loader(params) {
  try {
    const res = await getDatasourcePage(params)
    loadError.value = false
    return res
  } catch {
    loadError.value = true
    return { data: { records: [], total: 0 } }
  }
}

const { loading, list, total, query, load, reset } = useTablePage(loader, { keyword: '', type: '' })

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

function handleExcelImport() {
  ElMessage.info('Excel 导入依赖文件上传接口，当前环境未接入')
}

function handleUnsupported(action, dependency) {
  ElMessage.info(`${action}依赖${dependency}，当前环境未接入`)
}

const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref(null)
const editingId = ref('')
const snapshot = ref('')
const testingId = ref('')
const testingDraft = ref(false)
const deletingId = ref('')

function defaultForm() {
  return {
    name: '',
    description: '',
    type: 'MySQL',
    connectionType: 'host',
    host: '',
    port: 3306,
    jdbcUrl: '',
    database: '',
    username: '',
    password: '',
    charset: 'utf8mb4',
    connectTimeout: 30
  }
}

const form = reactive(defaultForm())

function validatePort(rule, value, callback) {
  const port = Number(value)
  if (!Number.isInteger(port) || port < 1 || port > 65535) {
    callback(new Error('端口需为 1-65535 的整数'))
    return
  }
  callback()
}

function validateHost(rule, value, callback) {
  if (form.connectionType !== 'host') {
    callback()
    return
  }
  const host = String(value || '').trim()
  if (!/^(?=.{1,253}$)[a-zA-Z0-9](?:[a-zA-Z0-9.-]*[a-zA-Z0-9])?$/.test(host)) {
    callback(new Error('请输入 IP 或域名，不能包含协议与路径'))
    return
  }
  callback()
}

function validateJdbcUrl(rule, value, callback) {
  if (form.connectionType !== 'jdbc') {
    callback()
    return
  }
  if (!/^jdbc:[A-Za-z][\w-]*:\/\//.test(String(value || '').trim())) {
    callback(new Error('请输入合法 JDBC URL，如 jdbc:mysql://host:3306/db'))
    return
  }
  callback()
}

function validateDatabase(rule, value, callback) {
  if (!/^[a-zA-Z0-9_$.*-]{1,64}$/.test(String(value || '').trim())) {
    callback(new Error('库名仅支持字母、数字、_ $ . * -'))
    return
  }
  callback()
}

function validateUsername(rule, value, callback) {
  if (!/^[a-zA-Z0-9_$.-]{1,64}$/.test(String(value || '').trim())) {
    callback(new Error('账号仅支持字母、数字、_ $ . -'))
    return
  }
  callback()
}

function validatePassword(rule, value, callback) {
  if (!editingId.value && !value) {
    callback(new Error('请输入连接密码'))
    return
  }
  callback()
}

const rules = {
  name: [{ required: true, message: '请输入数据源名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择数据源类型', trigger: 'change' }],
  host: [
    { required: true, message: '请输入主机地址', trigger: 'blur' },
    { validator: validateHost, trigger: 'blur' }
  ],
  jdbcUrl: [{ validator: validateJdbcUrl, trigger: 'blur' }],
  port: [
    { required: true, message: '请输入端口', trigger: 'change' },
    { validator: validatePort, trigger: 'change' }
  ],
  database: [
    { required: true, message: '请输入数据库名', trigger: 'blur' },
    { validator: validateDatabase, trigger: 'blur' }
  ],
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { validator: validateUsername, trigger: 'blur' }
  ],
  password: [{ validator: validatePassword, trigger: 'blur' }]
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
    type: row.type || 'MySQL',
    connectionType: row.jdbcUrl ? 'jdbc' : 'host',
    host: row.host ?? '',
    port: Number(row.port) || 3306,
    jdbcUrl: row.jdbcUrl ?? '',
    database: row.database ?? '',
    username: row.username ?? '',
    password: '',
    charset: row.charset || 'utf8mb4',
    connectTimeout: Number(row.connectTimeout) || 30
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
      host: form.host.trim(),
      jdbcUrl: form.jdbcUrl.trim(),
      database: form.database.trim(),
      username: form.username.trim(),
      port: Number(form.port),
      connectTimeout: Number(form.connectTimeout)
    }
    if (!payload.password) delete payload.password
    const res = editingId.value
      ? await updateDatasource(editingId.value, payload)
      : await createDatasource(payload)
    snapshot.value = JSON.stringify(form)
    dialogVisible.value = false
    ElMessage.success(res?.message || (editingId.value ? '数据源已更新' : '数据源已创建'))
    await load()
  } catch {
    /* 请求层已提示，保留弹窗内容供修改后重试 */
  } finally {
    submitting.value = false
  }
}

async function handleTest(row) {
  if (testingId.value) return
  testingId.value = row.id
  try {
    const res = await testDatasource(row.id)
    ElMessage.success(res?.message || '连接测试成功')
  } catch {
    ElMessage.warning('已发起测试，状态刷新中')
  } finally {
    testingId.value = ''
    await load()
  }
}

async function handleTestFromDialog() {
  if (!editingId.value) {
    ElMessage.info('请先保存数据源后再测试连接')
    return
  }
  if (testingDraft.value) return
  testingDraft.value = true
  try {
    const res = await testDatasource(editingId.value)
    ElMessage.success(res?.message || '连接测试成功')
  } catch {
    ElMessage.warning('已发起测试，状态刷新中')
  } finally {
    testingDraft.value = false
    await load()
  }
}

async function handleDelete(row) {
  if (deletingId.value) return
  try {
    await ElMessageBox.confirm(
      `删除后「${row.name || '该数据源'}」的关联数据集与同步任务可能失效，且不可恢复。`,
      '删除数据源？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  deletingId.value = row.id
  try {
    const res = await deleteDatasource(row.id)
    ElMessage.success(res?.message || '数据源已删除')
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
.dw-page {
  gap: 16px;
}

/* Figma 63:2：卡片圆角 12；筛选卡边框 #cbd5e1、高 66（ADV-110 自校） */
.panel-card {
  border-radius: 12px;
}

.dw-page :deep(.filter-bar) {
  min-height: 66px;
  border-color: var(--border-strong);
  border-radius: 12px;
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

/* Figma 63:2 表头：40 高 / #f5f7fa / 12px Medium #1f2937；单元格 px8 */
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

.data-table :deep(.status-tag) {
  height: 20px;
  gap: 0;
  padding: 0 7px;
  border: 1px solid var(--border-default);
  border-radius: 4px;
  font-size: 12px;
  font-weight: 400;
  line-height: 12px;
}

.data-table :deep(.status-tag .dot) {
  display: none;
}

.data-table :deep(.status-tag.tone-neutral) {
  background: #f1f5f9;
  color: #64748b;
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

.name-cell {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.name-icon {
  color: var(--brand-500);
  flex: none;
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

.type-icon {
  margin-right: 4px;
  vertical-align: -2px;
}

.form-divider {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 4px 0 18px;
  color: var(--ink-700);
  font-size: 13px;
  font-weight: 600;
}

.form-divider::before,
.form-divider::after {
  content: '';
  flex: 1;
  height: 1px;
  background: var(--border-default);
}

.conn-row {
  display: flex;
  gap: 16px;
  width: 100%;
}

.conn-row__main {
  flex: 1;
  min-width: 0;
}

.conn-row__port {
  flex: none;
}

.advanced-collapse {
  margin-bottom: 4px;
  border-top: 1px solid var(--border-default);
  border-bottom: 1px solid var(--border-default);
}

.advanced-collapse :deep(.el-collapse-item__header) {
  font-size: 13px;
  color: var(--ink-700);
}

.advanced-collapse :deep(.el-collapse-item__content) {
  padding-bottom: 16px;
}

.dialog-footer {
  display: flex;
  align-items: center;
  gap: 8px;
}

.dialog-footer--split {
  justify-content: space-between;
}

.dialog-footer__main {
  display: flex;
  gap: 8px;
}

.data-table :deep(.el-table__body tr) {
  animation: row-rise 0.38s cubic-bezier(0.22, 0.8, 0.3, 1) both;
}

@keyframes row-rise {
  from { opacity: 0; transform: translateY(6px); }
  to { opacity: 1; transform: translateY(0); }
}

:global(.dw-datasource-dialog) {
  max-height: 90vh;
}

:global(.dw-datasource-dialog .el-dialog__body) {
  max-height: calc(90vh - 152px);
  overflow-y: auto;
}

:global(.dw-datasource-dialog .el-dialog__footer) {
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

  .conn-row {
    flex-direction: column;
    gap: 0;
  }
}
</style>
