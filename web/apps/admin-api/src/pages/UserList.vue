<!-- @AI-GEN:2026-11-23 [R2] by [Codex] vue_developer - 用户管理：按 Figma 47:2 重建（无 KPI 卡，AI 栏 + 提示行 + 筛选 + 工具条 + 表格） -->
<template>
  <div class="page-shell user-page">
    <PageHeader
      title="用户管理"
      subtitle="统一管理企业账号、角色与组织归属"
      :breadcrumb="['系统管理', '用户管理']"
    >
      <template #actions>
        <el-button
          class="header-ai-btn"
          @click="refresh()"
        >
          <el-icon :size="16">
            <MagicStick />
          </el-icon>
          <span>AI 管理助手</span>
        </el-button>
      </template>
    </PageHeader>

    <AiAskBar placeholder="例如：查找未分配角色的用户" />

    <p class="scroll-hint">
      表格支持横向滚动，查看完整字段与操作
    </p>

    <FilterBar
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
    >
      <el-form-item label="用户名">
        <el-input
          v-model="query.keyword"
          placeholder="请输入用户名"
          clearable
          aria-label="用户名筛选"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="状态">
        <el-select
          v-model="query.status"
          placeholder="请选择"
          clearable
          aria-label="状态筛选"
        >
          <el-option
            label="正常"
            :value="1"
          />
          <el-option
            label="停用"
            :value="0"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="单位">
        <el-tree-select
          v-model="query.departmentId"
          :data="deptTree"
          :props="deptTreeProps"
          placeholder="请选择单位"
          clearable
          check-strictly
          aria-label="单位筛选"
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
          新增用户
        </el-button>
        <el-button
          :icon="Upload"
          class="tb-btn"
          :loading="importing"
          :disabled="importing"
          @click="openImport"
        >
          批量导入
        </el-button>
        <el-button
          :icon="Download"
          class="tb-btn"
          :loading="templateLoading"
          @click="downloadTemplate"
        >
          下载模板
        </el-button>
        <el-button
          :icon="Download"
          class="tb-btn"
          :loading="exporting"
          :disabled="exporting"
          @click="exportList"
        >
          导出
        </el-button>
      </div>

      <div
        v-if="loading && !list.length"
        class="skeleton-list"
        aria-busy="true"
        aria-label="用户列表加载中"
      >
        <div
          v-for="i in 6"
          :key="i"
          class="skeleton-row shimmer"
        />
      </div>

      <template v-else>
        <el-table
          ref="tableRef"
          v-loading="loading"
          :data="list"
          row-key="id"
          class="table-stagger"
          @selection-change="onSelectionChange"
        >
          <el-table-column
            type="selection"
            width="46"
          />
          <el-table-column
            prop="username"
            label="用户名"
            width="120"
            show-overflow-tooltip
          />
          <el-table-column
            prop="realName"
            label="真实姓名"
            width="120"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ row.realName || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="phone"
            label="手机号"
            width="130"
          >
            <template #default="{ row }">
              {{ row.phone || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="email"
            label="邮箱"
            width="180"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ row.email || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="gender"
            label="性别"
            width="80"
          >
            <template #default="{ row }">
              {{ genderText(row.gender) }}
            </template>
          </el-table-column>
          <el-table-column
            prop="roleNames"
            label="角色"
            width="160"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ row.roleNames || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="roleGroup"
            label="角色组"
            width="140"
          >
            <template #default="{ row }">
              {{ row.roleGroup || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="departmentName"
            label="单位"
            width="120"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ row.departmentName || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="post"
            label="岗位"
            width="120"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ row.post || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            prop="status"
            label="状态"
            width="90"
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
            prop="lastLoginTime"
            label="最后登录时间"
            width="170"
            sortable
            align="center"
          >
            <template #default="{ row }">
              {{ formatDateTime(row.lastLoginTime) }}
            </template>
          </el-table-column>
          <el-table-column
            prop="createTime"
            label="创建时间"
            width="170"
            sortable
            align="center"
          >
            <template #default="{ row }">
              {{ formatDateTime(row.createTime) }}
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="340"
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
                  @click="removeUser(row)"
                >
                  删除
                </el-button>
                <el-button
                  v-if="canReset"
                  link
                  :disabled="isBusy(row.id)"
                  @click="openResetPassword(row)"
                >
                  重置密码
                </el-button>
                <el-button
                  v-if="canStatus"
                  link
                  :class="Number(row.status) === 1 ? 'op-warn' : 'op-edit'"
                  :loading="busy.id === row.id && busy.action === 'status'"
                  :disabled="isBusy(row.id)"
                  @click="toggleStatus(row)"
                >
                  {{ Number(row.status) === 1 ? '禁用' : '启用' }}
                </el-button>
              </div>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              title="暂无用户"
              description="调整筛选条件，或先新增一个用户。"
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

    <!-- 新增 / 编辑用户 -->
    <el-dialog
      v-model="formVisible"
      :title="isEdit ? '编辑用户' : '新增用户'"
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
            label="用户名"
            prop="username"
          >
            <el-input
              v-model="form.username"
              maxlength="32"
              :disabled="isEdit"
              placeholder="3-32 位，字母开头"
            />
          </el-form-item>
          <el-form-item
            v-if="!isEdit"
            label="初始密码"
            prop="password"
          >
            <el-input
              v-model="form.password"
              type="password"
              show-password
              maxlength="32"
              placeholder="8-32 位，需包含大小写字母、数字和特殊字符"
            />
          </el-form-item>
          <el-form-item
            label="姓名"
            prop="realName"
          >
            <el-input
              v-model="form.realName"
              maxlength="32"
              placeholder="请输入真实姓名（≤32 字）"
            />
          </el-form-item>
          <el-form-item
            label="手机号"
            prop="phone"
          >
            <el-input
              v-model="form.phone"
              maxlength="11"
              placeholder="11 位手机号，可留空"
            />
          </el-form-item>
          <el-form-item
            label="邮箱"
            prop="email"
          >
            <el-input
              v-model="form.email"
              maxlength="64"
              placeholder="name@example.com，可留空"
            />
          </el-form-item>
          <el-form-item
            label="组织"
            prop="departmentId"
          >
            <el-tree-select
              v-model="form.departmentId"
              :data="deptTree"
              :props="deptTreeProps"
              placeholder="请选择所属组织"
              clearable
              check-strictly
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item
            label="角色"
            prop="roleIds"
          >
            <el-select
              v-model="form.roleIds"
              multiple
              placeholder="请选择角色"
              style="width: 100%"
            >
              <el-option
                v-for="role in roleOptions"
                :key="role.id"
                :label="role.roleName"
                :value="String(role.id)"
              />
            </el-select>
          </el-form-item>
          <el-form-item
            label="岗位"
            prop="post"
          >
            <el-select
              v-model="form.post"
              filterable
              allow-create
              default-first-option
              placeholder="请选择或输入岗位"
              style="width: 100%"
            >
              <el-option
                v-for="item in postOptions"
                :key="item"
                :label="item"
                :value="item"
              />
            </el-select>
          </el-form-item>
          <el-form-item
            v-if="isEdit"
            label="状态"
            prop="status"
          >
            <el-radio-group v-model="form.status">
              <el-radio :value="1">
                启用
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

    <!-- 重置密码 -->
    <el-dialog
      v-model="pwdVisible"
      title="重置密码"
      width="480px"
      top="8vh"
      :close-on-click-modal="false"
    >
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        :title="'将为用户「' + (pwdTarget.realName || pwdTarget.username || '') + '」生成 12 位强随机密码，旧密码立即失效。'"
      />
      <p class="pwd-hint">
        新密码由服务端生成并仅返回一次，重置后该用户的全部登录会话立即失效。
      </p>
      <template #footer>
        <el-button
          :disabled="pwdSubmitting"
          @click="pwdVisible = false"
        >
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="pwdSubmitting"
          @click="submitPassword"
        >
          生成并重置
        </el-button>
      </template>
    </el-dialog>

    <!-- 重置密码结果（一次性展示） -->
    <el-dialog
      v-model="pwdResultVisible"
      title="密码重置成功"
      width="480px"
      top="8vh"
      :close-on-click-modal="false"
      @closed="pwdResult = ''"
    >
      <el-alert
        v-if="pwdResult"
        type="success"
        :closable="false"
        show-icon
        title="请立即复制并通过安全渠道转交用户，关闭后无法再次查看。"
      />
      <el-alert
        v-else
        type="warning"
        :closable="false"
        show-icon
        title="密码已重置，但服务端未返回明文密码，请按后端契约确认一次性密码的下发方式。"
      />
      <div class="pwd-result">
        <span class="mono">{{ pwdResult || '（未返回）' }}</span>
      </div>
      <template #footer>
        <el-button @click="copyGeneratedPassword">
          复制密码
        </el-button>
        <el-button
          type="primary"
          @click="pwdResultVisible = false"
        >
          我已保存
        </el-button>
      </template>
    </el-dialog>

    <!-- 批量导入用户 -->
    <el-dialog
      v-model="importVisible"
      title="批量导入用户"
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
            prop="username"
            label="用户名"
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

    <!-- 用户详情（只读） -->
    <el-dialog
      v-model="detailVisible"
      title="用户详情"
      width="560px"
      top="8vh"
    >
      <div
        v-if="detailLoading"
        class="detail-loading"
        aria-busy="true"
      >
        <div
          v-for="n in 4"
          :key="n"
          class="skeleton-row shimmer"
        />
      </div>
      <el-alert
        v-else-if="detailError"
        type="error"
        :title="detailError"
        show-icon
        :closable="false"
      >
        <template #default>
          <el-button
            link
            type="primary"
            @click="retryDetail"
          >
            重试
          </el-button>
        </template>
      </el-alert>
      <el-descriptions
        v-else-if="detail"
        :column="2"
        border
      >
        <el-descriptions-item label="用户名">
          {{ detail.username || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="真实姓名">
          {{ detail.realName || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="手机号">
          {{ detail.phone || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="邮箱">
          {{ detail.email || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="性别">
          {{ genderText(detail.gender) }}
        </el-descriptions-item>
        <el-descriptions-item label="状态">
          <StatusTag
            :value="detail.status"
            :map="statusMap"
          />
        </el-descriptions-item>
        <el-descriptions-item label="角色">
          {{ detail.roleNames || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="角色组">
          {{ detail.roleGroup || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="单位">
          {{ detail.departmentName || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="岗位">
          {{ detail.post || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="最后登录时间">
          {{ formatDateTime(detail.lastLoginTime) }}
        </el-descriptions-item>
        <el-descriptions-item label="创建时间">
          {{ formatDateTime(detail.createTime) }}
        </el-descriptions-item>
      </el-descriptions>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Download, MagicStick, Plus, Upload } from '@element-plus/icons-vue'
import { AiAskBar, EmptyState, FilterBar, PageHeader, StatusTag, formatDateTime, hasPermission, useTablePage } from '@web/shared/src'
import {
  createUser,
  deleteUser,
  downloadUserTemplate,
  exportUsers,
  getDeptTree,
  getRoleList,
  getUserVO,
  getUserPage,
  importUsers,
  resetUserPassword,
  updateUser,
  updateUserStatus
} from '../api/admin'

const deptTreeProps = { label: 'deptName', value: 'id', children: 'children' }
const postOptions = ['平台架构师', '前端工程师', '后端工程师', '数据分析师', '安全工程师', '产品经理', '运维工程师', '测试工程师']

const statusMap = {
  1: { label: '正常', tone: 'success' },
  0: { label: '停用', tone: 'neutral' }
}

function genderText(value) {
  if (value === 1 || value === '1' || value === '男') return '男'
  if (value === 2 || value === '2' || value === '女') return '女'
  if (value === 0 || value === '0' || value === '未知') return '未知'
  return '-'
}

const canAdd = computed(() => hasPermission('user:add'))
const canEdit = computed(() => hasPermission('user:edit'))
const canDelete = computed(() => hasPermission('user:delete'))
const canStatus = computed(() => hasPermission('user:status'))
const canReset = computed(() => hasPermission('user:reset-password'))

const loadError = ref('')
const deptTree = ref([])
const roleOptions = ref([])
const tableRef = ref(null)
const selectedRows = ref([])

function onSelectionChange(rows) {
  selectedRows.value = rows || []
}

// 请求序号：快速切换筛选时丢弃过期响应，避免旧数据覆盖新状态
let seq = 0
const STALE = Symbol('stale')

async function loadUsers(params) {
  const current = ++seq
  const res = await getUserPage(params)
  if (current !== seq) throw STALE
  return res
}

const { loading, list, total, query, load } = useTablePage(
  loadUsers,
  { keyword: '', status: '', departmentId: '' },
  { immediate: false }
)

async function refresh(resetPage = false) {
  loadError.value = ''
  try {
    await load(resetPage)
  } catch (error) {
    if (error !== STALE) loadError.value = error?.message || '用户列表加载失败，请重试'
  }
}

function handleSearch() {
  refresh(true)
}

function handleReset() {
  query.keyword = ''
  query.status = ''
  query.departmentId = ''
  refresh(true)
}

async function loadOptions() {
  const [deptRes, roleRes] = await Promise.allSettled([getDeptTree(), getRoleList()])
  if (deptRes.status === 'fulfilled') deptTree.value = deptRes.value?.data || []
  if (roleRes.status === 'fulfilled') roleOptions.value = roleRes.value?.data || []
}

onMounted(() => {
  refresh()
  loadOptions()
})

/* ---------- 行操作 ---------- */
const busy = reactive({ id: '', action: '' })
function isBusy(id) {
  return Boolean(busy.id) && busy.id === id
}

async function toggleStatus(row) {
  const next = Number(row.status) === 1 ? 0 : 1
  const label = next === 1 ? '启用' : '停用'
  const tip = next === 0 ? '停用后该账号将无法登录，已登录会话在令牌过期后失效。' : '启用后该账号可恢复登录。'
  const ok = await ElMessageBox.confirm('确认' + label + '用户「' + (row.realName || row.username) + '」？' + tip, label + '确认', {
    type: next === 0 ? 'warning' : 'info',
    confirmButtonText: '确认' + label,
    cancelButtonText: '取消'
  }).then(() => true).catch(() => false)
  if (!ok) return
  busy.id = row.id
  busy.action = 'status'
  try {
    await updateUserStatus(row.id, next)
    ElMessage.success('已' + label + '用户「' + (row.realName || row.username) + '」')
    await refresh()
  } catch {
    // 失败提示由请求层统一展示，列表状态保持不变
  } finally {
    busy.id = ''
    busy.action = ''
  }
}

async function removeUser(row) {
  const ok = await ElMessageBox.confirm(
    '删除用户「' + (row.realName || row.username) + '」后，该账号的登录与授权立即失效，操作不可撤销。',
    '删除用户',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
  ).then(() => true).catch(() => false)
  if (!ok) return
  busy.id = row.id
  busy.action = 'delete'
  try {
    await deleteUser(row.id)
    ElMessage.success('用户已删除')
    await refresh()
  } catch {
    // 失败提示由请求层统一展示
  } finally {
    busy.id = ''
    busy.action = ''
  }
}

/* ---------- 新增 / 编辑 ---------- */
const formVisible = ref(false)
const isEdit = ref(false)
const submitting = ref(false)
const formRef = ref(null)
const form = reactive(emptyForm())
let formSnapshot = ''

function emptyForm() {
  return {
    id: '',
    username: '',
    password: '',
    realName: '',
    phone: '',
    email: '',
    departmentId: '',
    roleIds: [],
    post: '',
    status: 1
  }
}

const formRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { pattern: /^[a-zA-Z][a-zA-Z0-9_]{2,31}$/, message: '3-32 位，字母开头，仅允许字母、数字、下划线', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入初始密码', trigger: 'blur' },
    { min: 8, max: 32, message: '密码长度 8-32 位', trigger: 'blur' },
    { pattern: /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[@$!%*?&#^()_+\-=[\]{};':"\\|,.<>/]).{8,}$/, message: '需包含大写字母、小写字母、数字和特殊字符', trigger: 'blur' }
  ],
  realName: [
    { required: true, message: '请输入真实姓名', trigger: 'blur' },
    { max: 32, message: '姓名长度不能超过 32 个字符', trigger: 'blur' }
  ],
  phone: [{ pattern: /^1[3-9]\d{9}$/, message: '请输入 11 位有效手机号', trigger: 'blur' }],
  email: [
    { type: 'email', message: '请输入有效邮箱地址', trigger: 'blur' },
    { max: 64, message: '邮箱长度不能超过 64 个字符', trigger: 'blur' }
  ],
  roleIds: [{ type: 'array', required: true, message: '请至少选择一个角色', trigger: 'change' }]
}

function openCreate() {
  isEdit.value = false
  Object.assign(form, emptyForm())
  formVisible.value = true
  formSnapshot = JSON.stringify(form)
}

async function openEdit(row) {
  isEdit.value = true
  Object.assign(form, emptyForm(), {
    id: row.id,
    username: row.username || '',
    realName: row.realName || '',
    phone: row.phone && !String(row.phone).includes('*') ? row.phone : '',
    email: row.email || '',
    departmentId: row.departmentId ? String(row.departmentId) : '',
    roleIds: String(row.roleIds || '').split(',').filter(Boolean),
    post: row.post || '',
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
      username: form.username,
      realName: form.realName,
      phone: form.phone,
      email: form.email,
      departmentId: form.departmentId ? Number(form.departmentId) : null,
      // 后端 roleIds 为逗号分隔字符串（SysUserCreateRequest/UpdateRequest）
      roleIds: form.roleIds.map(String).join(','),
      post: form.post,
      status: form.status
    }
    if (isEdit.value) {
      await updateUser(form.id, payload)
      ElMessage.success('用户已更新')
    } else {
      await createUser({ ...payload, password: form.password })
      ElMessage.success('用户已创建')
    }
    formVisible.value = false
    await refresh()
  } catch {
    // 失败提示由请求层统一展示，保留已填内容
  } finally {
    submitting.value = false
  }
}

/* ---------- 重置密码 ---------- */
const pwdVisible = ref(false)
const pwdSubmitting = ref(false)
const pwdTarget = reactive({ id: '', username: '', realName: '' })
const pwdResultVisible = ref(false)
const pwdResult = ref('')

function openResetPassword(row) {
  Object.assign(pwdTarget, { id: row.id, username: row.username, realName: row.realName })
  pwdVisible.value = true
}

async function submitPassword() {
  if (pwdSubmitting.value) return
  pwdSubmitting.value = true
  try {
    // 后端系统生成密码：请求体只传 id，明文仅在本响应返回一次
    const res = await resetUserPassword(pwdTarget.id)
    pwdResult.value = res?.data || ''
    pwdVisible.value = false
    pwdResultVisible.value = true
  } catch {
    // 失败提示由请求层统一展示，保留弹窗供重试
  } finally {
    pwdSubmitting.value = false
  }
}

async function copyGeneratedPassword() {
  if (!pwdResult.value) return
  try {
    await navigator.clipboard.writeText(pwdResult.value)
    ElMessage.success('已复制到剪贴板')
  } catch {
    ElMessage.warning('复制失败，请手动选择密码复制')
  }
}

/* ---------- 批量导入 / 模板 / 导出 ---------- */
const importing = ref(false)
const templateLoading = ref(false)
const exporting = ref(false)
const importVisible = ref(false)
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
    const blob = await downloadUserTemplate()
    saveBlob(blob, '用户导入模板.xlsx')
    ElMessage.success('导入模板已下载')
  } catch {
    // 失败提示由请求层统一展示
  } finally {
    templateLoading.value = false
  }
}

async function submitImport() {
  if (importing.value || !importFile.value) return
  importing.value = true
  try {
    const formData = new FormData()
    formData.append('file', importFile.value)
    const res = await importUsers(formData)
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

async function exportList() {
  if (exporting.value) return
  const ids = selectedRows.value.map((row) => row.id)
  const payload = {
    ids: ids.length ? ids : null,
    username: query.keyword || '',
    keyword: query.keyword || '',
    status: query.status === '' || query.status === undefined || query.status === null ? null : Number(query.status),
    departmentId: query.departmentId ? Number(query.departmentId) : null
  }
  exporting.value = true
  try {
    const blob = await exportUsers(payload)
    const json = await readJsonBlob(blob)
    if (json) {
      const info = json.data || {}
      ElMessage.info(
        info.fileName
          ? '导出任务已生成：' + info.fileName + '（任务 ' + (info.taskId ?? '-') + '）'
          : json.message || '导出任务已生成，请稍后在下载中心查看'
      )
      return
    }
    saveBlob(blob, '用户列表_' + formatDateTime(new Date()).replace(/[- :]/g, '') + '.xlsx')
    ElMessage.success(ids.length ? '已导出勾选的 ' + ids.length + ' 个用户' : '已按当前筛选条件导出用户')
  } catch {
    // 失败提示由请求层统一展示
  } finally {
    exporting.value = false
  }
}

// 兼容本地 Mock / 网关把 JSON 任务信息当二进制返回的情况，避免下载出伪 xlsx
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

/* ---------- 用户详情（只读） ---------- */
const detailVisible = ref(false)
const detailLoading = ref(false)
const detailError = ref('')
const detail = ref(null)
const detailTarget = ref(null)
let detailSeq = 0

async function openDetail(row) {
  detailTarget.value = row
  detail.value = row
  detailError.value = ''
  detailVisible.value = true
  const seq = ++detailSeq
  detailLoading.value = true
  try {
    const res = await getUserVO(row.id)
    if (seq === detailSeq) detail.value = res?.data ?? row
  } catch (error) {
    if (seq === detailSeq) detailError.value = error?.message || '详情加载失败，请重试'
  } finally {
    if (seq === detailSeq) detailLoading.value = false
  }
}

function retryDetail() {
  if (detailTarget.value) openDetail(detailTarget.value)
}
</script>

<style scoped>
/* Figma 47:2 几何：页头 68 / AI 栏 72 / 提示行 18 / 筛选卡 68 / 表格卡 562，块间距 20 */
.user-page {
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

.user-page :deep(.filter-bar__fields .el-input) {
  width: 214px;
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

.op-warn {
  color: var(--warning-strong);
}

.op-more {
  color: var(--ink-500);
}

.danger-item {
  color: var(--danger-strong);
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

.detail-loading {
  display: flex;
  flex-direction: column;
  gap: 10px;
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

.pwd-form {
  margin-top: 16px;
}

.pwd-hint {
  margin: 12px 0 0;
  font-size: 12px;
  line-height: 20px;
  color: var(--ink-500);
}

.pwd-result {
  margin-top: 16px;
  padding: 12px 16px;
  font-size: 18px;
  letter-spacing: 1px;
  color: var(--ink-900);
  background: var(--surface-sunken);
  border: 1px dashed var(--border-strong);
  border-radius: 6px;
  user-select: all;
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

@media (width <= 900px) {
  .table-toolbar {
    flex-wrap: wrap;
  }
}
</style>

