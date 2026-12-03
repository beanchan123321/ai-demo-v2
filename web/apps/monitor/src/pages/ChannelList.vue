<template>
  <div class="channel-container tm-page">
    <el-card shadow="never" class="search-card tm-card">
      <el-tabs v-model="activeTab" @tab-change="handleTabChange">
        <el-tab-pane label="发送渠道" name="SEND" />
        <el-tab-pane label="接收渠道" name="RECEIVE" />
      </el-tabs>
      <div class="tab-tip">
        {{
          activeTab === 'SEND'
            ? '所有邮件统一使用这里配置的 SMTP 发件账号。'
            : '规则选择这里的接收渠道后，告警投递到该渠道配置的收件邮箱。'
        }}
      </div>
    </el-card>

    <el-card shadow="never" class="table-card tm-card">
      <div class="toolbar">
        <el-button type="primary" icon="Plus" @click="handleCreate" v-if="hasPermission('monitor:channel:add')"
          >新建{{ activeTab === 'SEND' ? '发送' : '接收' }}渠道</el-button>
      </div>
      <div v-if="loading" class="ai-topbar-progress" />
      <el-table :data="channelList" class="tm-table ai-table" :class="{ 'ai-table-refreshing': loading }">
        <el-table-column prop="name" label="渠道名称" min-width="150" />

        <el-table-column label="类型" width="120">
          <template #default="{ row }">
            <el-tag :type="getTypeTag(row.type)">{{ getTypeLabel(row.type) }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="配置" min-width="200">
          <template #default="{ row }">
            
            <el-tooltip :content="maskConfig(row.config)" placement="top">
              <span>{{ row.enabled ? '已配置' : '未配置' }}</span>
            </el-tooltip>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="80" align="center">
          <template #default="{ row }">
            
            <el-switch
              v-model="row.enabled"
              :active-value="1"
              :inactive-value="0"
              :disabled="!hasPermission('monitor:channel:toggle')"
              :loading="toggleLoading === row.id"
              @change="handleToggleEnabled(row)"
            />
          </template>
        </el-table-column>

        <el-table-column label="操作" width="210" fixed="right" class-name="tm-op-cell">
          <template #default="{ row }">
            
            <el-button
              link
              :loading="rowAction === 'test:' + row.id"
              :disabled="!!rowAction && rowAction !== 'test:' + row.id"
              @click="handleTest(row)"
              v-if="hasPermission('monitor:channel:test')"
              >测试连接</el-button>
            <el-button link type="primary" :disabled="!!rowAction" @click="handleEdit(row)" v-if="hasPermission('monitor:channel:edit')"
              >编辑</el-button>
            <el-button
              link
              type="danger"
              :loading="rowAction === 'del:' + row.id"
              :disabled="!!rowAction && rowAction !== 'del:' + row.id"
              @click="handleDelete(row)"
              v-if="hasPermission('monitor:channel:delete')"
              >删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-container tm-pagination">
        <el-pagination
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="total"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="loadChannels"
          @current-change="loadChannels"
        />
      </div>
    </el-card>

    <el-drawer v-model="dialogVisible" :title="dialogTitle" size="min(92vw, 600px)" class="ai-drawer">
      <el-form @submit.prevent ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="渠道名称" prop="name">
          <el-input v-model="form.name" placeholder="例如：生产环境短信通道" maxlength="100" show-word-limit />
        </el-form-item>

        <el-form-item label="渠道类型" prop="type">
          <el-select v-model="form.type" @change="typeChange">
            <el-option label="阿里云短信" value="SMS" />
            <el-option label="邮件" value="EMAIL" />
            
            <el-option label="系统消息" value="SYSTEM_MESSAGE" />
          </el-select>
        </el-form-item>

        
        <template v-if="form.type === 'SYSTEM_MESSAGE'">
          <el-divider content-position="left">接收配置（接收人）</el-divider>
          <el-form-item label="接收人" prop="targetUserIds">
            <el-select
              v-model="form.targetUserIds"
              multiple
              filterable
              placeholder="请选择接收告警的用户"
              style="width: 100%"
              :loading="userLoading"
            >
              <el-option
                v-for="u in userOptions"
                :key="String(u.id)"
                :label="`${u.realName || u.username}（${u.username}）`"
                :value="String(u.id)"
              />
            </el-select>
            <div class="form-tip">
              规则绑定此渠道后，告警会作为系统消息定向发给这里选择的每个用户（用户在「系统管理-系统消息」中查看）；这些用户同时可在告警事件页看到系统预置告警。
            </div>
          </el-form-item>
        </template>

        <el-form-item label="手机号" prop="phoneNumber" v-if="form.type === 'SMS'">
          <el-input v-model="form.phoneNumber" placeholder="多个手机号用英文逗号分隔" />
        </el-form-item>
        <el-form-item label="AccessKey ID" prop="accessKey" v-if="form.type === 'SMS'">
          <el-input v-model="form.accessKey" placeholder="阿里云 RAM AccessKey ID" />
        </el-form-item>
        <el-form-item label="AccessKey Secret" prop="secretKey" v-if="form.type === 'SMS'">
          <el-input v-model="form.secretKey" placeholder="阿里云 RAM AccessKey Secret" type="password" show-password />
        </el-form-item>
        <el-form-item label="短信签名" prop="signName" v-if="form.type === 'SMS'">
          <el-input v-model="form.signName" placeholder="阿里云审核通过的签名" />
        </el-form-item>
        <el-form-item label="短信模板编码" prop="templateCode" v-if="form.type === 'SMS'">
          <el-input v-model="form.templateCode" placeholder="例如 SMS_123456789" />
        </el-form-item>
        <el-form-item label="模板参数 JSON" v-if="form.type === 'SMS'">
          <el-input
            v-model="form.templateParam"
            type="textarea"
            rows="2"
            placeholder='例如 {"ruleName":"订单监控","value":"120"}'
          />
        </el-form-item>
        <template v-if="form.type === 'EMAIL' && form.channelRole === 'SEND'">
          <el-divider content-position="left">发送配置（SMTP）</el-divider>
          <el-form-item label="SMTP 服务器" prop="smtpHost">
            <el-input v-model="form.smtpHost" placeholder="例如 smtp.qq.com" />
          </el-form-item>
          <el-form-item label="SMTP 端口">
            <el-input-number v-model="form.smtpPort" :min="1" :max="65535" style="width: 100%" />
          </el-form-item>
          <el-form-item label="发件账号" prop="username">
            <el-input v-model="form.username" placeholder="SMTP 登录账号" />
          </el-form-item>
          <el-form-item label="发件密码" prop="password">
            <el-input v-model="form.password" type="password" show-password placeholder="邮箱授权码或 SMTP 密码" />
          </el-form-item>
        </template>
        <template v-if="form.type === 'EMAIL' && form.channelRole === 'RECEIVE'">
          <el-divider content-position="left">接收配置（收件人）</el-divider>
          <el-form-item label="收件邮箱" prop="emails">
            <el-input v-model="form.emails" type="textarea" :rows="4" placeholder="一个邮箱一行，可填写多个收件人" />
            <div class="form-tip">规则选择此接收渠道后，告警投递到这里配置的全部邮箱。</div>
          </el-form-item>
          <el-alert
            title="接收渠道只维护收件目标；SMTP 发件账号统一使用发送渠道中的配置。"
            type="info"
            :closable="false"
            show-icon
          />
        </template>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="submitForm">保存</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue';
import { ElMessageBox } from 'element-plus';
import { notifySuccess, notifyError, notifyWarning } from '@web/shared/utils/notify';
import {
  getChannelPage,
  createChannel,
  updateChannel,
  deleteChannel,
  testChannelConnection,
  toggleChannel
} from '@web/shared/src/api/monitor/index.js';
import { getUserPage } from '@web/shared/src/api/user-manage.js';
import { fetchAllPages } from '@web/shared/src/utils/fetchAllPages';
import { hasPermission, ensurePermission } from '@web/shared/src/utils/permission';

const activeTab = ref('SEND');
const channelList = ref([]);
const loading = ref(false);
const pageNum = ref(1);
const pageSize = ref(10);
const total = ref(0);

// PRG-08 行级操作反馈：记录在途动作（'动作:行id'），触发按钮据此显示行级转圈并禁用同组其他按钮
const rowAction = ref('');
// PRG-08 启停 el-switch 行级转圈
const toggleLoading = ref('');

const dialogVisible = ref(false);
const dialogTitle = ref('');
const formRef = ref(null);
const submitLoading = ref(false);

const form = reactive({
  id: null,
  name: '',
  type: 'DINGTALK',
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
});

const userOptions = ref([]);
const userLoading = ref(false);

const rules = {
  // 渠道名称 DB 列 varchar(100)
  name: [
    { required: true, message: '请输入渠道名称', trigger: 'blur' },
    { max: 100, message: '渠道名称不能超过 100 个字符', trigger: 'blur' }
  ],
  type: [{ required: true, message: '请选择渠道类型', trigger: 'change' }],
  phoneNumber: [{ required: true, message: '请输入手机号', trigger: 'blur' }],
  accessKey: [{ required: true, message: '请输入 AccessKey ID', trigger: 'blur' }],
  secretKey: [{ required: true, message: '请输入 AccessKey Secret', trigger: 'blur' }],
  signName: [{ required: true, message: '请输入短信签名', trigger: 'blur' }],
  templateCode: [{ required: true, message: '请输入短信模板编码', trigger: 'blur' }],
  emails: [{ required: true, message: '请输入至少一个收件邮箱', trigger: 'blur' }],
  smtpHost: [{ required: true, message: '请输入 SMTP 服务器', trigger: 'blur' }],
  username: [{ required: true, message: '请输入发件账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入发件密码', trigger: 'blur' }],
  targetUserIds: [{ required: true, type: 'array', min: 1, message: '请至少选择一名接收用户', trigger: 'change' }]
};

async function loadChannels() {
  loading.value = true;
  try {
    // Tab 角色过滤改由后端执行（此前前端过滤当前页导致翻页错乱）
    const res = await getChannelPage({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      channelRole: activeTab.value
    });
    channelList.value = res.data?.records || [];
    total.value = Number(res.data?.total) || 0;
  } catch (error) {
    console.warn('[ChannelList] 渠道列表加载失败', error);
    // 列表加载失败仅向用户提示（request 拦截器已输出错误详情），无需中断页面
    notifyError('获取渠道列表失败');
  } finally {
    loading.value = false;
  }
}

function handleTabChange() {
  pageNum.value = 1;
  loadChannels();
}

function handleCreate() {
  if (!ensurePermission('monitor:channel:add')) return;
  dialogTitle.value = `新建${activeTab.value === 'SEND' ? '发送' : '接收'}渠道`;
  resetForm();
  form.channelRole = activeTab.value;
  dialogVisible.value = true;
}

function handleEdit(row) {
  if (!ensurePermission('monitor:channel:edit')) return;
  dialogTitle.value = '编辑通知渠道';
  Object.assign(form, row);
  form.targetUserIds = [];
  fillSystemMessageConfig(row);
  fillEmailConfig(row);
  dialogVisible.value = true;
}

/** 系统消息渠道回填接收人配置（自 handleEdit 拆出，降低圈复杂度，Sonar S3776） */
function fillSystemMessageConfig(row) {
  if (row.type === 'SYSTEM_MESSAGE' && row.config) {
    try {
      const config = typeof row.config === 'string' ? JSON.parse(row.config) : row.config;
      const ids = Array.isArray(config.targetUserIds) ? config.targetUserIds : [];
      form.targetUserIds = ids.map(String);
      form.channelRole = 'RECEIVE';
    } catch {
      notifyWarning('系统消息渠道配置格式异常，请重新保存');
    }
  }
}

/** 邮箱渠道回填 SMTP/收发件配置（自 handleEdit 拆出，降低圈复杂度，Sonar S3776） */
function fillEmailConfig(row) {
  if (row.type === 'EMAIL' && row.config) {
    try {
      const config = typeof row.config === 'string' ? JSON.parse(row.config) : row.config;
      form.channelRole = config.channelRole || (config.toEmails || config.toEmail ? 'RECEIVE' : 'SEND');
      const recipients = Array.isArray(config.toEmails) ? config.toEmails : config.toEmail || '';
      form.emails = Array.isArray(recipients) ? recipients.join('\n') : String(recipients || '').replaceAll(',', '\n');
      form.smtpHost = config.smtpHost || config.host || '';
      form.smtpPort = Number(config.smtpPort || config.port || 465);
      form.username = config.username || '';
      form.password = config.password || '';
      if (form.channelRole === 'SEND') form.emails = '';
    } catch (e) {
      console.warn('[ChannelList] 渠道配置解析失败', e);
      // 配置解析失败仅提示用户重新保存，表单保留其余已回填字段
      notifyWarning('邮箱渠道配置格式异常，请重新保存');
    }
  }
}

function handleDelete(row) {
  if (!ensurePermission('monitor:channel:delete')) return;
  ElMessageBox.confirm(`确定要删除渠道"${row.name}"吗？`, '警告', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(async () => {
      // PRG-08 删除按钮行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）
      rowAction.value = 'del:' + row.id;
      try {
        await deleteChannel(row.id);
        notifySuccess('删除成功');
        loadChannels();
      } catch (error) {
        console.warn('[ChannelList] 渠道删除失败', error);
        // 删除失败仅提示（拦截器已输出错误详情），列表保持原状
        notifyError('删除失败');
      } finally {
        rowAction.value = '';
      }
    })
    .catch(err => {
      if (err !== 'cancel' && err !== 'close') console.warn('[ChannelList] 删除确认流程异常', err);
    });
}

async function handleToggleEnabled(row) {
  if (!ensurePermission('monitor:channel:toggle')) return;
  // PRG-08 开关行级转圈（豁免全局遮罩）
  toggleLoading.value = row.id;
  try {
    await toggleChannel(row.id, row.enabled === 1 ? 0 : 1);
    notifySuccess('状态已更新');
  } catch (error) {
    console.warn('[ChannelList] 渠道启停更新失败', error);
    // 更新失败回滚开关展示值并提示；异常已由拦截器统一记录，无需再抛
    row.enabled = row.enabled === 1 ? 0 : 1;
    notifyError('更新失败');
  } finally {
    toggleLoading.value = '';
  }
}

function handleTest(row) {
  if (!ensurePermission('monitor:channel:test')) return;
  ElMessageBox.confirm('是否立即测试该渠道的连接状态？', '提示', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'info'
  }).then(async () => {
    // PRG-08 测试连接按钮行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）
    rowAction.value = 'test:' + row.id;
    try {
      const result = await testChannelConnection(row.id);
      notifySuccess(result.data || '测试成功');
    } catch (error) {
      notifyError(error.message || '测试失败');
    } finally {
      rowAction.value = '';
    }
  });
}

/** 敏感键匹配：accessKeySecret/password/pwd/token/webhookUrl（webhook 内嵌机器人令牌） */
const SENSITIVE_CONFIG_KEY = /(secret|password|pwd|token|webhookurl)/i;

/** 值掩码：短值整体打码，长值保留首尾 4 字符 */
const maskConfigValue = value => {
  const text = String(value ?? '');
  if (!text) return '';
  if (text.length <= 8) return '******';
  return `${text.slice(0, 4)}****${text.slice(-4)}`;
};

/** 配置 JSON 掩码展示：JSON 解析失败时按 key 正则兜底替换，均不返回原始敏感值 */
function maskConfig(config) {
  if (!config) return '无配置';
  const maskString = text =>
    text.replace(
      /("(?:[^"]*(?:secret|password|pwd|token|webhookurl)[^"]*)"\s*:\s*")([^"]*)(")/gi,
      (match, prefix, value, suffix) => `${prefix}${maskConfigValue(value)}${suffix}`
    );
  try {
    const parsed = typeof config === 'string' ? JSON.parse(config) : config;
    const masked = {};
    Object.entries(parsed || {}).forEach(([key, value]) => {
      if (value != null && typeof value === 'object') {
        masked[key] = value;
        return;
      }
      masked[key] = SENSITIVE_CONFIG_KEY.test(key) ? maskConfigValue(value) : value;
    });
    return JSON.stringify(masked);
  } catch {
    return maskString(String(config));
  }
}

function typeChange() {
  if (form.type !== 'SMS') {
    form.accessKey = form.secretKey = form.signName = '';
    form.phoneNumber = form.templateCode = '';
    form.templateParam = '{}';
  }
  if (form.type !== 'EMAIL') {
    form.emails = form.smtpHost = '';
    form.smtpPort = 465;
    form.username = form.password = '';
  }
  if (form.type !== 'SYSTEM_MESSAGE') {
    form.targetUserIds = [];
  }
}

function submitForm() {
  formRef.value.validate(async valid => {
    if (!valid) return;

    submitLoading.value = true;

    try {
      const config = {};
      if (['DINGTALK', 'WECHAT'].includes(form.type)) config.webhookUrl = form.webhookUrl;
      if (form.type === 'SMS') {
        config.phoneNumber = form.phoneNumber;
        config.accessKeyId = form.accessKey;
        config.accessKeySecret = form.secretKey;
        config.signName = form.signName;
        config.templateCode = form.templateCode;
        config.templateParam = form.templateParam || '{}';
      }
      if (form.type === 'EMAIL') {
        config.channelRole = form.channelRole;
        if (form.channelRole === 'RECEIVE') {
          config.toEmails = form.emails
            .split(/[\n,;]+/)
            .map(item => item.trim())
            .filter(Boolean);
        } else {
          config.smtpHost = form.smtpHost;
          config.smtpPort = form.smtpPort;
          config.username = form.username;
          config.password = form.password;
        }
      }
      if (form.type === 'SYSTEM_MESSAGE') {
        config.channelRole = 'RECEIVE';
        config.targetUserIds = (form.targetUserIds || []).map(String);
      }

      const submitData = { ...form, config: JSON.stringify(config) };

      if (form.id) {
        await updateChannel(form.id, submitData);
        notifySuccess('更新成功');
      } else {
        await createChannel(submitData);
        notifySuccess('创建成功');
      }

      dialogVisible.value = false;
      loadChannels();
    } catch (error) {
      notifyError(error.message || '操作失败');
    } finally {
      submitLoading.value = false;
    }
  });
}

function resetForm() {
  form.id = null;
  form.name = '';
  form.type = 'DINGTALK';
  form.webhookUrl = '';
  form.accessKey = form.secretKey = form.signName = '';
  form.phoneNumber = '';
  form.templateCode = '';
  form.templateParam = '{}';
  form.emails = form.smtpHost = '';
  form.smtpPort = 465;
  form.username = form.password = '';
  form.channelRole = activeTab.value;
  form.targetUserIds = [];
  form.enabled = 1;
  formRef.value?.clearValidate();
}

function getTypeTag(type) {
  const map = { DINGTALK: 'warning', WECHAT: 'success', SMS: 'primary', EMAIL: 'info', SYSTEM_MESSAGE: 'danger' };
  return map[type] || 'info';
}

function getTypeLabel(type) {
  const map = {
    DINGTALK: '钉钉机器人',
    WECHAT: '企业微信',
    SMS: '阿里云 SMS',
    EMAIL: '邮箱推送',
    SYSTEM_MESSAGE: '系统消息'
  };
  return map[type] || type;
}

async function loadUsers() {
  userLoading.value = true;
  try {
    const { records } = await fetchAllPages(getUserPage);
    userOptions.value = records;
  } catch {
    userOptions.value = [];
  } finally {
    userLoading.value = false;
  }
}

onMounted(() => {
  loadChannels();
  loadUsers();
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、操作列、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */

.tab-tip {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  margin-top: 8px;
}

.form-tip {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
  margin-top: 4px;
}
</style>
