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
            <el-button
              class="tb-btn tb-btn--102"
              :icon="Upload"
              :loading="importing"
              :disabled="importing"
              @click="openImport"
            >
              批量导入
            </el-button>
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
              <el-button
                :icon="Delete"
                :loading="deleting"
                :disabled="deleting"
                @click="removeSelected"
              >
                删除
              </el-button>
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

    <!-- 组织表单（Figma 88:2） -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogMode === 'edit' ? '编辑组织' : '新增组织'"
      width="560px"
      top="6vh"
      :close-on-click-modal="false"
      :before-close="handleDialogClose"
      @closed="resetForm"
    >
      <el-form
        ref="formRef"
        :model="deptForm"
        :rules="formRules"
        label-width="88px"
        class="dept-form"
        @submit.prevent
      >
        <el-form-item
          label="上级组织"
          prop="parentId"
        >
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
        <el-form-item
          label="组织名称"
          prop="deptName"
        >
          <el-input
            v-model="deptForm.deptName"
            maxlength="100"
            show-word-limit
            placeholder="请输入组织名称"
          />
        </el-form-item>
        <el-form-item
          label="组织编码"
          prop="deptCode"
        >
          <el-input
            v-model="deptForm.deptCode"
            maxlength="50"
            placeholder="如 DEPT_RD"
          />
        </el-form-item>
        <el-form-item
          label="负责人"
          prop="leader"
        >
          <el-input
            v-model="deptForm.leader"
            maxlength="50"
            placeholder="请输入负责人姓名"
          />
        </el-form-item>
        <el-form-item
          label="联系电话"
          prop="phone"
        >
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
            placeholder="描述该单位的职责范围（≤500 字，当前后端未提供该字段，不落库）"
          />
        </el-form-item>
      </el-form>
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

    <!-- 组织批量导入 -->
    <el-dialog
      v-model="importVisible"
      title="批量导入组织"
      width="600px"
      top="8vh"
      :close-on-click-modal="false"
      :before-close="handleImportClose"
      @closed="resetImport"
    >
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="支持 .xlsx / .xls，先下载模板按列填写；导入结果按行反馈，失败行可修正后重新导入。"
      />
      <div class="import-toolbar">
        <el-button
          :icon="Download"
          :loading="templateLoading"
          @click="downloadTemplate"
        >
          下载导入模板
        </el-button>
        <el-upload
          v-model:file-list="importFileList"
          :auto-upload="false"
          :limit="1"
          accept=".xlsx,.xls"
          :on-change="onImportFileChange"
          :on-remove="onImportFileRemove"
          :on-exceed="onImportExceed"
        >
          <el-button :icon="Upload">
            选择 Excel 文件
          </el-button>
        </el-upload>
      </div>
      <div
        v-if="importResult"
        class="import-result"
      >
        <p class="import-result__summary">
          共 {{ importResult.total ?? 0 }} 行，成功 {{ importResult.success ?? 0 }} 行，失败 {{ importResult.fail ?? 0 }} 行。
        </p>
        <el-table
          v-if="importResult.errors?.length"
          :data="importResult.errors"
          size="small"
          max-height="240"
        >
          <el-table-column
            prop="row"
            label="行号"
            width="70"
          />
          <el-table-column
            prop="deptName"
            label="组织名称"
            min-width="140"
            show-overflow-tooltip
          />
          <el-table-column
            prop="reason"
            label="失败原因"
            min-width="200"
            show-overflow-tooltip
          />
        </el-table>
      </div>
      <template #footer>
        <el-button
          :disabled="importing"
          @click="importVisible = false"
        >
          关闭
        </el-button>
        <el-button
          type="primary"
          :loading="importing"
          :disabled="!importFile || importing"
          @click="submitImport"
        >
          开始导入
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, Download, Edit, MagicStick, OfficeBuilding, Plus, Search, Upload } from '@element-plus/icons-vue'
import { AiAskBar, EmptyState, PageHeader, StatusTag } from '@web/shared/src'
import { createDept, deleteDept, downloadDeptTemplate, getDeptTree, importDepts, updateDept } from '../api/admin'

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
    tree.value = normalizeTree(res?.data || [])
    if (selected.value) {
      selected.value = findNode(tree.value, selected.value.id) || null
    }
  } catch (error) {
    if (current === seq) loadError.value = error?.message || '组织树加载失败，请重试'
  } finally {
    if (current === seq) loading.value = false
  }
}

// 后端 /dept/tree 返回 name，mock 与早期页面使用 deptName；统一成页面字段，避免真实环境树空白
function normalizeTree(nodes) {
  return nodes.map((node) => ({
    ...node,
    deptName: node.deptName ?? node.name ?? '',
    children: node.children?.length ? normalizeTree(node.children) : []
  }))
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
const submitting = ref(false)
const formRef = ref(null)
const deptForm = reactive(emptyDept())
let formSnapshot = ''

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
  formSnapshot = JSON.stringify(deptForm)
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
  formSnapshot = JSON.stringify(deptForm)
}

const formRules = {
  deptName: [
    { required: true, message: '请输入组织名称', trigger: 'blur' },
    { max: 100, message: '组织名称不能超过 100 个字符', trigger: 'blur' }
  ],
  deptCode: [
    { pattern: /^[a-zA-Z][a-zA-Z0-9_-]{1,49}$/, message: '2-50 位，字母开头，仅允许字母、数字、下划线、连字符', trigger: 'blur' }
  ],
  leader: [{ max: 50, message: '负责人不能超过 50 个字符', trigger: 'blur' }],
  phone: [{ pattern: /^$|^1[3-9]\d{9}$/, message: '请输入 11 位有效手机号', trigger: 'blur' }]
}

function handleDialogClose(done) {
  if (submitting.value) return
  if (JSON.stringify(deptForm) === formSnapshot) {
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
  Object.assign(deptForm, emptyDept())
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
      parentId: Number(deptForm.parentId || 0),
      name: deptForm.deptName.trim(),
      deptCode: deptForm.deptCode.trim(),
      leader: deptForm.leader.trim(),
      phone: deptForm.phone.trim(),
      sortOrder: deptForm.sortOrder ?? 0,
      status: deptForm.status
    }
    if (dialogMode.value === 'edit') {
      await updateDept(deptForm.id, payload)
      ElMessage.success('组织已更新')
    } else {
      await createDept(payload)
      ElMessage.success('组织已创建')
    }
    dialogVisible.value = false
    await refresh()
  } catch {
    // 失败提示由请求层统一展示，保留已填内容供修正后重试
  } finally {
    submitting.value = false
  }
}

const deleting = ref(false)

async function removeSelected() {
  if (!selected.value || deleting.value) return
  const row = selected.value
  const childCount = row.children?.length || 0
  const extra = childCount ? '该组织下还有 ' + childCount + ' 个下级单位，需先删除下级。' : '删除后不可恢复。'
  const ok = await ElMessageBox.confirm(
    '确认删除组织「' + (row.deptName || '') + '」？' + extra,
    '删除组织',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
  ).then(() => true).catch(() => false)
  if (!ok) return
  deleting.value = true
  try {
    await deleteDept(row.id)
    ElMessage.success('组织已删除')
    selected.value = null
    await refresh()
  } catch {
    // 失败提示由请求层统一展示
  } finally {
    deleting.value = false
  }
}

/* ---------- 批量导入 ---------- */
const importVisible = ref(false)
const importing = ref(false)
const templateLoading = ref(false)
const importFile = ref(null)
const importFileList = ref([])
const importResult = ref(null)

function openImport() {
  importResult.value = null
  importVisible.value = true
}

function onImportFileChange(uploadFile) {
  importFile.value = uploadFile?.raw || null
  importFileList.value = uploadFile ? [uploadFile] : []
}

function onImportFileRemove() {
  importFile.value = null
  importFileList.value = []
}

function onImportExceed(files) {
  const file = files?.[0]
  if (!file) return
  importFile.value = file
  importFileList.value = [{ name: file.name, raw: file, uid: Date.now() }]
  ElMessage.info('已替换为本次选择的文件')
}

function handleImportClose(done) {
  if (importing.value) return
  done()
}

function resetImport() {
  importFile.value = null
  importFileList.value = []
  importResult.value = null
}

async function downloadTemplate() {
  if (templateLoading.value) return
  templateLoading.value = true
  try {
    const blob = await downloadDeptTemplate()
    const json = await readJsonBlob(blob)
    if (json) {
      ElMessage.warning(json.message || '导入模板暂不可下载，请稍后重试')
      return
    }
    saveBlob(blob, '部门导入模板.xlsx')
    ElMessage.success('导入模板已下载')
  } catch {
    // 失败提示由请求层统一展示
  } finally {
    templateLoading.value = false
  }
}

// 兼容本地 Mock / 网关把 JSON 错误或任务信息当二进制返回的情况，避免下载出伪 xlsx
async function readJsonBlob(blob) {
  if (!(blob instanceof Blob) || !/json/i.test(blob.type || '')) return null
  try {
    return JSON.parse(await blob.text())
  } catch {
    return {}
  }
}

function saveBlob(blob, filename) {
  const url = window.URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.URL.revokeObjectURL(url)
}

async function submitImport() {
  if (importing.value || !importFile.value) return
  importing.value = true
  try {
    const formData = new FormData()
    formData.append('file', importFile.value)
    const res = await importDepts(formData)
    importResult.value = res?.data || { total: 0, success: 0, fail: 0, errors: [] }
    await refresh()
    if (importResult.value.fail > 0) {
      ElMessage.warning('导入完成：成功 ' + importResult.value.success + ' 行，失败 ' + importResult.value.fail + ' 行')
    } else {
      ElMessage.success('导入完成：成功 ' + importResult.value.success + ' 行')
    }
  } catch {
    // 失败提示由请求层统一展示，保留已选文件供重试
  } finally {
    importing.value = false
  }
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

.import-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 16px;
}

.import-toolbar :deep(.el-upload) {
  display: inline-flex;
}

.import-result {
  margin-top: 16px;
}

.import-result__summary {
  margin: 0 0 8px;
  font-size: 13px;
  color: var(--ink-700);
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
