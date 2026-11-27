<template>
  <div class="ai-model-manage">
    <el-card
      shadow="never"
      class="toolbar-card"
    >
      <div class="toolbar">
        <div class="filters">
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
          <el-button
            type="primary"
            @click="fetchList"
          >
            查询
          </el-button>
        </div>
        <el-button
          v-if="canEdit"
          type="primary"
          @click="openDialog(null)"
        >
          新增模型配置
        </el-button>
      </div>
    </el-card>

    <el-card
      shadow="never"
      class="table-card"
    >
      <el-table
        v-loading="loading"
        :data="rows"
        border
        stripe
      >
        <el-table-column
          prop="logicCode"
          label="逻辑模型编码"
          min-width="140"
        />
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
        />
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
          width="140"
          fixed="right"
          align="center"
        >
          <template #default="{ row }">
            <el-button
              v-if="canEdit"
              link
              type="primary"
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
                <el-button
                  link
                  type="danger"
                >
                  删除
                </el-button>
              </template>
            </el-popconfirm>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '编辑模型配置' : '新增模型配置'"
      width="560px"
      destroy-on-close
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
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
        <el-button @click="dialogVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="saving"
          @click="submitForm"
        >
          保存
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { hasPermission } from '@web/shared/src/utils/permission';
import {
  createAiModel,
  deleteAiModel,
  listAiModels,
  toggleAiModelStatus,
  updateAiModel
} from '@web/shared/src/api/aiGateway/index.js';

const canEdit = computed(() => hasPermission('kb:ai-model:edit'))
const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const dialogVisible = ref(false)
const editingId = ref(null)
const formRef = ref(null)

const query = reactive({
  modelType: '',
  keyword: ''
})

const form = reactive({
  logicCode: '',
  modelType: 'CHAT',
  provider: 'OPENAI_COMPATIBLE',
  baseUrl: '',
  actualModelName: '',
  apiKey: '',
  timeoutMs: 30000,
  isEnabled: 1
})

const rules = {
  logicCode: [{ required: true, message: '请输入逻辑编码', trigger: 'blur' }],
  modelType: [{ required: true, message: '请选择模型类型', trigger: 'change' }],
  provider: [{ required: true, message: '请选择协议厂商', trigger: 'change' }],
  baseUrl: [{ required: true, message: '请输入 Base URL', trigger: 'blur' }],
  actualModelName: [{ required: true, message: '请输入实际模型名', trigger: 'blur' }]
}

function typeTag(type) {
  if (type === 'CHAT') return 'primary'
  if (type === 'EMBEDDING') return 'success'
  return 'warning'
}

async function fetchList() {
  loading.value = true
  try {
    const res = await listAiModels({
      modelType: query.modelType || undefined,
      keyword: query.keyword || undefined
    })
    rows.value = res.data || res || []
  } finally {
    loading.value = false
  }
}

function openDialog(row) {
  if (row) {
    editingId.value = row.id
    form.logicCode = row.logicCode
    form.modelType = row.modelType
    form.provider = row.provider
    form.baseUrl = row.baseUrl
    form.actualModelName = row.actualModelName
    form.apiKey = ''
    form.timeoutMs = row.timeoutMs || 30000
    form.isEnabled = row.isEnabled ?? 1
  } else {
    editingId.value = null
    form.logicCode = ''
    form.modelType = 'CHAT'
    form.provider = 'OPENAI_COMPATIBLE'
    form.baseUrl = ''
    form.actualModelName = ''
    form.apiKey = ''
    form.timeoutMs = 30000
    form.isEnabled = 1
  }
  dialogVisible.value = true
}

async function submitForm() {
  await formRef.value.validate()
  saving.value = true
  try {
    const payload = { ...form }
    if (editingId.value) {
      await updateAiModel(editingId.value, payload)
      ElMessage.success('更新成功')
    } else {
      await createAiModel(payload)
      ElMessage.success('创建成功')
    }
    dialogVisible.value = false
    await fetchList()
  } finally {
    saving.value = false
  }
}

async function onToggleStatus(row, val) {
  try {
    await toggleAiModelStatus(row.id, val)
    ElMessage.success(val === 1 ? '已启用' : '已停用')
  } catch {
    row.isEnabled = val === 1 ? 0 : 1
  }
}

async function onDelete(row) {
  await deleteAiModel(row.id)
  ElMessage.success('删除成功')
  await fetchList()
}

onMounted(fetchList)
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
</style>
