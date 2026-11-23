<!-- @AI-GEN:2026-11-23 [R2] by [Codex] vue_developer - 角色管理：按 Figma 48:2 重建（AI 栏 + 提示行 + 筛选 + 工具条 + 表格 + 6 项操作） -->
<template>
  <div class="page-shell role-page">
    <PageHeader
      title="角色管理"
      subtitle="清晰定义角色职责与访问边界"
      :breadcrumb="['系统管理', '角色管理']"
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

    <AiAskBar placeholder="例如：梳理角色的权限分配关系" />

    <p class="scroll-hint">
      表格支持横向滚动，查看完整字段与操作
    </p>

    <FilterBar
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
    >
      <el-form-item label="角色名称">
        <el-input
          v-model="query.keyword"
          placeholder="请输入角色名称"
          clearable
          aria-label="角色名称筛选"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="所属单位">
        <el-tree-select
          v-model="query.deptId"
          :data="deptTree"
          :props="deptTreeProps"
          placeholder="请选择单位"
          clearable
          check-strictly
          aria-label="所属单位筛选"
        />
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
          v-if="canAdd"
          type="primary"
          :icon="Plus"
          class="tb-btn"
          @click="openCreate"
        >
          新增角色
        </el-button>
      </div>

      <div
        v-if="loading && !list.length"
        class="skeleton-list"
        aria-busy="true"
        aria-label="角色列表加载中"
      >
        <div
          v-for="i in 6"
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
            prop="roleName"
            label="角色名称"
            width="166"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span class="role-name">{{ row.roleName || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="roleCode"
            label="角色编码"
            width="165"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span class="mono">{{ row.roleCode || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="deptId"
            label="所属单位"
            width="165"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ deptName(row.deptId) }}
            </template>
          </el-table-column>
          <el-table-column
            prop="description"
            label="描述"
            width="220"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ row.description || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="sortOrder"
            label="排序"
            width="80"
            align="center"
          >
            <template #default="{ row }">
              {{ row.sortOrder ?? 0 }}
            </template>
          </el-table-column>
          <el-table-column
            prop="status"
            label="状态"
            width="80"
            align="center"
          >
            <template #default="{ row }">
              <button
                type="button"
                class="status-toggle"
                :disabled="isBusy(row.id) || !canEdit"
                :title="canEdit ? '点击切换状态' : '无操作权限'"
                @click="toggleStatus(row)"
              >
                <StatusTag
                  :value="row.status"
                  :map="statusMap"
                />
              </button>
            </template>
          </el-table-column>
          <el-table-column
            prop="createTime"
            label="创建时间"
            width="234"
            align="center"
          >
            <template #default="{ row }">
              {{ formatDateTime(row.createTime) }}
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="480"
            fixed="right"
            align="center"
          >
            <template #default="{ row }">
              <div class="op-cell">
                <el-button
                  link
                  @click="openDetail(row)"
                >
                  详情
                </el-button>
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
                  v-if="canDelete"
                  link
                  class="op-danger"
                  :disabled="isBusy(row.id)"
                  @click="removeRole(row)"
                >
                  删除
                </el-button>
                <el-tooltip
                  content="接口待接入"
                  placement="top"
                >
                  <span class="op-disabled">
                    <el-button
                      link
                      disabled
                    >
                      分配菜单
                    </el-button>
                  </span>
                </el-tooltip>
                <el-tooltip
                  content="接口待接入"
                  placement="top"
                >
                  <span class="op-disabled">
                    <el-button
                      link
                      disabled
                    >
                      分配权限
                    </el-button>
                  </span>
                </el-tooltip>
                <el-tooltip
                  content="接口待接入"
                  placement="top"
                >
                  <span class="op-disabled">
                    <el-button
                      link
                      disabled
                    >
                      分配用户
                    </el-button>
                  </span>
                </el-tooltip>
              </div>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              title="暂无角色"
              description="调整筛选条件，或先创建一个角色。"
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

    <!-- 新增 / 编辑角色 -->
    <el-dialog
      v-model="formVisible"
      :title="isEdit ? '编辑角色' : '新增角色'"
      width="560px"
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
          label-width="88px"
          @submit.prevent
        >
          <el-form-item
            label="角色名称"
            prop="roleName"
          >
            <el-input
              v-model="form.roleName"
              maxlength="32"
              placeholder="如：数据审计员（≤32 字）"
            />
          </el-form-item>
          <el-form-item
            label="角色编码"
            prop="roleCode"
          >
            <el-input
              v-model="form.roleCode"
              maxlength="32"
              placeholder="大写字母/数字/下划线，如 DATA_AUDITOR"
            />
          </el-form-item>
          <el-form-item label="所属单位">
            <el-tree-select
              v-model="form.deptId"
              :data="deptTree"
              :props="deptTreeProps"
              placeholder="请选择所属单位"
              clearable
              check-strictly
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item
            label="描述"
            prop="description"
          >
            <el-input
              v-model="form.description"
              type="textarea"
              :rows="4"
              maxlength="500"
              show-word-limit
              placeholder="描述该角色的职责与授权范围（≤500 字）"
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
          </el-form-item>
          <el-form-item
            label="状态"
            prop="status"
          >
            <el-radio-group v-model="form.status">
              <el-radio :value="1">
                正常
              </el-radio>
              <el-radio :value="0">
                禁用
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

    <!-- 角色详情（只读） -->
    <el-dialog
      v-model="detailVisible"
      title="角色详情"
      width="560px"
      top="8vh"
    >
      <el-descriptions
        v-if="detail"
        :column="2"
        border
      >
        <el-descriptions-item label="角色名称">
          {{ detail.roleName || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="角色编码">
          {{ detail.roleCode || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="所属单位">
          {{ deptName(detail.deptId) }}
        </el-descriptions-item>
        <el-descriptions-item label="排序">
          {{ detail.sortOrder ?? 0 }}
        </el-descriptions-item>
        <el-descriptions-item label="状态">
          <StatusTag
            :value="detail.status"
            :map="statusMap"
          />
        </el-descriptions-item>
        <el-descriptions-item label="关联用户">
          {{ detail.userCount ?? 0 }} 人
        </el-descriptions-item>
        <el-descriptions-item
          label="描述"
          :span="2"
        >
          {{ detail.description || '-' }}
        </el-descriptions-item>
        <el-descriptions-item
          label="创建时间"
          :span="2"
        >
          {{ formatDateTime(detail.createTime) }}
        </el-descriptions-item>
      </el-descriptions>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { MagicStick, Plus } from '@element-plus/icons-vue'
import { AiAskBar, EmptyState, FilterBar, PageHeader, StatusTag, formatDateTime, hasPermission, useTablePage } from '@web/shared/src'
import { deleteRole, getDeptTree, getRolePage, saveRole, updateRole } from '../api/admin'

const deptTreeProps = { label: 'deptName', value: 'id', children: 'children' }
const statusMap = {
  1: { label: '正常', tone: 'success' },
  0: { label: '禁用', tone: 'neutral' }
}

const canAdd = computed(() => hasPermission('role:add') || hasPermission('role:edit'))
const canEdit = computed(() => hasPermission('role:edit'))
const canDelete = computed(() => hasPermission('role:delete'))

const loadError = ref('')
const deptTree = ref([])

let seq = 0
const STALE = Symbol('stale')

async function loadRoles(params) {
  const current = ++seq
  const res = await getRolePage(params)
  if (current !== seq) throw STALE
  return res
}

const { loading, list, total, query, load } = useTablePage(
  loadRoles,
  { keyword: '', deptId: '' },
  { immediate: false }
)

async function refresh(resetPage = false) {
  loadError.value = ''
  try {
    await load(resetPage)
  } catch (error) {
    if (error !== STALE) loadError.value = error?.message || '角色列表加载失败，请重试'
  }
}

function handleSearch() {
  refresh(true)
}

function handleReset() {
  query.keyword = ''
  query.deptId = ''
  refresh(true)
}

async function loadDeptOptions() {
  try {
    const res = await getDeptTree()
    deptTree.value = res?.data || []
  } catch {
    deptTree.value = []
  }
}

function deptName(id) {
  if (!id) return '-'
  let found = ''
  const walk = (nodes) => {
    nodes.forEach((node) => {
      if (String(node.id) === String(id)) found = node.deptName
      if (node.children?.length) walk(node.children)
    })
  }
  walk(deptTree.value)
  return found || '-'
}

function focusAi() {
  document.querySelector('.ai-ask input')?.focus()
}

onMounted(() => {
  refresh()
  loadDeptOptions()
})

const busy = reactive({ id: '', action: '' })
function isBusy(id) {
  return Boolean(busy.id) && busy.id === id
}

async function toggleStatus(row) {
  const next = Number(row.status) === 1 ? 0 : 1
  const label = next === 1 ? '启用' : '停用'
  const tip = next === 0 ? '停用后，绑定该角色的用户将立即失去对应权限。' : '启用后，绑定该角色的用户恢复对应权限。'
  const ok = await ElMessageBox.confirm('确认' + label + '角色「' + row.roleName + '」？' + tip, label + '确认', {
    type: next === 0 ? 'warning' : 'info',
    confirmButtonText: '确认' + label,
    cancelButtonText: '取消'
  }).then(() => true).catch(() => false)
  if (!ok) return
  busy.id = row.id
  busy.action = 'status'
  try {
    await updateRole(row.id, {
      roleName: row.roleName,
      roleCode: row.roleCode,
      deptId: row.deptId || '',
      description: row.description || '',
      sortOrder: row.sortOrder ?? 0,
      status: next
    })
    ElMessage.success('角色已' + label)
    await refresh()
  } finally {
    busy.id = ''
    busy.action = ''
  }
}

async function removeRole(row) {
  const ok = await ElMessageBox.confirm(
    '删除角色「' + row.roleName + '」后，已绑定该角色的 ' + (row.userCount ?? 0) + ' 个用户将失去对应权限，操作不可撤销。',
    '删除角色',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
  ).then(() => true).catch(() => false)
  if (!ok) return
  busy.id = row.id
  busy.action = 'delete'
  try {
    await deleteRole(row.id)
    ElMessage.success('角色已删除')
    await refresh()
  } finally {
    busy.id = ''
    busy.action = ''
  }
}

const formVisible = ref(false)
const isEdit = ref(false)
const submitting = ref(false)
const formRef = ref(null)
const form = reactive(emptyForm())
let formSnapshot = ''

function emptyForm() {
  return { id: '', roleName: '', roleCode: '', deptId: '', description: '', sortOrder: 0, status: 1 }
}

const formRules = {
  roleName: [
    { required: true, message: '请输入角色名称', trigger: 'blur' },
    { max: 32, message: '角色名称不能超过 32 个字符', trigger: 'blur' }
  ],
  roleCode: [
    { required: true, message: '请输入角色编码', trigger: 'blur' },
    { pattern: /^[A-Z][A-Z0-9_]{1,31}$/, message: '2-32 位大写字母/数字/下划线，字母开头', trigger: 'blur' }
  ],
  description: [{ max: 500, message: '描述不能超过 500 个字符', trigger: 'blur' }]
}

function openCreate() {
  isEdit.value = false
  Object.assign(form, emptyForm())
  formVisible.value = true
  formSnapshot = JSON.stringify(form)
}

function openEdit(row) {
  isEdit.value = true
  Object.assign(form, {
    id: row.id,
    roleName: row.roleName || '',
    roleCode: row.roleCode || '',
    deptId: row.deptId ? String(row.deptId) : '',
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
  formRef.value?.clearValidate()
}

async function submitForm() {
  if (submitting.value) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  try {
    const payload = {
      roleName: form.roleName,
      roleCode: form.roleCode,
      deptId: form.deptId || '',
      description: form.description,
      sortOrder: form.sortOrder,
      status: form.status
    }
    if (isEdit.value) {
      await updateRole(form.id, payload)
      ElMessage.success('角色已更新')
    } else {
      await saveRole(payload)
      ElMessage.success('角色已创建')
    }
    formVisible.value = false
    await refresh()
  } finally {
    submitting.value = false
  }
}

const detailVisible = ref(false)
const detail = ref(null)

function openDetail(row) {
  detail.value = row
  detailVisible.value = true
}
</script>

<style scoped>
/* Figma 48:2 几何：页头 68 / AI 栏 72 / 提示行 18 / 筛选卡 68 / 表格卡 562，块间距 20 */
.role-page {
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

.table-card :deep(.status-tag) {
  height: 24px;
  padding: 0 9px;
  gap: 0;
  font-size: 12px;
  font-weight: 400;
  line-height: 12px;
  border: 1px solid var(--border-default);
  border-radius: 4px;
}

.table-card :deep(.status-tag .dot) {
  display: none;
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

.role-name {
  font-weight: 600;
  color: var(--ink-900);
}

.status-toggle {
  display: flex;
  width: fit-content;
  align-items: center;
  padding: 0;
  background: none;
  border: 0;
  cursor: pointer;
}

.status-toggle:disabled {
  cursor: not-allowed;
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

.op-disabled {
  display: inline-flex;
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
