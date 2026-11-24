<!-- @AI-GEN:2026-11-23 [R2] by [Codex] vue_developer - 菜单管理：按 Figma 49:2 重建（无筛选条，AI 栏 + 提示行 + 工具条 + 整树表格） -->
<template>
  <div class="page-shell menu-page">
    <PageHeader
      title="菜单管理"
      subtitle="构建清晰、一致的应用导航体系"
      :breadcrumb="['系统管理', '菜单管理']"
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

    <AiAskBar placeholder="例如：检查菜单结构与路由配置" />

    <p class="scroll-hint">
      菜单树默认全部展开，可折叠后逐级查看
    </p>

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
          type="primary"
          :icon="Plus"
          class="tb-btn tb-btn--130"
          @click="openCreate(null)"
        >
          新增顶级菜单
        </el-button>
        <el-button
          :icon="Sort"
          class="tb-btn tb-btn--104"
          @click="setExpandAll(true)"
        >
          展开所有
        </el-button>
        <el-button
          :icon="Sort"
          class="tb-btn tb-btn--104"
          @click="setExpandAll(false)"
        >
          折叠所有
        </el-button>
      </div>

      <div
        v-if="loading && !roots.length"
        class="skeleton-list"
        aria-busy="true"
        aria-label="菜单树加载中"
      >
        <div
          v-for="i in 8"
          :key="i"
          class="skeleton-row shimmer"
        />
      </div>

      <el-table
        v-else
        ref="tableRef"
        v-loading="loading"
        :data="roots"
        row-key="id"
        :tree-props="{ children: 'children' }"
        default-expand-all
        class="table-stagger"
      >
        <el-table-column
          prop="menuName"
          label="菜单名称"
          width="288"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            <span :class="Number(row.menuType) === 0 ? 'menu-dir' : ''">{{ row.menuName || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column
          prop="icon"
          label="图标"
          width="100"
          align="center"
        >
          <template #default="{ row }">
            <span class="mono">{{ row.icon || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column
          prop="menuType"
          label="菜单类型"
          width="120"
          align="center"
        >
          <template #default="{ row }">
            <StatusTag
              :value="row.menuType"
              :map="menuTypeMap"
            />
          </template>
        </el-table-column>
        <el-table-column
          prop="path"
          label="路由路径"
          width="255"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            <span class="mono">{{ row.path || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column
          prop="component"
          label="组件路径"
          width="287"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            <span class="mono">{{ row.component || '-' }}</span>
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
          width="100"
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
          prop="visible"
          label="是否可见"
          width="100"
          align="center"
        >
          <template #default="{ row }">
            <StatusTag
              :value="row.visible"
              :map="visibleMap"
            />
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
                class="op-edit"
                @click="openCreate(row)"
              >
                新增子级
              </el-button>
              <el-button
                link
                @click="openEdit(row)"
              >
                编辑
              </el-button>
              <el-button
                link
                class="op-danger"
                :loading="deletingId === row.id"
                :disabled="Boolean(deletingId)"
                @click="removeMenu(row)"
              >
                删除
              </el-button>
            </div>
          </template>
        </el-table-column>
        <template #empty>
          <EmptyState
            title="暂无菜单"
            description="菜单树为空，请先接入菜单数据或新增顶级菜单。"
          />
        </template>
      </el-table>
    </section>

    <!-- 菜单表单（Figma 75:2） -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="640px"
      top="6vh"
      :close-on-click-modal="false"
      :before-close="handleDialogClose"
      @closed="resetForm"
    >
      <el-tabs
        v-model="activeTab"
        class="menu-tabs"
      >
        <el-tab-pane
          label="基本信息"
          name="basic"
        >
          <el-form
            ref="formRef"
            :model="menuForm"
            :rules="formRules"
            label-width="88px"
            @submit.prevent
          >
            <el-form-item label="父级ID">
              <el-input
                v-model="menuForm.parentId"
                disabled
                placeholder="0 表示顶级菜单"
              />
            </el-form-item>
            <el-form-item
              label="菜单名称"
              prop="menuName"
            >
              <el-input
                v-model="menuForm.menuName"
                maxlength="50"
                show-word-limit
                placeholder="请输入菜单名称"
              />
            </el-form-item>
            <el-form-item label="菜单类型">
              <el-radio-group v-model="menuForm.menuType">
                <el-radio :value="0">
                  目录
                </el-radio>
                <el-radio :value="1">
                  菜单
                </el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item
              label="路由路径"
              prop="path"
            >
              <el-input
                v-model="menuForm.path"
                maxlength="255"
                placeholder="如 /system/user"
              />
            </el-form-item>
            <el-form-item
              label="组件路径"
              prop="component"
            >
              <el-input
                v-model="menuForm.component"
                maxlength="255"
                placeholder="如 views/user/UserList"
              />
            </el-form-item>
            <el-form-item
              label="图标"
              prop="icon"
            >
              <el-input
                v-model="menuForm.icon"
                maxlength="100"
                placeholder="Element Plus 图标名"
              />
            </el-form-item>
            <el-form-item label="排序">
              <el-input-number
                v-model="menuForm.sortOrder"
                :min="0"
                :max="9999"
                controls-position="right"
              />
            </el-form-item>
            <el-form-item label="状态">
              <el-radio-group v-model="menuForm.status">
                <el-radio :value="0">
                  禁用
                </el-radio>
                <el-radio :value="1">
                  正常
                </el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item label="是否可见">
              <el-radio-group v-model="menuForm.visible">
                <el-radio :value="0">
                  隐藏
                </el-radio>
                <el-radio :value="1">
                  显示
                </el-radio>
              </el-radio-group>
            </el-form-item>
          </el-form>
        </el-tab-pane>
        <el-tab-pane
          label="按钮管理"
          name="buttons"
        >
          <el-alert
            v-if="dialogMode !== 'edit'"
            type="info"
            :closable="false"
            show-icon
            title="保存菜单后，可在「编辑」中查看和维护该菜单下的按钮权限点。"
          />
          <el-alert
            v-else-if="permError"
            type="error"
            :closable="false"
            show-icon
            :title="permError"
          >
            <template #default>
              <el-button
                link
                type="primary"
                @click="loadMenuPermissions(menuForm.id)"
              >
                重试
              </el-button>
            </template>
          </el-alert>
          <el-table
            v-else
            v-loading="permLoading"
            :data="permList"
            empty-text="该菜单下暂无按钮权限点，可在「权限管理」中新增"
          >
            <el-table-column
              prop="permName"
              label="按钮名称"
              min-width="160"
            />
            <el-table-column
              prop="permCode"
              label="权限标识"
              min-width="200"
            />
            <el-table-column
              prop="apiPath"
              label="API 路径"
              min-width="200"
            />
            <el-table-column
              label="操作"
              width="100"
              align="center"
            >
              <template #default="{ row }">
                <el-button
                  link
                  class="op-danger"
                  :loading="permDeletingId === row.id"
                  :disabled="Boolean(permDeletingId)"
                  @click="removePermission(row)"
                >
                  删除
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
      <template #footer>
        <el-button
          :disabled="submitting"
          @click="dialogVisible = false"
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
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { MagicStick, Plus, Sort } from '@element-plus/icons-vue'
import { AiAskBar, EmptyState, PageHeader, StatusTag } from '@web/shared/src'
import { createMenu, deleteMenu, deletePermission, getMenuTree, getPermissionsByMenu, updateMenu } from '../api/admin'

const menuTypeMap = {
  0: { label: '目录', tone: 'info' },
  1: { label: '菜单', tone: 'success' }
}
const statusMap = {
  1: { label: '正常', tone: 'success' },
  0: { label: '禁用', tone: 'neutral' }
}
const visibleMap = {
  0: { label: '隐藏', tone: 'neutral' },
  1: { label: '显示', tone: 'success' }
}

const tableRef = ref(null)
const roots = ref([])
const loading = ref(false)
const loadError = ref('')
let seq = 0

async function refresh() {
  const current = ++seq
  loadError.value = ''
  loading.value = true
  try {
    const res = await getMenuTree()
    if (current !== seq) return
    roots.value = res?.data || []
  } catch (error) {
    if (current === seq) loadError.value = error?.message || '菜单树加载失败，请重试'
  } finally {
    if (current === seq) loading.value = false
  }
}

function setExpandAll(expand) {
  const walk = (nodes) => {
    nodes.forEach((node) => {
      tableRef.value?.toggleRowExpansion(node, expand)
      if (node.children?.length) walk(node.children)
    })
  }
  walk(roots.value)
}

function focusAi() {
  document.querySelector('.ai-ask input')?.focus()
}

onMounted(() => refresh())

const dialogVisible = ref(false)
const activeTab = ref('basic')
const dialogMode = ref('create')
const submitting = ref(false)
const formRef = ref(null)
const menuForm = reactive(emptyMenu())
let formSnapshot = ''

const dialogTitle = computed(() => (dialogMode.value === 'edit' ? '编辑菜单' : '新增菜单'))

function emptyMenu() {
  return {
    id: '',
    parentId: '0',
    menuName: '',
    menuType: 1,
    path: '',
    component: '',
    icon: '',
    sortOrder: 0,
    status: 1,
    visible: 1
  }
}

function openCreate(parent) {
  dialogMode.value = 'create'
  activeTab.value = 'basic'
  Object.assign(menuForm, emptyMenu(), {
    parentId: parent ? String(parent.id) : '0'
  })
  dialogVisible.value = true
  formSnapshot = JSON.stringify(menuForm)
  resetPermissions()
}

function openEdit(row) {
  dialogMode.value = 'edit'
  activeTab.value = 'basic'
  Object.assign(menuForm, emptyMenu(), {
    id: row.id,
    parentId: String(row.parentId ?? '0'),
    menuName: row.menuName || '',
    menuType: Number(row.menuType ?? 1),
    path: row.path || '',
    component: row.component || '',
    icon: row.icon || '',
    sortOrder: Number(row.sortOrder ?? 0),
    status: Number(row.status ?? 1),
    visible: Number(row.visible ?? 1)
  })
  dialogVisible.value = true
  formSnapshot = JSON.stringify(menuForm)
  resetPermissions()
  loadMenuPermissions(row.id)
}

const formRules = {
  menuName: [
    { required: true, message: '请输入菜单名称', trigger: 'blur' },
    { max: 50, message: '菜单名称不能超过 50 个字符', trigger: 'blur' }
  ],
  path: [{ max: 255, message: '路由路径不能超过 255 个字符', trigger: 'blur' }],
  component: [{ max: 255, message: '组件路径不能超过 255 个字符', trigger: 'blur' }],
  icon: [{ max: 100, message: '图标名称不能超过 100 个字符', trigger: 'blur' }]
}

function handleDialogClose(done) {
  if (submitting.value) return
  if (JSON.stringify(menuForm) === formSnapshot) {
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
  Object.assign(menuForm, emptyMenu())
  formSnapshot = ''
  formRef.value?.clearValidate()
  resetPermissions()
}

async function submitForm() {
  if (submitting.value) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  try {
    const payload = {
      parentId: Number(menuForm.parentId || 0),
      menuName: menuForm.menuName.trim(),
      menuType: menuForm.menuType,
      path: menuForm.path.trim(),
      component: menuForm.component.trim(),
      icon: menuForm.icon.trim(),
      sortOrder: menuForm.sortOrder ?? 0,
      status: menuForm.status,
      visible: menuForm.visible
    }
    if (dialogMode.value === 'edit') {
      await updateMenu(menuForm.id, payload)
      ElMessage.success('菜单已更新')
    } else {
      await createMenu(payload)
      ElMessage.success('菜单已创建')
    }
    dialogVisible.value = false
    await refresh()
  } catch {
    // 失败提示由请求层统一展示，保留已填内容
  } finally {
    submitting.value = false
  }
}

const deletingId = ref('')

async function removeMenu(row) {
  if (deletingId.value) return
  const childCount = row.children?.length || 0
  const extra = childCount ? '该菜单下还有 ' + childCount + ' 个子菜单，需先删除子菜单。' : '删除后不可恢复。'
  const ok = await ElMessageBox.confirm(
    '确认删除菜单「' + (row.menuName || '') + '」？' + extra,
    '删除菜单',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
  ).then(() => true).catch(() => false)
  if (!ok) return
  deletingId.value = row.id
  try {
    await deleteMenu(row.id)
    ElMessage.success('菜单已删除')
    await refresh()
  } catch {
    // 失败提示由请求层统一展示
  } finally {
    deletingId.value = ''
  }
}

/* ---------- 按钮权限点（按菜单查询） ---------- */
const permLoading = ref(false)
const permError = ref('')
const permList = ref([])
const permDeletingId = ref('')
let permSeq = 0

function resetPermissions() {
  permSeq += 1
  permLoading.value = false
  permError.value = ''
  permList.value = []
  permDeletingId.value = ''
}

async function loadMenuPermissions(menuId) {
  if (!menuId) return
  const current = ++permSeq
  permLoading.value = true
  permError.value = ''
  try {
    const res = await getPermissionsByMenu(menuId)
    if (current !== permSeq) return
    permList.value = res?.data || []
  } catch (error) {
    if (current === permSeq) permError.value = error?.message || '按钮权限点加载失败，请重试'
  } finally {
    if (current === permSeq) permLoading.value = false
  }
}

async function removePermission(row) {
  if (permDeletingId.value) return
  const ok = await ElMessageBox.confirm(
    '确认删除按钮权限点「' + (row.permName || '') + '」？删除后已授权角色将失去该权限。',
    '删除权限点',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
  ).then(() => true).catch(() => false)
  if (!ok) return
  permDeletingId.value = row.id
  try {
    await deletePermission(row.id)
    ElMessage.success('权限点已删除')
    await loadMenuPermissions(menuForm.id)
  } catch {
    // 失败提示由请求层统一展示
  } finally {
    permDeletingId.value = ''
  }
}

watch(activeTab, (tab) => {
  if (tab === 'buttons' && dialogMode.value === 'edit' && !permList.value.length && !permLoading.value) {
    loadMenuPermissions(menuForm.id)
  }
})
</script>

<style scoped>
/* Figma 49:2 几何：页头 68 / AI 栏 72 / 提示行 18 / 表格卡整树展开，块间距 20 */
.menu-page {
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
}

.tb-btn--130 {
  width: 130px;
  min-width: 130px;
  padding: 0 12px;
}

.tb-btn--104 {
  width: 104px;
  min-width: 104px;
  padding: 0 12px;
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

.menu-dir {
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

.menu-tabs {
  margin-top: 12px;
}

@media (width <= 900px) {
  .table-toolbar {
    flex-wrap: wrap;
  }
}
</style>
