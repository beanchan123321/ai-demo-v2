<template>
  <div class="ai-model-manage tm-page">
    <el-card
      shadow="never"
      class="toolbar-card tm-card ai-card-tech"
    >
      <div class="toolbar">
        <div class="filters filter-bar">
          <el-select
            v-model="query.modelType"
            placeholder="模型类型"
            clearable
            style="width: 150px"
            @change="fetchList"
          >
            <el-option
              label="对话 (CHAT)"
              value="CHAT"
            />
            <el-option
              label="向量 (EMBEDDING)"
              value="EMBEDDING"
            />
            <el-option
              label="重排 (RERANK)"
              value="RERANK"
            />
          </el-select>
          <el-input
            v-model="query.keyword"
            placeholder="搜索逻辑编码 / 实际模型名"
            clearable
            style="width: 240px"
            @keyup.enter="fetchList"
            @clear="fetchList"
          />
          <div class="ai-filter-actions">
            <el-button
              class="ai-btn-primary"
              :icon="Search"
              @click="fetchList"
            >
              搜索
            </el-button>
            <el-button
              class="ai-btn-secondary"
              :icon="RefreshRight"
              @click="resetFilters"
            >
              重置
            </el-button>
          </div>
        </div>
        <el-button
          v-if="canEdit"
          class="ai-btn-primary"
          :icon="Plus"
          @click="openDialog(null)"
        >
          新增模型配置
        </el-button>
      </div>
    </el-card>

    <el-card
      shadow="never"
      class="table-card tm-card ai-card-tech"
    >
      <div
        v-if="loading && !firstLoading"
        class="ai-topbar-progress"
      />
      <el-skeleton
        v-if="firstLoading"
        :rows="6"
        animated
        class="ai-shimmer"
      />
      <el-empty
        v-else-if="loadError"
        :description="loadError"
      >
        <el-button
          class="ai-btn-primary"
          @click="fetchList"
        >
          重试加载
        </el-button>
      </el-empty>
      <el-table
        v-else
        :data="pagedRows"
        max-height="calc(100vh - 280px)"
        border
        stripe
        class="tm-table ai-table"
        :class="{ 'ai-table-refreshing': loading }"
      >
        <template #empty>
          <el-empty description="暂无 AI 模型配置">
            <el-button
              v-if="canEdit"
              class="ai-btn-primary"
              @click="openDialog(null)"
            >
              新增模型配置
            </el-button>
          </el-empty>
        </template>
        <el-table-column
          prop="logicCode"
          label="逻辑模型编码"
          min-width="160"
        >
          <template #default="{ row }">
            <span class="ai-copyable">
              <span>{{ row.logicCode }}</span>
              <button
                type="button"
                class="ai-copyable__btn"
                :class="{ 'is-copied': copiedCode === row.logicCode }"
                @click="copyCode(row.logicCode)"
              >
                {{ copiedCode === row.logicCode ? '✓' : '复制' }}
              </button>
            </span>
          </template>
        </el-table-column>
        <el-table-column
          prop="modelType"
          label="模型类型"
          width="120"
        >
          <template #default="{ row }">
            <el-tag :type="typeTag(row.modelType)">
              {{ row.modelType }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column
          prop="provider"
          label="协议厂商"
          width="160"
        />
        <el-table-column
          prop="actualModelName"
          label="实际模型名"
          min-width="160"
        />
        <el-table-column
          prop="baseUrl"
          label="Base URL"
          min-width="220"
          show-overflow-tooltip
        />
        <el-table-column
          prop="apiKeyMasked"
          label="API Key"
          width="140"
        />
        <el-table-column
          prop="timeoutMs"
          label="超时(ms)"
          width="100"
        >
          <template #default="{ row }">
            <span class="ai-kpi-num">{{ row.timeoutMs }}</span>
          </template>
        </el-table-column>
        <el-table-column
          label="状态"
          width="100"
          align="center"
        >
          <template #default="{ row }">
            <el-switch
              v-model="row.isEnabled"
              :active-value="1"
              :inactive-value="0"
              :disabled="!canEdit"
              @change="(val) => onToggleStatus(row, val)"
            />
          </template>
        </el-table-column>
        <el-table-column
          label="操作"
          width="240"
          fixed="right"
          align="center"
        >
          <template #default="{ row }">
            <div class="ai-table-actions">
              <el-button
                class="ai-btn-ghost"
                :icon="Connection"
                :loading="testingId === row.id"
                @click="onTestModel(row)"
              >
                测连
              </el-button>
              <el-button
                v-if="canEdit"
                class="ai-btn-ghost ai-btn-ghost--primary"
                @click="openDialog(row)"
              >
                编辑
              </el-button>
              <el-popconfirm
                v-if="canEdit"
                title="确认删除该模型配置吗？"
                @confirm="onDelete(row)"
              >
                <template #reference>
                  <el-button class="ai-btn-ghost ai-btn-ghost--danger">
                    删除
                  </el-button>
                </template>
              </el-popconfirm>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrap">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :hide-on-single-page="false"
          :total="rows.length"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
        />
      </div>
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '编辑模型配置' : '新增模型配置'"
      class="ai-dialog ai-dialog--md"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      :before-close="handleCloseDialog"
      destroy-on-close
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        class="ai-form"
        label-width="110px"
      >
        <el-form-item
          label="逻辑编码"
          prop="logicCode"
        >
          <el-input
            v-model="form.logicCode"
            placeholder="如 chat-default / embed-default / extract-json"
          />
        </el-form-item>
        <el-form-item
          label="模型类型"
          prop="modelType"
        >
          <el-select
            v-model="form.modelType"
            style="width: 100%"
          >
            <el-option
              label="CHAT"
              value="CHAT"
            />
            <el-option
              label="EMBEDDING"
              value="EMBEDDING"
            />
            <el-option
              label="RERANK"
              value="RERANK"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="协议厂商"
          prop="provider"
        >
          <el-select
            v-model="form.provider"
            style="width: 100%"
          >
            <el-option
              label="OPENAI_COMPATIBLE"
              value="OPENAI_COMPATIBLE"
            />
            <el-option
              label="OLLAMA"
              value="OLLAMA"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="Base URL"
          prop="baseUrl"
        >
          <el-input
            v-model="form.baseUrl"
            placeholder="例如 https://api.deepseek.com 或 https://dashscope.aliyuncs.com/compatible-mode/v1"
          />
        </el-form-item>
        <el-form-item
          label="实际模型名"
          prop="actualModelName"
        >
          <el-input
            v-model="form.actualModelName"
            placeholder="例如 deepseek-chat / text-embedding-v3"
          />
        </el-form-item>
        <el-form-item
          label="API Key"
          prop="apiKey"
        >
          <el-input
            v-model="form.apiKey"
            type="password"
            show-password
            :placeholder="editingId ? '留空则保留原密钥' : '请输入 API Key（Ollama 可留空）'"
          />
        </el-form-item>
        <el-form-item
          label="超时(ms)"
          prop="timeoutMs"
        >
          <el-input-number
            v-model="form.timeoutMs"
            :min="1000"
            :max="300000"
            :step="1000"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button
          class="ai-btn-secondary"
          :disabled="submitFlow.saving.value"
          @click="handleCloseDialog()"
        >
          取消
        </el-button>
        <el-button
          class="ai-btn-primary"
          :class="{ 'is-loading': submitFlow.saving.value }"
          :loading="submitFlow.saving.value"
          :disabled="submitFlow.saving.value || !dirtyGuard.isDirty.value"
          @click="submitForm"
        >
          {{ submitFlow.submitLabel.value }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue';
import { Connection, Plus, RefreshRight, Search } from '@element-plus/icons-vue';
import { hasPermission } from '@web/shared/src/utils/permission';
import {
  scrollToFirstFormError,
  useFormDirtyGuard,
  useFormSubmitFlow,
  useKeyboardShortcuts
} from '@web/shared/utils/formUX';
import { notifyError, notifySuccess } from '@web/shared/utils/notify';
import {
  createAiModel,
  deleteAiModel,
  listAiModels,
  testAiModel,
  toggleAiModelStatus,
  updateAiModel
} from '@web/shared/src/api/aiGateway/index.js';

const canEdit = computed(() => hasPermission('ai:model:edit') || hasPermission('kb:ai-model:edit'));
const testingId = ref(null);
const firstLoading = ref(true);
const loading = ref(false);
const loadError = ref('');
const copiedCode = ref('');
const rows = ref([]);
const dialogVisible = ref(false);
const editingId = ref(null);
const formRef = ref(null);

const query = reactive({
  modelType: '',
  keyword: '',
  pageNum: 1,
  pageSize: 10
});

const pagedRows = computed(() => {
  const start = (query.pageNum - 1) * query.pageSize;
  return rows.value.slice(start, start + query.pageSize);
});

const form = reactive({
  logicCode: '',
  modelType: 'CHAT',
  provider: 'OPENAI_COMPATIBLE',
  baseUrl: '',
  actualModelName: '',
  apiKey: '',
  timeoutMs: 30000,
  isEnabled: 1
});

const rules = {
  logicCode: [{ required: true, message: '请输入逻辑编码', trigger: 'blur' }],
  modelType: [{ required: true, message: '请选择模型类型', trigger: 'change' }],
  provider: [{ required: true, message: '请选择协议厂商', trigger: 'change' }],
  baseUrl: [{ required: true, message: '请输入 Base URL', trigger: 'blur' }],
  actualModelName: [{ required: true, message: '请输入实际模型名', trigger: 'blur' }]
};

const dirtyGuard = useFormDirtyGuard(() => form);
const submitFlow = useFormSubmitFlow({
  submit: () => {
    const payload = { ...form };
    return editingId.value ? updateAiModel(editingId.value, payload) : createAiModel(payload);
  },
  onSuccess: async () => {
    notifySuccess(editingId.value ? '更新成功' : '创建成功');
    await fetchList();
  },
  onError: (err) => {
    notifyError(err?.message || '保存失败，请检查配置');
  },
  close: () => {
    dialogVisible.value = false;
  }
});

function typeTag(type) {
  if (type === 'CHAT') return 'primary';
  if (type === 'EMBEDDING') return 'success';
  return 'warning';
}

async function copyCode(code) {
  if (!code || typeof navigator === 'undefined' || !navigator.clipboard) return;
  await navigator.clipboard.writeText(code);
  copiedCode.value = code;
  setTimeout(() => {
    if (copiedCode.value === code) copiedCode.value = '';
  }, 1400);
}

async function fetchList() {
  loading.value = true;
  loadError.value = '';
  try {
    const res = await listAiModels({
      modelType: query.modelType || undefined,
      keyword: query.keyword || undefined
    });
    rows.value = res.data || res || [];
  } catch (err) {
    loadError.value = err?.message || '模型配置加载失败，请稍后重试';
  } finally {
    loading.value = false;
    firstLoading.value = false;
  }
}

function resetFilters() {
  query.modelType = '';
  query.keyword = '';
  fetchList();
}

function openDialog(row) {
  if (row) {
    editingId.value = row.id;
    form.logicCode = row.logicCode;
    form.modelType = row.modelType;
    form.provider = row.provider;
    form.baseUrl = row.baseUrl;
    form.actualModelName = row.actualModelName;
    form.apiKey = '';
    form.timeoutMs = row.timeoutMs || 30000;
    form.isEnabled = row.isEnabled ?? 1;
  } else {
    editingId.value = null;
    form.logicCode = '';
    form.modelType = 'CHAT';
    form.provider = 'OPENAI_COMPATIBLE';
    form.baseUrl = '';
    form.actualModelName = '';
    form.apiKey = '';
    form.timeoutMs = 30000;
    form.isEnabled = 1;
  }
  dirtyGuard.resetBaseline(form);
  formRef.value?.clearValidate();
  dialogVisible.value = true;
}

function handleCloseDialog(done) {
  if (submitFlow.saving.value) return;
  dirtyGuard.confirmDiscard(() => {
    if (typeof done === 'function') done();
    else dialogVisible.value = false;
  });
}

async function submitForm() {
  try {
    await formRef.value.validate();
  } catch {
    scrollToFirstFormError(formRef.value);
    return;
  }
  await submitFlow.run();
}

async function onToggleStatus(row, val) {
  try {
    await toggleAiModelStatus(row.id, val);
    notifySuccess(val === 1 ? '已启用' : '已停用');
  } catch {
    row.isEnabled = val === 1 ? 0 : 1;
  }
}

async function onTestModel(row) {
  if (!row?.id || testingId.value) return;
  testingId.value = row.id;
  try {
    const res = await testAiModel(row.id);
    const data = res?.data || {};
    if (data.reachable) {
      notifySuccess(`连通成功 (${data.latencyMs ?? 0} ms)`);
    } else {
      notifyError(data.message || '模型连通性测试失败');
    }
  } catch (err) {
    notifyError(err?.message || '模型连通性测试失败');
  } finally {
    testingId.value = null;
  }
}

async function onDelete(row) {
  await deleteAiModel(row.id);
  notifySuccess('删除成功');
  await fetchList();
}

useKeyboardShortcuts({
  enabled: () => dialogVisible.value,
  onSave: () => submitForm(),
  onEscape: () => handleCloseDialog()
});

onMounted(fetchList);
</script>

<style scoped>
.ai-model-manage {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.filters {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
