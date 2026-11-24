<!-- @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 通知渠道页：Figma 66:2；字段/交互对齐 V1 ChannelList（ADV-118） -->
<template>
  <div class="monitor-page">
    <section class="monitor-card monitor-tabs-card">
      <el-tabs
        v-model="activeTab"
        @tab-change="handleTabChange"
      >
        <el-tab-pane
          label="发送渠道"
          name="SEND"
        />
        <el-tab-pane
          label="接收渠道"
          name="RECEIVE"
        />
      </el-tabs>
      <div class="monitor-tabs-tip">
        {{ activeTab === 'SEND'
          ? '所有邮件统一使用这里配置的 SMTP 发件账号。'
          : '规则选择这里的接收渠道后，告警投递到该渠道配置的收件邮箱。' }}
      </div>
    </section>

    <section class="monitor-card monitor-table-card">
      <div class="monitor-toolbar">
        <el-button
          v-if="canAdd"
          type="primary"
          @click="openCreate"
        >
          <el-icon><Plus /></el-icon>
          <span>新建{{ activeTab === 'SEND' ? '发送' : '接收' }}渠道</span>
        </el-button>
      </div>

      <div class="monitor-table-wrap">
        <div
          v-if="loading && !list.length"
          class="monitor-skeleton"
          aria-label="渠道加载中"
        >
          <div
            v-for="index in 5"
            :key="index"
            class="monitor-skeleton__row"
          />
        </div>
        <el-table
          v-else
          v-loading="loading"
          :data="list"
          row-key="id"
          class="monitor-table"
          element-loading-text="加载中..."
        >
          <el-table-column
            prop="name"
            label="渠道名称"
            min-width="220"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span class="monitor-cell-strong">{{ row.name || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="类型"
            width="130"
          >
            <template #default="{ row }">
              <span
                class="pill"
                :class="`pill--${channelTypeTone(row.type)}`"
              >{{ channelTypeLabel(row.type) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="配置"
            min-width="260"
          >
            <template #default="{ row }">
              <el-tooltip
                :content="configSummary(row)"
                placement="top"
              >
                <span class="monitor-cell-muted">{{ hasConfig(row) ? '已配置' : '未配置' }}</span>
              </el-tooltip>
            </template>
          </el-table-column>
          <el-table-column
            label="状态"
            width="90"
            align="center"
          >
            <template #default="{ row }">
              <el-switch
                v-model="row.enabled"
                :active-value="1"
                :inactive-value="0"
                :disabled="!canToggle || (toggleLoading !== '' && toggleLoading !== row.id)"
                :loading="toggleLoading === row.id"
                @change="(value) => handleToggleEnabled(row, value)"
              />
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="300"
            fixed="right"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <el-button
                  v-if="canTest"
                  link
                  :loading="rowAction === `test:${row.id}`"
                  :disabled="Boolean(rowAction) && rowAction !== `test:${row.id}`"
                  @click="handleTest(row)"
                >
                  测试连接
                </el-button>
                <el-button
                  v-if="canEdit"
                  link
                  :disabled="Boolean(rowAction)"
                  @click="openEdit(row)"
                >
                  编辑
                </el-button>
                <el-button
                  v-if="canDelete"
                  link
                  class="is-danger"
                  :loading="rowAction === `del:${row.id}`"
                  :disabled="Boolean(rowAction) && rowAction !== `del:${row.id}`"
                  @click="handleDelete(row)"
                >
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              class="monitor-empty"
              :title="error ? '通知渠道加载失败' : '暂无通知渠道'"
              :description="error ? error : '新建发送或接收渠道后，监控规则即可绑定通知目标。'"
            >
              <el-button
                v-if="error"
                type="primary"
                plain
                @click="load()"
              >
                重新加载
              </el-button>
              <el-button
                v-else
                link
                type="primary"
                @click="openCreate"
              >
                新建渠道
              </el-button>
            </EmptyState>
          </template>
        </el-table>

        <div
          v-if="total > 0"
          class="monitor-pagination"
        >
          <el-pagination
            v-model:current-page="query.pageNum"
            v-model:page-size="query.pageSize"
            :page-sizes="[10, 20, 50, 100]"
            :total="total"
            layout="total, sizes, prev, pager, next, jumper"
            background
            @size-change="handleSizeChange"
            @current-change="handlePageChange"
          />
        </div>
      </div>
    </section>

    <el-dialog
      v-model="dialogVisible"
      class="monitor-dialog"
      :title="dialogTitle"
      width="600px"
      top="6vh"
      :close-on-click-modal="false"
      :before-close="handleDialogClose"
      @closed="handleDialogClosed"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-width="120px"
        @submit.prevent
      >
        <el-form-item
          label="渠道名称"
          prop="name"
        >
          <el-input
            v-model="form.name"
            placeholder="例如：生产环境短信通道"
            maxlength="100"
            show-word-limit
          />
        </el-form-item>
        <el-form-item
          label="渠道类型"
          prop="type"
        >
          <el-select
            v-model="form.type"
            style="width: 100%"
            @change="typeChange"
          >
            <el-option
              label="邮件"
              value="EMAIL"
            />
            <el-option
              label="阿里云短信"
              value="SMS"
            />
            <el-option
              label="系统消息"
              value="SYSTEM_MESSAGE"
            />
            <el-option
              label="Webhook"
              value="WEBHOOK"
            />
          </el-select>
        </el-form-item>

        <template v-if="form.type === 'SYSTEM_MESSAGE'">
          <div class="monitor-form-divider">
            <span>接收配置（接收人）</span>
          </div>
          <el-form-item
            label="接收人"
            prop="targetUserIds"
          >
            <el-select
              v-model="form.targetUserIds"
              multiple
              filterable
              placeholder="请选择接收告警的用户"
              style="width: 100%"
              :loading="userLoading"
            >
              <el-option
                v-for="user in userOptions"
                :key="String(user.id)"
                :label="`${user.realName || user.username}（${user.username}）`"
                :value="String(user.id)"
              />
            </el-select>
            <div class="monitor-form-tip">
              规则绑定此渠道后，告警会作为系统消息定向发给这里选择的每个用户；这些用户同时可在告警事件页看到系统预置告警。
            </div>
          </el-form-item>
        </template>

        <template v-if="form.type === 'SMS'">
          <el-form-item
            label="手机号"
            prop="phoneNumber"
          >
            <el-input
              v-model="form.phoneNumber"
              placeholder="多个手机号用英文逗号分隔"
            />
          </el-form-item>
          <el-form-item
            label="AccessKey ID"
            prop="accessKey"
          >
            <el-input
              v-model="form.accessKey"
              placeholder="阿里云 RAM AccessKey ID"
            />
          </el-form-item>
          <el-form-item
            label="AccessKey Secret"
            prop="secretKey"
          >
            <el-input
              v-model="form.secretKey"
              type="password"
              show-password
              placeholder="阿里云 RAM AccessKey Secret"
            />
          </el-form-item>
          <el-form-item
            label="短信签名"
            prop="signName"
          >
            <el-input
              v-model="form.signName"
              placeholder="阿里云审核通过的签名"
            />
          </el-form-item>
          <el-form-item
            label="短信模板编码"
            prop="templateCode"
          >
            <el-input
              v-model="form.templateCode"
              placeholder="例如 SMS_123456789"
            />
          </el-form-item>
          <el-form-item label="模板参数 JSON">
            <el-input
              v-model="form.templateParam"
              type="textarea"
              :rows="2"
              :placeholder="templateParamPlaceholder"
            />
          </el-form-item>
        </template>

        <template v-if="form.type === 'EMAIL' && form.channelRole === 'SEND'">
          <div class="monitor-form-divider">
            <span>发送配置（SMTP）</span>
          </div>
          <el-form-item
            label="SMTP 服务器"
            prop="smtpHost"
          >
            <el-input
              v-model="form.smtpHost"
              placeholder="例如 smtp.qq.com"
            />
          </el-form-item>
          <el-form-item
            label="SMTP 端口"
            prop="smtpPort"
          >
            <el-input-number
              v-model="form.smtpPort"
              :min="1"
              :max="65535"
              :precision="0"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item
            label="发件账号"
            prop="username"
          >
            <el-input
              v-model="form.username"
              placeholder="SMTP 登录账号"
              autocomplete="off"
            />
          </el-form-item>
          <el-form-item
            label="发件密码"
            prop="password"
          >
            <el-input
              v-model="form.password"
              type="password"
              show-password
              autocomplete="new-password"
              placeholder="邮箱授权码或 SMTP 密码"
            />
          </el-form-item>
        </template>

        <template v-if="form.type === 'EMAIL' && form.channelRole === 'RECEIVE'">
          <div class="monitor-form-divider">
            <span>接收配置（收件人）</span>
          </div>
          <el-form-item
            label="收件邮箱"
            prop="emails"
          >
            <el-input
              v-model="form.emails"
              type="textarea"
              :rows="4"
              placeholder="一个邮箱一行，可填写多个收件人"
            />
            <div class="monitor-form-tip">
              规则选择此接收渠道后，告警投递到这里配置的全部邮箱。
            </div>
          </el-form-item>
          <el-alert
            title="接收渠道只维护收件目标；SMTP 发件账号统一使用发送渠道中的配置。"
            type="info"
            :closable="false"
            show-icon
          />
        </template>

        <el-form-item
          v-if="form.type === 'WEBHOOK'"
          label="Webhook 地址"
          prop="webhookUrl"
        >
          <el-input
            v-model="form.webhookUrl"
            placeholder="https://qyapi.example.com/hook/alert"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="monitor-dialog-footer">
          <el-button @click="closeDialog">
            取消
          </el-button>
          <el-button
            type="primary"
            :loading="submitting"
            :disabled="submitting"
            @click="submitForm"
          >
            保存
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import '../styles/monitor.css'
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { EmptyState, hasPermission } from '@web/shared/src'
import {
  createChannel,
  deleteChannel,
  fetchAllPages,
  getChannelPage,
  getUserPage,
  testChannelConnection,
  toggleChannel,
  updateChannel
} from '../api/monitor'
import useMonitorTable from '../composables/useMonitorTable'
import {
  channelTypeLabel,
  channelTypeTone,
  emailListOf,
  isValidEmail,
  isValidPhoneList,
  maskConfig,
  normalizeChannel,
  parseChannelConfig
} from '../utils/monitor'

const canAdd = computed(() => hasPermission('monitor:channel:add'))
const canEdit = computed(() => hasPermission('monitor:channel:edit'))
const canDelete = computed(() => hasPermission('monitor:channel:delete'))
const canToggle = computed(() => hasPermission('monitor:channel:toggle'))
const canTest = computed(() => hasPermission('monitor:channel:test'))

const activeTab = ref('SEND')
const templateParamPlaceholder = '例如 {"ruleName":"订单监控","value":"120"}'

const { loading, list, total, query, error, load } = useMonitorTable(
  'monitor:channel:query',
  (params, config) => getChannelPage(params, config),
  { channelRole: 'SEND' },
  { pageSize: 10 }
)

function handleTabChange(value) {
  activeTab.value = value
  query.channelRole = value
  load(true)
}

function handlePageChange() {
  load()
}

function handleSizeChange() {
  load(true)
}

const dialogVisible = ref(false)
const dialogTitle = ref('')
const formRef = ref(null)
const submitting = ref(false)
const toggleLoading = ref('')
const rowAction = ref('')
const userOptions = ref([])
const userLoading = ref(false)
const snapshot = ref('')

function defaultForm() {
  return {
    id: null,
    name: '',
    type: 'EMAIL',
    webhookUrl: '',
    accessKey: '',
    secretKey: '',
    signName: '',
    phoneNumber: '',
    templateCode: '',
    templateParam: '{}',
    emails: '',
    smtpHost: '',
    smtpPort: 465,
    username: '',
    password: '',
    channelRole: 'SEND',
    targetUserIds: [],
    enabled: 1
  }
}

const form = reactive(defaultForm())

function validatePhone(_rule, value, callback) {
  if (form.type !== 'SMS') {
    callback()
    return
  }
  if (!isValidPhoneList(value)) {
    callback(new Error('请输入 11 位有效手机号，多个用英文逗号分隔'))
    return
  }
  callback()
}

function validateEmails(_rule, value, callback) {
  if (form.type !== 'EMAIL' || form.channelRole !== 'RECEIVE') {
    callback()
    return
  }
  const list = emailListOf(value)
  if (!list.length) {
    callback(new Error('请输入至少一个收件邮箱'))
    return
  }
  const invalid = list.find((email) => !isValidEmail(email))
  if (invalid) {
    callback(new Error(`邮箱格式不正确：${invalid}`))
    return
  }
  callback()
}

function validateSmtpHost(_rule, value, callback) {
  if (form.type !== 'EMAIL' || form.channelRole !== 'SEND') {
    callback()
    return
  }
  const host = String(value || '').trim()
  if (!/^(?=.{1,253}$)[a-zA-Z0-9](?:[a-zA-Z0-9.-]*[a-zA-Z0-9])?$/.test(host)) {
    callback(new Error('请输入 SMTP 主机名，不能包含协议与路径'))
    return
  }
  callback()
}

function validatePort(_rule, value, callback) {
  if (form.type !== 'EMAIL' || form.channelRole !== 'SEND') {
    callback()
    return
  }
  const port = Number(value)
  if (!Number.isInteger(port) || port < 1 || port > 65535) {
    callback(new Error('端口需为 1-65535 的整数'))
    return
  }
  callback()
}

function validateWebhook(_rule, value, callback) {
  if (form.type !== 'WEBHOOK') {
    callback()
    return
  }
  if (!/^https?:\/\/\S+$/i.test(String(value || '').trim())) {
    callback(new Error('请输入 http(s) 开头的 Webhook 地址'))
    return
  }
  callback()
}

const rules = computed(() => ({
  name: [
    { required: true, message: '请输入渠道名称', trigger: 'blur' },
    { max: 100, message: '渠道名称不能超过 100 个字符', trigger: 'blur' }
  ],
  type: [{ required: true, message: '请选择渠道类型', trigger: 'change' }],
  phoneNumber: form.type === 'SMS'
    ? [{ required: true, message: '请输入手机号', trigger: 'blur' }, { validator: validatePhone, trigger: 'blur' }]
    : [],
  accessKey: form.type === 'SMS' ? [{ required: true, message: '请输入 AccessKey ID', trigger: 'blur' }] : [],
  secretKey: form.type === 'SMS' ? [{ required: true, message: '请输入 AccessKey Secret', trigger: 'blur' }] : [],
  signName: form.type === 'SMS' ? [{ required: true, message: '请输入短信签名', trigger: 'blur' }] : [],
  templateCode: form.type === 'SMS' ? [{ required: true, message: '请输入短信模板编码', trigger: 'blur' }] : [],
  emails: form.type === 'EMAIL' && form.channelRole === 'RECEIVE' ? [{ validator: validateEmails, trigger: 'blur' }] : [],
  smtpHost: form.type === 'EMAIL' && form.channelRole === 'SEND'
    ? [{ required: true, message: '请输入 SMTP 服务器', trigger: 'blur' }, { validator: validateSmtpHost, trigger: 'blur' }]
    : [],
  smtpPort: form.type === 'EMAIL' && form.channelRole === 'SEND' ? [{ validator: validatePort, trigger: 'change' }] : [],
  username: form.type === 'EMAIL' && form.channelRole === 'SEND'
    ? [{ required: true, message: '请输入发件账号', trigger: 'blur' }]
    : [],
  password: form.type === 'EMAIL' && form.channelRole === 'SEND'
    ? [{ required: true, message: '请输入发件密码', trigger: 'blur' }]
    : [],
  targetUserIds: form.type === 'SYSTEM_MESSAGE'
    ? [{ required: true, type: 'array', min: 1, message: '请至少选择一名接收用户', trigger: 'change' }]
    : [],
  webhookUrl: form.type === 'WEBHOOK' ? [{ validator: validateWebhook, trigger: 'blur' }] : []
}))

function hasConfig(row) {
  const config = parseChannelConfig(row.config)
  return Boolean(
    Object.keys(config).length ||
    row.webhookUrl ||
    row.emails ||
    row.phoneNumber ||
    (row.targetUserIds || []).length
  )
}

/** 契约里 config 是 JSON 字符串；历史行可能把目标字段平铺在行上，合并后统一掩码展示 */
function configSummary(row) {
  const config = { ...parseChannelConfig(row.config) }
  if (!Object.keys(config).length) {
    if (row.webhookUrl) config.webhookUrl = row.webhookUrl
    if (row.emails) config.toEmails = row.emails
    if (row.phoneNumber) config.phoneNumber = row.phoneNumber
    if (row.targetUserIds?.length) config.targetUserIds = row.targetUserIds
  }
  return hasConfig(row) ? maskConfig(config) : '无配置'
}

function isDirty() {
  return dialogVisible.value && JSON.stringify(form) !== snapshot.value
}

async function confirmDiscard() {
  await ElMessageBox.confirm('表单存在未保存修改，关闭后本次输入将丢失。', '放弃修改？', {
    type: 'warning',
    confirmButtonText: '放弃修改',
    cancelButtonText: '继续编辑'
  })
}

async function handleDialogClose(done) {
  if (!isDirty()) {
    done()
    return
  }
  try {
    await confirmDiscard()
    done()
  } catch {
    /* 保持弹窗 */
  }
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
  Object.assign(form, defaultForm())
  snapshot.value = ''
  formRef.value?.clearValidate()
}

function openCreate() {
  Object.assign(form, defaultForm())
  form.channelRole = activeTab.value
  dialogTitle.value = `新建${activeTab.value === 'SEND' ? '发送' : '接收'}渠道`
  dialogVisible.value = true
  nextTick(() => {
    snapshot.value = JSON.stringify(form)
    formRef.value?.clearValidate()
  })
}

function openEdit(row) {
  const data = normalizeChannel(row)
  Object.assign(form, {
    ...defaultForm(),
    id: data.id,
    name: data.name || '',
    type: data.type || 'EMAIL',
    webhookUrl: data.config.webhookUrl || data.webhookUrl || '',
    accessKey: data.config.accessKeyId || '',
    secretKey: data.config.accessKeySecret || '',
    signName: data.config.signName || '',
    phoneNumber: data.phoneNumber || '',
    templateCode: data.config.templateCode || '',
    templateParam: data.config.templateParam || '{}',
    emails: data.emails,
    smtpHost: data.smtpHost,
    smtpPort: data.smtpPort,
    username: data.username,
    password: data.password,
    channelRole: data.channelRole,
    targetUserIds: data.targetUserIds,
    enabled: data.enabled
  })
  dialogTitle.value = '编辑通知渠道'
  dialogVisible.value = true
  nextTick(() => {
    snapshot.value = JSON.stringify(form)
    formRef.value?.clearValidate()
  })
}

function typeChange() {
  if (form.type !== 'SMS') {
    form.accessKey = ''
    form.secretKey = ''
    form.signName = ''
    form.phoneNumber = ''
    form.templateCode = ''
    form.templateParam = '{}'
  }
  if (form.type !== 'EMAIL') {
    form.emails = ''
    form.smtpHost = ''
    form.smtpPort = 465
    form.username = ''
    form.password = ''
  }
  if (form.type !== 'SYSTEM_MESSAGE') form.targetUserIds = []
  if (form.type !== 'WEBHOOK') form.webhookUrl = ''
  nextTick(() => formRef.value?.clearValidate())
}

function buildConfig() {
  const config = {}
  if (form.type === 'SMS') {
    config.phoneNumber = form.phoneNumber.trim()
    config.accessKeyId = form.accessKey.trim()
    config.accessKeySecret = form.secretKey.trim()
    config.signName = form.signName.trim()
    config.templateCode = form.templateCode.trim()
    config.templateParam = form.templateParam || '{}'
  }
  if (form.type === 'EMAIL') {
    config.channelRole = form.channelRole
    if (form.channelRole === 'RECEIVE') {
      config.toEmails = emailListOf(form.emails)
    } else {
      config.smtpHost = form.smtpHost.trim()
      config.smtpPort = Number(form.smtpPort)
      config.username = form.username.trim()
      config.password = form.password
    }
  }
  if (form.type === 'SYSTEM_MESSAGE') {
    config.channelRole = 'RECEIVE'
    config.targetUserIds = (form.targetUserIds || []).map(String)
  }
  if (form.type === 'WEBHOOK') config.webhookUrl = form.webhookUrl.trim()
  return config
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
    const payload = { ...form, name: form.name.trim(), config: JSON.stringify(buildConfig()) }
    const res = form.id ? await updateChannel(form.id, payload) : await createChannel(payload)
    ElMessage.success(res?.message || (form.id ? '更新成功' : '创建成功'))
    snapshot.value = JSON.stringify(form)
    dialogVisible.value = false
    await load()
  } catch {
    /* 请求层已提示，保留表单内容 */
  } finally {
    submitting.value = false
  }
}

async function handleToggleEnabled(row, value) {
  if (toggleLoading.value) return
  toggleLoading.value = row.id
  try {
    // ToggleRequest.enabled 为 Boolean
    await toggleChannel(row.id, Boolean(value))
    ElMessage.success('状态已更新')
  } catch {
    row.enabled = Number(value) === 1 ? 0 : 1
  } finally {
    toggleLoading.value = ''
  }
}

async function handleTest(row) {
  if (rowAction.value) return
  try {
    await ElMessageBox.confirm('是否立即测试该渠道的连接状态？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'info'
    })
  } catch {
    return
  }
  rowAction.value = `test:${row.id}`
  try {
    const res = await testChannelConnection(row.id)
    ElMessage.success(res?.data || res?.message || '测试成功')
  } catch {
    /* 请求层已提示 */
  } finally {
    rowAction.value = ''
  }
}

async function handleDelete(row) {
  if (rowAction.value) return
  try {
    await ElMessageBox.confirm(
      `删除后渠道“${row.name}”的配置将不可恢复，已绑定该渠道的规则需重新选择接收渠道。`,
      '删除通知渠道？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  rowAction.value = `del:${row.id}`
  try {
    await deleteChannel(row.id)
    ElMessage.success('删除成功')
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    rowAction.value = ''
  }
}

async function loadUsers() {
  userLoading.value = true
  try {
    const { records } = await fetchAllPages(getUserPage)
    userOptions.value = records
  } catch {
    userOptions.value = []
  } finally {
    userLoading.value = false
  }
}

onMounted(() => {
  loadUsers()
})
</script>
