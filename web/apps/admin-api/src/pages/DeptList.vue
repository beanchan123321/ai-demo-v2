<!-- @AI-GEN:2026-11-23 [R2] by [Codex] vue_developer - 组织管理：按 Figma 52:2 重建（AI 栏 + 左 548 组织树 + 右 1060 单位详情） -->
<template>
  <div class="page-shell dept-page">
    <PageHeader
      title="组织管理"
      subtitle="连接组织、岗位与人员，协同企业运营"
      :breadcrumb="['系统管理', '组织管理']"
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

    <AiAskBar placeholder="例如：梳理组织层级与负责人" />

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

    <section class="dept-grid">
      <aside class="panel-card dept-tree-card">
        <header class="dept-tree-head">
          <span class="panel-title">组织结构</span>
          <div class="dept-tree-actions">
            <el-tooltip
              content="导入接口待接入"
              placement="top"
            >
              <span>
                <el-button
                  class="tb-btn tb-btn--102"
                  disabled
                >
                  批量导入
                </el-button>
              </span>
            </el-tooltip>
            <el-button
              type="primary"
              :icon="Plus"
              class="tb-btn tb-btn--104"
              aria-label="新增顶级组织"
              @click="openCreate(null)"
            >
              顶级组织
            </el-button>
          </div>
        </header>

        <el-input
          v-model="keyword"
          class="dept-search"
          placeholder="搜索组织"
          clearable
          :prefix-icon="Search"
          aria-label="搜索组织"
        />

        <div
          v-if="loading && !tree.length"
          class="skeleton-list"
          aria-busy="true"
          aria-label="组织树加载中"
        >
          <div
            v-for="i in 8"
            :key="i"
            class="skeleton-row shimmer"
          />
        </div>

        <el-tree
          v-else
          ref="treeRef"
          v-loading="loading"
          class="dept-tree"
          :data="filteredTree"
          node-key="id"
          :props="{ label: 'deptName', children: 'children' }"
          default-expand-all
          highlight-current
          :expand-on-click-node="false"
          :filter-node-method="filterNode"
          empty-text="暂无组织"
          @node-click="selectNode"
        >
          <template #default="{ data }">
            <span class="dept-node">
              <el-icon :size="14">
                <OfficeBuilding />
              </el-icon>
              <span class="dept-node__name">{{ data.deptName }}</span>
              <span
                v-if="data.leader"
                class="dept-node__leader"
              >{{ data.leader }}</span>
            </span>
          </template>
        </el-tree>
      </aside>

      <section class="panel-card dept-detail-card">
        <EmptyState
          v-if="!selected"
          title="请选择单位"
          description="在左侧组织结构中选择一个单位，查看单位信息与下级单位。"
        />

        <template v-else>
          <header class="dept-detail-head">
            <div class="dept-detail-title">
              <h2>{{ selected.deptName || '-' }}</h2>
              <p>{{ isRoot(selected) ? '顶级组织' : '下级单位' }} · 编码 {{ selected.deptCode || '-' }}</p>
            </div>
            <div class="dept-detail-actions">
              <el-button
                :icon="Edit"
                @click="openEdit(selected)"
              >
                编辑
              </el-button>
              <el-tooltip
                content="删除接口待接入"
                placement="top"
              >
                <span>
                  <el-button
                    :icon="Delete"
                    disabled
                  >
                    删除
                  </el-button>
                </span>
              </el-tooltip>
            </div>
          </header>

          <el-descriptions
            :column="2"
            border
            class="dept-desc"
          >
            <el-descriptions-item label="上级组织">
              {{ parentName(selected) }}
            </el-descriptions-item>
            <el-descriptions-item label="组织编码">
              {{ selected.deptCode || '-' }}
            </el-descriptions-item>
            <el-descriptions-item label="负责人">
              {{ selected.leader || '-' }}
            </el-descriptions-item>
            <el-descriptions-item label="联系电话">
              {{ selected.phone || '-' }}
            </el-descriptions-item>
            <el-descriptions-item label="排序">
              {{ selected.sortOrder ?? 0 }}
            </el-descriptions-item>
            <el-descriptions-item label="状态">
              <StatusTag
                :value="selected.status"
                :map="statusMap"
              />
            </el-descriptions-item>
            <el-descriptions-item
              label="描述"
              :span="2"
            >
              {{ selected.description || '-' }}
            </el-descriptions-item>
          </el-descriptions>

          <div class="dept-children">
            <div class="dept-children__head">
              <span class="panel-title">下级单位</span>
              <span class="dept-children__count">共 {{ children.length }} 个</span>
            </div>
            <el-table
              :data="children"
              row-key="id"
              class="dept-children__table"
            >
              <el-table-column
                prop="deptName"
                label="组织名称"
                min-width="200"
                show-overflow-tooltip
              />
              <el-table-column
                prop="leader"
                label="负责人"
                width="140"
              >
                <template #default="{ row }">
                  {{ row.leader || '-' }}
                </template>
              </el-table-column>
              <el-table-column
                prop="phone"
                label="联系电话"
                width="160"
              >
                <template #default="{ row }">
                  {{ row.phone || '-' }}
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
                width="100"
                align="center"
              >
                <template #default="{ row }">
                  <el-button
                    link
                    class="op-edit"
                    @click="selectNode(row)"
                  >
                    查看
                  </el-button>
                </template>
              </el-table-column>
              <template #empty>
                <EmptyState
                  title="暂无下级单位"
                  description="该单位下还没有子组织。"
                />
              </template>
            </el-table>
          </div>
        </template>
      </section>
    </section>

    <!-- 组织表单（Figma 88:2，保存接口待接入） -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogMode === 'edit' ? '编辑组织' : '新增组织'"
      width="560px"
      top="6vh"
      :close-on-click-modal="false"
    >
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="组织保存接口待接入，本表单用于核对字段与交互，确定按钮暂不可用。"
      />
      <el-form
        :model="deptForm"
        label-width="88px"
        class="dept-form"
        @submit.prevent
      >
        <el-form-item label="上级组织">
          <el-tree-select
            v-model="deptForm.parentId"
            :data="tree"
            :props="{ label: 'deptName', value: 'id', children: 'children' }"
            placeholder="0 表示顶级组织"
            clearable
            check-strictly
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="组织名称">
          <el-input
            v-model="deptForm.deptName"
            maxlength="32"
            placeholder="请输入组织名称"
          />
        </el-form-item>
        <el-form-item label="组织编码">
          <el-input
            v-model="deptForm.deptCode"
            maxlength="32"
            placeholder="如 DEPT_RD"
          />
        </el-form-item>
        <el-form-item label="负责人">
          <el-input
            v-model="deptForm.leader"
            maxlength="32"
            placeholder="请输入负责人姓名"
          />
        </el-form-item>
        <el-form-item label="联系电话">
          <el-input
            v-model="deptForm.phone"
            maxlength="11"
            placeholder="11 位手机号，可留空"
          />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number
            v-model="deptForm.sortOrder"
            :min="0"
            :max="9999"
            controls-position="right"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="deptForm.status">
            <el-radio :value="1">
              正常
            </el-radio>
            <el-radio :value="0">
              禁用
            </el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="描述">
          <el-input
            v-model="deptForm.description"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="描述该单位的职责范围（≤500 字）"
          />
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
import { computed, onMounted, reactive, ref } from 'vue'
import { Delete, Edit, MagicStick, OfficeBuilding, Plus, Search } from '@element-plus/icons-vue'
import { AiAskBar, EmptyState, PageHeader, StatusTag } from '@web/shared/src'
import { getDeptTree } from '../api/admin'

const statusMap = {
  1: { label: '正常', tone: 'success' },
  0: { label: '禁用', tone: 'neutral' }
}

const treeRef = ref(null)
const tree = ref([])
const loading = ref(false)
const loadError = ref('')
const keyword = ref('')
const selected = ref(null)
let seq = 0

async function refresh() {
  const current = ++seq
  loadError.value = ''
  loading.value = true
  try {
    const res = await getDeptTree()
    if (current !== seq) return
    tree.value = res?.data || []
    if (selected.value) {
      selected.value = findNode(tree.value, selected.value.id) || null
    }
  } catch (error) {
    if (current === seq) loadError.value = error?.message || '组织树加载失败，请重试'
  } finally {
    if (current === seq) loading.value = false
  }
}

function findNode(nodes, id) {
  for (const node of nodes) {
    if (String(node.id) === String(id)) return node
    if (node.children?.length) {
      const hit = findNode(node.children, id)
      if (hit) return hit
    }
  }
  return null
}

function filterTree(nodes, kw) {
  if (!kw) return nodes
  return nodes.reduce((acc, node) => {
    const children = node.children?.length ? filterTree(node.children, kw) : []
    const hit = String(node.deptName || '').toLowerCase().includes(kw) || String(node.leader || '').toLowerCase().includes(kw)
    if (hit) acc.push(node)
    else if (children.length) acc.push({ ...node, children })
    return acc
  }, [])
}

const filteredTree = computed(() => filterTree(tree.value, keyword.value.trim().toLowerCase()))

const children = computed(() => selected.value?.children || [])

function filterNode(value, data) {
  if (!value) return true
  return String(data.deptName || '').toLowerCase().includes(value.toLowerCase())
}

function isRoot(row) {
  return !row?.parentId || String(row.parentId) === '0'
}

function parentName(row) {
  if (!row || isRoot(row)) return '-'
  return findNode(tree.value, row.parentId)?.deptName || '-'
}

function selectNode(data) {
  selected.value = findNode(tree.value, data.id) || data
  treeRef.value?.setCurrentKey(selected.value.id)
}

function focusAi() {
  document.querySelector('.ai-ask input')?.focus()
}

onMounted(() => refresh())

const dialogVisible = ref(false)
const dialogMode = ref('create')
const deptForm = reactive(emptyDept())

function emptyDept() {
  return {
    id: '',
    parentId: '0',
    deptName: '',
    deptCode: '',
    leader: '',
    phone: '',
    sortOrder: 0,
    status: 1,
    description: ''
  }
}

function openCreate(parent) {
  dialogMode.value = 'create'
  Object.assign(deptForm, emptyDept(), {
    parentId: parent ? String(parent.id) : '0'
  })
  dialogVisible.value = true
}

function openEdit(row) {
  dialogMode.value = 'edit'
  Object.assign(deptForm, emptyDept(), {
    id: row.id,
    parentId: String(row.parentId ?? '0'),
    deptName: row.deptName || '',
    deptCode: row.deptCode || '',
    leader: row.leader || '',
    phone: row.phone || '',
    sortOrder: Number(row.sortOrder ?? 0),
    status: Number(row.status ?? 1),
    description: row.description || ''
  })
  dialogVisible.value = true
}
</script>

<style scoped>
/* Figma 52:2 几何：页头 68 / AI 栏 72 / 容器 y=180 h=646（左 548 + 右 1060，gap 0） */
.dept-page {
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

.dept-grid {
  display: grid;
  grid-template-columns: 536px minmax(0, 1fr);
  gap: 12px;
  min-height: 646px;
}

.dept-tree-card {
  padding: 16px;
  border-radius: 12px;
}

.dept-detail-card {
  padding: 20px;
  border-radius: 12px;
}

.dept-tree-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 32px;
}

.panel-title {
  font-size: 16px;
  line-height: 24px;
  font-weight: 400;
  color: var(--ink-700);
}

.dept-tree-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.tb-btn {
  height: 32px;
}

.tb-btn--102 {
  min-width: 102px;
}

.tb-btn--104 {
  min-width: 104px;
}

.dept-search {
  margin: 12px 0;
}

.dept-search :deep(.el-input__wrapper) {
  height: 32px;
  border-radius: 4px;
}

.dept-tree {
  min-height: 320px;
  background: transparent;
}

.dept-tree :deep(.el-tree-node__content) {
  height: 26px;
  border-radius: 6px;
}

.dept-node {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  font-size: 14px;
  color: var(--ink-700);
}

.dept-node__name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dept-node__leader {
  font-size: 12px;
  color: var(--ink-400);
}

.dept-detail-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.dept-detail-title h2 {
  margin: 0;
  font-size: 18px;
  line-height: 26px;
  font-weight: 600;
  color: var(--ink-900);
}

.dept-detail-title p {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 18px;
  color: var(--ink-400);
}

.dept-detail-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.dept-desc {
  margin-bottom: 20px;
}

.dept-children__head {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.dept-children__count {
  font-size: 12px;
  color: var(--ink-400);
}

.dept-children__table :deep(.el-table .el-table__cell) {
  padding: 8px 0;
}

.dept-children__table :deep(.el-table .cell) {
  padding-left: 8px;
  padding-right: 8px;
}

.dept-children__table :deep(.el-table td.el-table__cell .cell) {
  color: #13293d;
}

.dept-page :deep(.status-tag) {
  height: 24px;
  padding: 0 9px;
  gap: 0;
  font-size: 12px;
  font-weight: 400;
  line-height: 12px;
  border: 1px solid var(--border-default);
  border-radius: 4px;
}

.dept-page :deep(.status-tag .dot) {
  display: none;
}

.op-edit {
  color: var(--brand-600);
}

.skeleton-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 8px 0;
}

.skeleton-row {
  height: 26px;
  border-radius: var(--radius-sm);
}

.dept-form {
  margin-top: 12px;
}

@media (width <= 1280px) {
  .dept-grid {
    grid-template-columns: 380px minmax(0, 1fr);
  }
}

@media (width <= 900px) {
  .dept-grid {
    grid-template-columns: 1fr;
  }

  .dept-tree-card,
  .dept-detail-card {
    border-radius: 12px;
    border-left: 1px solid var(--border-strong);
  }
}
</style>
