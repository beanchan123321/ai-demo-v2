<!-- @AI-GEN:2026-11-24 [NEW] by [Codex] ADV-129 - 微服务管理：V1 骨架 + V2 /admin/micro-app 契约 -->
<template>
  <div class="micro-manage">
    <PageHeader
      title="微服务管理"
      subtitle="维护微应用注册中心，前端依据启用清单动态加载路由与远程入口"
      :breadcrumb="['系统管理', '微服务管理']"
    >
      <template #actions>
        <el-button
          v-if="canEdit"
          type="primary"
          :icon="Plus"
          @click="openCreate"
        >
          注册微应用
        </el-button>
      </template>
    </PageHeader>

    <el-card class="filter-card" shadow="never">
      <el-form inline @submit.prevent="handleSearch">
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            placeholder="appCode / 应用名称"
            clearable
            style="width: 220px"
            @keyup.enter="handleSearch"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-select
            v-model="query.status"
            placeholder="全部状态"
            clearable
            style="width: 140px"
          >
            <el-option label="启用" :value="1" />
            <el-option label="停用" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-alert
      v-if="loadError"
      type="error"
      :closable="false"
      show-icon
      :title="loadError"
      class="error-alert"
    >
      <template #default>
        <el-button link type="primary" @click="refresh()">重试</el-button>
      </template>
    </el-alert>

    <el-card class="table-card" shadow="never">
      <el-table
        v-loading="loading"
        :data="list"
        row-key="id"
        stripe
        @sort-change="onSortChange"
      >
        <el-table-column prop="appName" label="应用名称" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="app-name">{{ row.appName }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="appCode" label="appCode" min-width="130" sortable show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono">{{ row.appCode }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="version" label="版本" width="90" align="center" />
        <el-table-column prop="routePrefix" label="路由前缀" min-width="110" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono">{{ row.routePrefix || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="entryUrl" label="入口地址" min-width="240" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="entry-cell">
              <span class="mono entry-text">{{ row.entryUrl || '-' }}</span>
              <el-button
                v-if="row.entryUrl"
                link
                :icon="CopyDocument"
                aria-label="复制入口地址"
                @click="copyEntry(row.entryUrl)"
              />
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="description" label="描述" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ row.description || '-' }}</template>
        </el-table-column>
        <el-table-column prop="sortOrder" label="排序" width="76" align="center" sortable />
        <el-table-column prop="status" label="状态" width="96" align="center">
          <template #default="{ row }">
            <el-switch
              :model-value="Number(row.status)"
              :active-value="1"
              :inactive-value="0"
              :loading="busy.id === row.id && busy.action === 'status'"
              :disabled="isBusy(row.id) || !canEdit"
              :aria-label="'切换 ' + row.appName + ' 状态'"
              @change="value => toggleStatus(row, value)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="updateTime" label="更新时间" width="170" align="center">
          <template #default="{ row }">{{ formatDateTime(row.updateTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="130" align="center">
          <template #default="{ row }">
            <el-button v-if="canEdit" link :disabled="isBusy(row.id)" @click="openEdit(row)">编辑</el-button>
            <el-button v-if="canEdit" link type="danger" :disabled="isBusy(row.id)" @click="removeApp(row)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无微应用，可先注册一个微应用" :image-size="72" />
        </template>
      </el-table>

      <el-pagination
        v-model:current-page="query.pageNum"
        v-model:page-size="query.pageSize"
        class="table-pagination"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next, jumper"
        background
        @current-change="() => refresh()"
        @size-change="refresh(true)"
      />
    </el-card>

    <el-dialog
      v-model="formVisible"
      :title="isEdit ? '编辑微应用' : '注册微应用'"
      width="600px"
      :close-on-click-modal="false"
      @closed="resetForm"
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px" @submit.prevent>
        <el-form-item label="appCode" prop="appCode">
          <el-input
            v-model="form.appCode"
            maxlength="32"
            :disabled="isEdit"
            placeholder="小写字母/数字/中划线，如 data-bi"
            @input="onAppCodeInput"
          />
          <p class="form-tip">唯一标识，需与前端 vite base 一致；创建后不可修改。</p>
        </el-form-item>
        <el-form-item label="应用名称" prop="appName">
          <el-input v-model="form.appName" maxlength="32" placeholder="如：数据分析（≤32 字）" />
        </el-form-item>
        <el-form-item label="入口地址" prop="entryUrl">
          <el-input v-model="form.entryUrl" maxlength="200" placeholder="/micro/&lt;appCode&gt;/remoteEntry.js" @input="onEntryInput" />
          <p class="form-tip">约定格式：/micro/&lt;appCode&gt;/remoteEntry.js，同源部署由网关转发。</p>
        </el-form-item>
        <el-form-item label="路由前缀" prop="routePrefix">
          <el-input v-model="form.routePrefix" maxlength="32" placeholder="如：/bi" />
        </el-form-item>
        <el-form-item label="版本" prop="version">
          <el-input v-model="form.version" maxlength="16" placeholder="语义化版本，如 1.0.0" />
        </el-form-item>
        <el-form-item label="描述" prop="description">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="说明该微应用承载的能力（≤200 字）"
          />
        </el-form-item>
        <el-form-item label="排序" prop="sortOrder">
          <el-input-number v-model="form.sortOrder" :min="0" :max="9999" controls-position="right" />
          <span class="form-tip form-tip--inline">数值越小越靠前</span>
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
// @AI-GEN:2026-11-24 [NEW] by [Codex] ADV-129 - 逻辑从 V2 admin-api 微应用移植，契约与后端一致
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { CopyDocument, Plus } from '@element-plus/icons-vue';
import { formatDateTime } from '@/utils/formatDate';
import { hasPermission } from '@/utils/permission';
import PageHeader from '@/components/PageHeader.vue';
import {
  deleteMicroApp,
  getMicroAppPage,
  saveMicroApp,
  updateMicroApp,
  updateMicroAppStatus
} from '@/api/microApp';

const canEdit = computed(() => hasPermission('micro:edit') || hasPermission('micro-app:edit'));

const loading = ref(false);
const list = ref([]);
const total = ref(0);
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '', status: '' });
const loadError = ref('');
let requestSeq = 0;

async function refresh(resetPage = false) {
  if (resetPage) query.pageNum = 1;
  const seq = ++requestSeq;
  loading.value = true;
  loadError.value = '';
  try {
    const res = await getMicroAppPage({ ...query });
    if (seq !== requestSeq) return;
    const data = res?.data ?? {};
    list.value = data.records ?? data.list ?? [];
    total.value = Number(data.total ?? list.value.length);
  } catch (e) {
    if (seq !== requestSeq) return;
    loadError.value = e?.message || '微应用列表加载失败，请重试';
  } finally {
    if (seq === requestSeq) loading.value = false;
  }
}

function handleSearch() {
  refresh(true);
}

function handleReset() {
  query.keyword = '';
  query.status = '';
  refresh(true);
}

function onSortChange({ prop }) {
  if (prop === 'appCode' || prop === 'sortOrder') refresh();
}

const busy = reactive({ id: '', action: '' });
function isBusy(id) {
  return Boolean(busy.id) && busy.id === id;
}

async function toggleStatus(row, next) {
  const target = Number(next);
  const label = target === 1 ? '启用' : '停用';
  const tip = target === 1
    ? '启用后前端刷新将加载该微应用路由。'
    : '停用后前端刷新不再加载该微应用，已打开页面需刷新浏览器生效。';
  const ok = await ElMessageBox.confirm('确认' + label + '微应用「' + row.appName + '」？' + tip, label + '确认', {
    type: target === 1 ? 'info' : 'warning',
    confirmButtonText: '确认' + label,
    cancelButtonText: '取消'
  }).then(() => true).catch(() => false);
  if (!ok) return;
  busy.id = row.id;
  busy.action = 'status';
  try {
    await updateMicroAppStatus(row.id, target);
    ElMessage.success('微应用已' + label);
    await refresh();
  } finally {
    busy.id = '';
    busy.action = '';
  }
}

async function removeApp(row) {
  const ok = await ElMessageBox.confirm(
    '删除微应用「' + row.appName + '（' + row.appCode + '）」后，前端将不再加载其路由与页面，操作不可撤销。',
    '删除微应用',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
  ).then(() => true).catch(() => false);
  if (!ok) return;
  busy.id = row.id;
  busy.action = 'delete';
  try {
    await deleteMicroApp(row.id);
    ElMessage.success('微应用已删除');
    await refresh();
  } finally {
    busy.id = '';
    busy.action = '';
  }
}

async function copyEntry(text) {
  try {
    await navigator.clipboard.writeText(text);
    ElMessage.success('入口地址已复制');
  } catch {
    ElMessage.warning('当前浏览器不支持自动复制，请手动选择复制');
  }
}

const formVisible = ref(false);
const isEdit = ref(false);
const submitting = ref(false);
const formRef = ref(null);
const form = reactive(emptyForm());
let entryTouched = false;

function emptyForm() {
  return {
    id: '',
    appCode: '',
    appName: '',
    entryUrl: '',
    routePrefix: '',
    version: '1.0.0',
    description: '',
    sortOrder: 1,
    status: 1
  };
}

const formRules = {
  appCode: [
    { required: true, message: '请输入 appCode', trigger: 'blur' },
    { pattern: /^[a-z][a-z0-9-]{1,31}$/, message: '2-32 位小写字母开头，仅允许小写字母、数字、中划线', trigger: 'blur' }
  ],
  appName: [
    { required: true, message: '请输入应用名称', trigger: 'blur' },
    { max: 32, message: '应用名称不能超过 32 个字符', trigger: 'blur' }
  ],
  entryUrl: [
    { required: true, message: '请输入入口地址', trigger: 'blur' },
    { pattern: /^\/micro\/[a-z0-9-]+\/remoteEntry\.js$/, message: '格式应为 /micro/<appCode>/remoteEntry.js', trigger: 'blur' }
  ],
  routePrefix: [
    { required: true, message: '请输入路由前缀', trigger: 'blur' },
    { pattern: /^\/[a-z0-9-]+$/, message: '路由前缀需以 / 开头，仅允许小写字母、数字、中划线', trigger: 'blur' }
  ],
  version: [
    { required: true, message: '请输入版本号', trigger: 'blur' },
    { pattern: /^\d+\.\d+\.\d+$/, message: '版本号格式应为 1.0.0', trigger: 'blur' }
  ],
  description: [{ max: 200, message: '描述不能超过 200 个字符', trigger: 'blur' }]
};

function onAppCodeInput() {
  if (isEdit.value || entryTouched) return;
  form.entryUrl = form.appCode ? '/micro/' + form.appCode + '/remoteEntry.js' : '';
}

function onEntryInput() {
  entryTouched = true;
}

function openCreate() {
  isEdit.value = false;
  entryTouched = false;
  Object.assign(form, emptyForm());
  formVisible.value = true;
}

function openEdit(row) {
  isEdit.value = true;
  entryTouched = true;
  Object.assign(form, {
    id: row.id,
    appCode: row.appCode || '',
    appName: row.appName || '',
    entryUrl: row.entryUrl || '',
    routePrefix: row.routePrefix || '',
    version: row.version || '1.0.0',
    description: row.description || '',
    sortOrder: Number(row.sortOrder ?? 0),
    status: Number(row.status ?? 1)
  });
  formVisible.value = true;
}

function resetForm() {
  Object.assign(form, emptyForm());
  entryTouched = false;
  formRef.value?.clearValidate();
}

async function submitForm() {
  if (submitting.value) return;
  const valid = await formRef.value?.validate().catch(() => false);
  if (!valid) return;
  submitting.value = true;
  try {
    const payload = {
      appCode: form.appCode,
      appName: form.appName,
      entryUrl: form.entryUrl,
      routePrefix: form.routePrefix,
      version: form.version,
      description: form.description,
      sortOrder: form.sortOrder,
      status: form.status
    };
    if (isEdit.value) {
      await updateMicroApp(form.id, payload);
      ElMessage.success('微应用已更新');
    } else {
      await saveMicroApp(payload);
      ElMessage.success('微应用已注册');
    }
    formVisible.value = false;
    await refresh();
  } finally {
    submitting.value = false;
  }
}

onMounted(() => {
  refresh();
});
</script>

<style scoped>
.micro-manage {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.error-alert {
  margin-bottom: 0;
}

.table-card :deep(.el-table .el-table__cell) {
  padding: 8px 0;
}

.table-card :deep(.el-table .cell) {
  padding-left: 8px;
  padding-right: 8px;
}

.table-pagination {
  justify-content: flex-end;
  padding-top: 12px;
}

.app-name {
  font-weight: 600;
  color: var(--ai-text-primary);
}

.mono {
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 13px;
}

.entry-cell {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}

.entry-cell :deep(.el-button) {
  height: 22px;
}

.entry-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.form-tip {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 18px;
  color: var(--ai-text-secondary);
}

.form-tip--inline {
  margin: 0 0 0 12px;
}

@media (width <= 900px) {
  .filter-card :deep(.el-form-item) {
    margin-right: 8px;
  }
}
</style>
