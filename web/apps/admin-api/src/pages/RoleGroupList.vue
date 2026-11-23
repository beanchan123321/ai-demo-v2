<!-- @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 角色组管理：按 Figma 53:2 重建（页头 68 + AI 栏 72 + 提示行 18 + 筛选卡 68 + 表格卡），交互同步 V1 RoleGroupList -->
<template>
  <div class="page-shell rolegroup-page">
    <PageHeader
      title="角色组管理"
      subtitle="聚合角色能力，简化批量授权"
      :breadcrumb="['系统管理', '角色组管理']"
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

    <AiAskBar placeholder="例如：检查角色组与组内角色关系" />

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
          placeholder="请输入角色组名称/编码"
          clearable
          aria-label="角色组关键字筛选"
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
          新建
        </el-button>
        <el-button
          v-if="canDelete"
          type="danger"
          plain
          :icon="Delete"
          class="tb-btn-danger"
          :disabled="!selectedIds.length || batchDeleting"
          :loading="batchDeleting"
          @click="handleBatchDelete"
        >
          删除{{ selectedIds.length ? `（${selectedIds.length}）` : '' }}
        </el-button>
      </div>

      <div
        v-if="loading && !list.length"
        class="skeleton-list"
        aria-busy="true"
        aria-label="角色组列表加载中"
      >
        <div
          v-for="i in 4"
          :key="i"
          class="skeleton-row shimmer"
        />
      </div>

      <template v-else>
        <div class="table-scroll">
          <el-table
            v-loading="loading"
            :data="list"
            row-key="id"
            class="table-stagger"
            @selection-change="handleSelectionChange"
          >
            <el-table-column
              type="selection"
              width="50"
              align="center"
            />
            <el-table-column
              prop="groupName"
              label="角色组名称"
              width="220"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                <span class="group-name">{{ row.groupName || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column
              prop="groupCode"
              label="角色组编码"
              width="202"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                <span class="mono">{{ row.groupCode || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column
              prop="deptId"
              label="所属单位"
              width="186"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                {{ deptName(row.deptId) }}
              </template>
            </el-table-column>
            <el-table-column
              prop="description"
              label="描述"
              width="248"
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
                <StatusTag
                  :value="row.status"
                  :map="statusMap"
                />
              </template>
            </el-table-column>
            <el-table-column
              prop="createTime"
              label="创建时间"
              width="264"
              align="center"
            >
              <template #default="{ row }">
                {{ formatDateTime(row.createTime) }}
              </template>
            </el-table-column>
            <el-table-column
              label="操作"
              width="260"
              fixed="right"
              align="center"
            >
              <template #default="{ row }">
                <div class="op-cell">
                  <el-button
                    link
                    :disabled="isBusy(row.id)"
                    @click="openDetail(row)"
                  >
                    查看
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
                  <el-tooltip
                    content="BI 首页驾驶舱绑定接口待接入"
                    placement="top"
                  >
                    <span class="op-disabled">
                      <el-button
                        link
                        disabled
                      >
                        首页驾驶舱
                      </el-button>
                    </span>
                  </el-tooltip>
                  <el-button
                    v-if="canDelete"
                    link
                    class="op-danger"
                    :disabled="isBusy(row.id)"
                    @click="removeGroup(row)"
                  >
                    删除
                  </el-button>
                </div>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState
                title="暂无角色组"
                description="调整筛选条件，或先创建一个角色组。"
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
        </div>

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

    <!-- 新增 / 编辑角色组 -->
    <el-dialog
      v-model="formVisible"
      :title="isEdit ? '编辑角色组' : '新建角色组'"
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
            label="组名称"
            prop="groupName"
          >
            <el-input
              v-model="form.groupName"
              maxlength="50"
              placeholder="请输入角色组名称（≤50 字）"
            />
          </el-form-item>
          <el-form-item
            label="组编码"
            prop="groupCode"
          >
            <el-input
              v-model="form.groupCode"
              maxlength="50"
              placeholder="字母/数字/下划线，如 C_01（≤50 字）"
            />
          </el-form-item>
          <el-form-item label="所属单位">
            <el-tree-select
              v-model="form.deptId"
              :data="deptTree"
              :props="deptTreeProps"
              placeholder="请选择所属单位（空=通用）"
              clearable
              check-strictly
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item
            label="组内角色"
            prop="roleIds"
          >
            <el-select
              v-model="form.roleIds"
              multiple
              filterable
              placeholder="请选择组内角色"
              style="width: 100%"
            >
              <el-option
                v-for="role in roleList"
                :key="role.id"
                :label="`${role.roleName}（${deptName(role.deptId)}）`"
                :value="role.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item
            label="描述"
            prop="description"
          >
            <el-input
              v-model="form.description"
              type="textarea"
              :rows="3"
              maxlength="500"
              show-word-limit
              placeholder="请输入描述（≤500 字）"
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

    <!-- 角色组详情（只读，打开时异步拉取组内角色） -->
    <el-dialog
      v-model="detailVisible"
      title="角色组详情"
      width="680px"
      top="8vh"
    >
      <div v-loading="detailLoading">
        <el-descriptions
          v-if="detail"
          :column="2"
          border
        >
          <el-descriptions-item label="角色组名称">
            {{ detail.groupName || '-' }}
          </el-descriptions-item>
          <el-descriptions-item label="角色组编码">
            {{ detail.groupCode || '-' }}
          </el-descriptions-item>
          <el-descriptions-item label="所属单位">
            {{ detail.deptName || deptName(detail.deptId) }}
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
          <el-descriptions-item label="创建时间">
            {{ formatDateTime(detail.createTime) }}
          </el-descriptions-item>
          <el-descriptions-item label="关联用户数">
            {{ detail.userCount ?? 0 }} 人
          </el-descriptions-item>
          <el-descriptions-item label="组内角色数">
            {{ detail.roles?.length ?? 0 }}
          </el-descriptions-item>
          <el-descriptions-item
            label="描述"
            :span="2"
          >
            {{ detail.description || '-' }}
          </el-descriptions-item>
        </el-descriptions>

        <template v-if="detail?.roles?.length">
          <p class="detail-section-title">
            组内角色（用户登录时加载以下全部角色的权限）
          </p>
          <el-table
            :data="detail.roles"
            border
            size="small"
            max-height="280"
          >
            <el-table-column
              type="index"
              label="#"
              width="50"
              align="center"
            />
            <el-table-column
              prop="roleName"
              label="角色名称"
              min-width="130"
            />
            <el-table-column
              prop="roleCode"
              label="角色编码"
              min-width="130"
            />
            <el-table-column
              prop="deptName"
              label="所属单位"
              min-width="120"
            >
              <template #default="{ row }">
                {{ row.deptName || deptName(row.deptId) }}
              </template>
            </el-table-column>
            <el-table-column
              prop="status"
              label="状态"
              width="80"
              align="center"
            >
              <template #default="{ row }">
                <StatusTag
                  :value="row.status"
                  :map="statusMap"
                />
              </template>
            </el-table-column>
          </el-table>
        </template>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, MagicStick, Plus } from '@element-plus/icons-vue'
import { AiAskBar, EmptyState, FilterBar, PageHeader, StatusTag, formatDateTime, hasPermission, useTablePage } from '@web/shared/src'
import { getDeptTree, getRoleList } from '../api/admin'
import {
  batchDeleteRoleGroups,
  createRoleGroup,
  deleteRoleGroup,
  getRoleGroupDetail,
  getRoleGroupPage,
  updateRoleGroup
} from '../api/roleGroup'

const deptTreeProps = { label: 'deptName', value: 'id', children: 'children' }
const statusMap = {
  1: { label: '正常', tone: 'success' },
  0: { label: '禁用', tone: 'neutral' }
}

const canAdd = computed(() => hasPermission('role-group:add') || hasPermission('role-group:edit'))
const canEdit = computed(() => hasPermission('role-group:edit'))
const canDelete = computed(() => hasPermission('role-group:delete'))

const loadError = ref('')
const deptTree = ref([])
const roleList = ref([])
const selectedIds = ref([])
const batchDeleting = ref(false)

let seq = 0
const STALE = Symbol('stale')

async function loadGroups(params) {
  const current = ++seq
  const res = await getRoleGroupPage(params)
  if (current !== seq) throw STALE
  return res
}

const { loading, list, total, query, load } = useTablePage(
  loadGroups,
  { keyword: '', deptId: '' },
  { immediate: false }
)

async function refresh(resetPage = false) {
  loadError.value = ''
  try {
    await load(resetPage)
  } catch (error) {
    if (error !== STALE) loadError.value = error?.message || '角色组列表加载失败，请重试'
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

function handleSelectionChange(selection) {
  selectedIds.value = selection.map((item) => item.id)
}

async function loadDeptOptions() {
  try {
    const res = await getDeptTree()
    deptTree.value = res?.data || []
  } catch {
    deptTree.value = []
  }
}

async function loadRoleOptions() {
  try {
    const res = await getRoleList()
    roleList.value = res?.data || []
  } catch {
    roleList.value = []
  }
}

function deptName(id) {
  if (!id) return '通用'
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
  loadRoleOptions()
})

const busy = reactive({ id: '', action: '' })
function isBusy(id) {
  return Boolean(busy.id) && busy.id === id
}

async function removeGroup(row) {
  const ok = await ElMessageBox.confirm(
    '确定要删除角色组「' + row.groupName + '」吗？删除后已分配该组的用户将不再获得组内角色权限。',
    '删除角色组',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
  ).then(() => true).catch(() => false)
  if (!ok) return
  busy.id = row.id
  busy.action = 'delete'
  try {
    await deleteRoleGroup(row.id)
    ElMessage.success('角色组已删除')
    await refresh()
  } finally {
    busy.id = ''
    busy.action = ''
  }
}

async function handleBatchDelete() {
  if (!canDelete.value || !selectedIds.value.length) return
  const ok = await ElMessageBox.confirm(
    '确定要删除选中的 ' + selectedIds.value.length + ' 个角色组吗？删除后已分配用户将不再获得组内角色权限，操作不可撤销。',
    '批量删除角色组',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
  ).then(() => true).catch(() => false)
  if (!ok) return
  batchDeleting.value = true
  try {
    await batchDeleteRoleGroups(selectedIds.value)
    ElMessage.success('已删除选中的 ' + selectedIds.value.length + ' 个角色组')
    selectedIds.value = []
    await refresh()
  } finally {
    batchDeleting.value = false
  }
}

const formVisible = ref(false)
const isEdit = ref(false)
const submitting = ref(false)
const formRef = ref(null)
const form = reactive(emptyForm())
let formSnapshot = ''

function emptyForm() {
  return { id: '', groupName: '', groupCode: '', deptId: '', roleIds: [], description: '', sortOrder: 0, status: 1 }
}

const formRules = {
  groupName: [
    { required: true, message: '请输入角色组名称', trigger: 'blur' },
    { max: 50, message: '角色组名称不能超过 50 个字符', trigger: 'blur' }
  ],
  groupCode: [
    { max: 50, message: '角色组编码不能超过 50 个字符', trigger: 'blur' },
    { pattern: /^\w*$/, message: '编码只能包含字母、数字和下划线', trigger: 'blur' }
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
    groupName: row.groupName || '',
    groupCode: row.groupCode || '',
    deptId: row.deptId ? String(row.deptId) : '',
    roleIds: [],
    description: row.description || '',
    sortOrder: Number(row.sortOrder ?? 0),
    status: Number(row.status ?? 1)
  })
  formVisible.value = true
  formSnapshot = JSON.stringify(form)
  // 回显组内角色（V1 行为：编辑弹窗打开后异步拉取，不阻塞弹窗）
  getRoleGroupDetail(row.id)
    .then((res) => {
      if (String(res?.data?.id ?? row.id) !== String(row.id)) return
      form.roleIds = (res.data?.roles || []).map((item) => item.roleId ?? item.id).filter(Boolean)
    })
    .catch(() => {})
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
      groupName: form.groupName,
      groupCode: form.groupCode,
      deptId: form.deptId || null,
      description: form.description,
      sortOrder: form.sortOrder,
      status: form.status,
      // 雪花 ID 保持字符串传递，避免 JS Number 精度丢失
      roleIds: form.roleIds.map((id) => String(id))
    }
    if (isEdit.value) {
      await updateRoleGroup(form.id, payload)
      ElMessage.success('角色组已更新')
    } else {
      await createRoleGroup(payload)
      ElMessage.success('角色组已创建')
    }
    formVisible.value = false
    await refresh()
  } finally {
    submitting.value = false
  }
}

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref(null)
let detailSeq = 0

async function openDetail(row) {
  const current = ++detailSeq
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    const res = await getRoleGroupDetail(row.id)
    if (current !== detailSeq) return
    detail.value = res?.data || row
  } catch {
    if (current !== detailSeq) return
    // 详情加载失败降级展示行内数据，弹窗不空白
    detail.value = row
  } finally {
    if (current === detailSeq) detailLoading.value = false
  }
}
</script>

<style scoped>
/* Figma 53:2 几何：页头 68 / AI 栏 72 / 提示行 18 / 筛选卡 68 / 表格卡（表头 40、行高 40、分页外框 46 内层 34），块间距 20 */
.rolegroup-page {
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

/* 窄屏列宽不被压缩：滚动发生在容器内，不撑破 document（Figma 表格 1590 宽于卡片内容 1574，本就横向滚动） */
.table-scroll {
  width: 100%;
  overflow-x: auto;
  -webkit-overflow-scrolling: touch;
}

.table-scroll :deep(.el-table) {
  min-width: 1590px;
}

.table-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
}

.tb-btn {
  height: 32px;
  min-width: 74px;
}

.tb-btn-danger {
  height: 32px;
}

.table-card :deep(.el-table .el-table__cell) {
  padding: 8px 0;
}

.table-card :deep(.el-table .cell) {
  padding-left: 8px;
  padding-right: 8px;
}

.table-card :deep(.el-table th.el-table__cell) {
  color: var(--ink-700);
  background: #f5f7fa;
}

.table-card :deep(.el-table td.el-table__cell) {
  border-bottom: 1px solid #f1f5f9;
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

.group-name {
  font-weight: 600;
  color: var(--ink-900);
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

.detail-section-title {
  margin: 14px 0 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-700);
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

.table-card :deep(.el-table__body tr:hover > td.el-table__cell) {
  background: var(--brand-50);
}

.header-ai-btn:hover,
.tb-btn:hover,
.tb-btn-danger:hover {
  filter: brightness(0.97);
  transition: filter 0.2s ease;
}

@media (prefers-reduced-motion: reduce) {
  .table-stagger :deep(.el-table__body tr) {
    animation: none;
  }

  .header-ai-btn:hover,
  .tb-btn:hover,
  .tb-btn-danger:hover {
    transition: none;
  }
}

.dialog-scroll {
  max-height: 62vh;
  overflow-y: auto;
  padding-right: 6px;
}

@media (width <= 900px) {
  .table-toolbar {
    flex-wrap: wrap;
  }

  .table-card :deep(.el-pagination) {
    justify-content: flex-start;
    flex-wrap: wrap;
    row-gap: 8px;
    max-width: 100%;
  }

  .table-card :deep(.el-pagination__jump) {
    margin-left: 0;
    padding-left: 0;
  }

  .rolegroup-page :deep(.filter-bar__actions) {
    flex-wrap: wrap;
  }
}
</style>
