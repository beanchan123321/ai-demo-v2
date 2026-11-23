<!-- @AI-GEN:2026-11-23 [R2] by [Codex] vue_developer - 权限管理：按 Figma 51:2 重建（AI 栏 + 提示行 + 菜单/类型筛选 + 工具条 + 表格） -->
<template>
  <div class="page-shell permission-page">
    <PageHeader
      title="权限管理"
      subtitle="以最小权限原则，守护企业数据安全"
      :breadcrumb="['系统管理', '权限管理']"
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

    <AiAskBar placeholder="例如：梳理页面权限与按钮权限" />

    <p class="scroll-hint">
      表格支持横向滚动，查看完整字段与操作
    </p>

    <FilterBar
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
    >
      <el-form-item label="菜单">
        <el-select
          v-model="query.menuId"
          class="perm-filter-menu"
          placeholder="请选择菜单"
          clearable
          filterable
          aria-label="菜单筛选"
        >
          <el-option
            v-for="item in menuOptions"
            :key="item.id"
            :label="item.menuName"
            :value="String(item.id)"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="权限类型">
        <el-select
          v-model="query.permType"
          class="perm-filter-type"
          placeholder="请选择权限类型"
          clearable
          aria-label="权限类型筛选"
        >
          <el-option
            label="菜单"
            :value="0"
          />
          <el-option
            label="按钮"
            :value="1"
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
          type="primary"
          :icon="Plus"
          class="tb-btn"
          @click="openCreate"
        >
          新增权限
        </el-button>
      </div>

      <div
        v-if="loading && !list.length"
        class="skeleton-list"
        aria-busy="true"
        aria-label="权限列表加载中"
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
            prop="permName"
            label="权限名称"
            width="194"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ row.permName || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="permCode"
            label="权限标识"
            width="241"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span class="mono">{{ row.permCode || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="permType"
            label="权限类型"
            width="120"
            align="center"
          >
            <template #default="{ row }">
              <StatusTag
                :value="row.permType"
                :map="permTypeMap"
              />
            </template>
          </el-table-column>
          <el-table-column
            prop="menuId"
            label="所属菜单"
            width="225"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ menuName(row.menuId) }}
            </template>
          </el-table-column>
          <el-table-column
            prop="description"
            label="描述"
            width="241"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ row.description || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="apiPath"
            label="API 路径"
            width="289"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span class="mono">{{ row.apiPath || '-' }}</span>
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
            label="操作"
            width="180"
            fixed="right"
            align="center"
          >
            <template #default="{ row }">
              <div class="op-cell">
                <el-button
                  link
                  class="op-edit"
                  @click="openEdit(row)"
                >
                  编辑
                </el-button>
                <el-tooltip
                  content="删除接口待接入"
                  placement="top"
                >
                  <span class="op-disabled">
                    <el-button
                      link
                      class="op-danger"
                      disabled
                    >
                      删除
                    </el-button>
                  </span>
                </el-tooltip>
              </div>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              title="暂无权限点"
              description="调整筛选条件后重试，或先新增一个权限点。"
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

    <!-- 权限表单（Figma 76:2，保存接口待接入） -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogMode === 'edit' ? '编辑权限' : '新增权限'"
      width="560px"
      top="6vh"
      :close-on-click-modal="false"
    >
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="权限保存接口待接入，本表单用于核对字段与交互，确定按钮暂不可用。"
      />
      <el-form
        :model="permForm"
        label-width="88px"
        class="perm-form"
        @submit.prevent
      >
        <el-form-item label="权限名称">
          <el-input
            v-model="permForm.permName"
            maxlength="32"
            placeholder="如：查看用户"
          />
        </el-form-item>
        <el-form-item label="权限标识">
          <el-input
            v-model="permForm.permCode"
            maxlength="64"
            placeholder="如 user:view"
          />
        </el-form-item>
        <el-form-item label="权限类型">
          <el-radio-group v-model="permForm.permType">
            <el-radio :value="0">
              菜单
            </el-radio>
            <el-radio :value="1">
              按钮
            </el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="所属菜单">
          <el-select
            v-model="permForm.menuId"
            placeholder="请选择所属菜单"
            filterable
            style="width: 100%"
          >
            <el-option
              v-for="item in menuOptions"
              :key="item.id"
              :label="item.menuName"
              :value="String(item.id)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="API路径">
          <el-input
            v-model="permForm.apiPath"
            maxlength="128"
            placeholder="如 /api/admin/user"
          />
        </el-form-item>
        <el-form-item label="描述">
          <el-input
            v-model="permForm.description"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="描述该权限点的用途（≤500 字）"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="permForm.status">
            <el-radio :value="1">
              正常
            </el-radio>
            <el-radio :value="0">
              禁用
            </el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">
          取消
        </el-button>
        <el-tooltip
          content="保存接口待接入"
          placement="top"
        >
          <span>
            <el-button
              type="primary"
              disabled
            >
              确定
            </el-button>
          </span>
        </el-tooltip>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { MagicStick, Plus } from '@element-plus/icons-vue'
import { AiAskBar, EmptyState, FilterBar, PageHeader, StatusTag, useTablePage } from '@web/shared/src'
import { getMenuTree, getPermissionPage } from '../api/admin'

const permTypeMap = {
  0: { label: '菜单', tone: 'info' },
  1: { label: '按钮', tone: 'ai' }
}
const statusMap = {
  1: { label: '正常', tone: 'success' },
  0: { label: '禁用', tone: 'neutral' }
}

const loadError = ref('')
const menuOptions = ref([])

let seq = 0
const STALE = Symbol('stale')

async function loadPermissions(params) {
  const current = ++seq
  const res = await getPermissionPage(params)
  if (current !== seq) throw STALE
  return res
}

const { loading, list, total, query, load } = useTablePage(
  loadPermissions,
  { menuId: '', permType: '' },
  { immediate: false }
)

async function refresh(resetPage = false) {
  loadError.value = ''
  try {
    await load(resetPage)
  } catch (error) {
    if (error !== STALE) loadError.value = error?.message || '权限列表加载失败，请重试'
  }
}

function handleSearch() {
  refresh(true)
}

function handleReset() {
  query.menuId = ''
  query.permType = ''
  refresh(true)
}

function flatten(nodes, bucket = []) {
  nodes.forEach((node) => {
    bucket.push({ id: node.id, menuName: node.menuName })
    if (node.children?.length) flatten(node.children, bucket)
  })
  return bucket
}

async function loadMenuOptions() {
  try {
    const res = await getMenuTree()
    menuOptions.value = flatten(res?.data || [])
  } catch {
    menuOptions.value = []
  }
}

function menuName(id) {
  if (!id) return '-'
  return menuOptions.value.find((item) => String(item.id) === String(id))?.menuName || '-'
}

function focusAi() {
  document.querySelector('.ai-ask input')?.focus()
}

onMounted(() => {
  refresh()
  loadMenuOptions()
})

const dialogVisible = ref(false)
const dialogMode = ref('create')
const permForm = reactive(emptyPerm())

function emptyPerm() {
  return {
    id: '',
    permName: '',
    permCode: '',
    permType: 1,
    menuId: '',
    apiPath: '',
    description: '',
    status: 1
  }
}

function openCreate() {
  dialogMode.value = 'create'
  Object.assign(permForm, emptyPerm())
  dialogVisible.value = true
}

function openEdit(row) {
  dialogMode.value = 'edit'
  Object.assign(permForm, emptyPerm(), {
    id: row.id,
    permName: row.permName || '',
    permCode: row.permCode || '',
    permType: Number(row.permType ?? 1),
    menuId: row.menuId ? String(row.menuId) : '',
    apiPath: row.apiPath || '',
    description: row.description || '',
    status: Number(row.status ?? 1)
  })
  dialogVisible.value = true
}
</script>

<style scoped>
/* Figma 51:2 几何：页头 68 / AI 栏 72 / 提示行 18 / 筛选卡 66 / 表格卡 562，块间距 20 */
.permission-page {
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

.permission-page :deep(.perm-filter-menu) {
  width: 240px;
}

.permission-page :deep(.perm-filter-type) {
  width: 228px;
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

.perm-form {
  margin-top: 12px;
}

@media (width <= 900px) {
  .permission-page :deep(.perm-filter-menu),
  .permission-page :deep(.perm-filter-type) {
    width: 100%;
  }
}
</style>
