<template>
  <div class="agent-manage-page tm-page">
    <div class="page-head ai-card-tech">
      <div>
        <h2 class="page-title">智能体管理</h2>
        <p class="page-sub">配置专职 Agent 与 Supervisor 主控编排人设、渐进式 Skill 与工具白名单</p>
      </div>
      <div class="head-actions">
        <div class="ai-segmented">
          <button
            type="button"
            class="seg-btn"
            :class="{ active: viewMode === 'card' }"
            @click="viewMode = 'card'"
          >
            卡片视图
          </button>
          <button
            type="button"
            class="seg-btn"
            :class="{ active: viewMode === 'table' }"
            @click="viewMode = 'table'"
          >
            列表视图
          </button>
        </div>
        <el-button
          :loading="refreshing"
          @click="handleRefresh"
        >
          <el-icon :class="{ 'is-spinning': spinning }"><Refresh /></el-icon>
          刷新
        </el-button>
        <el-button
          type="primary"
          @click="openEditor()"
        >
          <el-icon><Plus /></el-icon>
          新建智能体
        </el-button>
      </div>
    </div>

    <div class="filter-bar ai-card-tech">
      <el-input
        v-model="filters.keyword"
        placeholder="搜索编码、名称或能力描述"
        clearable
        style="width: 240px"
        @keyup.enter="loadData"
      />
      <el-select
        v-model="filters.roleType"
        placeholder="角色类型"
        clearable
        style="width: 150px"
      >
        <el-option label="Supervisor 主控" value="SUPERVISOR" />
        <el-option label="专职智能体" value="SPECIALIST" />
      </el-select>
    </div>

    <el-skeleton v-if="loading" :rows="6" animated class="ai-card-tech skeleton-wrap" />

    <template v-else>
      <div v-if="viewMode === 'card'" class="card-grid">
        <div
          v-for="item in list"
          :key="item.id"
          class="agent-card ai-card-tech"
        >
          <div class="card-top">
            <div class="card-title-group">
              <span class="role-badge" :class="item.roleType === 'SUPERVISOR' ? 'is-sup' : 'is-spec'">
                {{ item.roleType === 'SUPERVISOR' ? 'SUPERVISOR' : 'SPECIALIST' }}
              </span>
              <h3 class="card-name">{{ item.name }}</h3>
            </div>
            <el-switch
              :model-value="item.enabled"
              @change="(val) => handleToggle(item, val)"
            />
          </div>
          <div class="card-code">{{ item.code }}</div>
          <p class="card-desc">{{ item.description }}</p>
          <div class="card-meta">
            <span>模型：<code>{{ item.modelAlias }}</code></span>
            <span>步数上限：<strong>{{ item.maxSteps }}</strong></span>
          </div>
          <div class="card-tags">
            <el-tag size="small" effect="plain">Skill × {{ (item.skillIds || []).length }}</el-tag>
            <el-tag size="small" type="info" effect="plain">Tool × {{ (item.toolCodes || []).length }}</el-tag>
          </div>
          <div class="card-foot">
            <el-button text type="primary" size="small" @click="openEditor(item)">编辑配置</el-button>
            <el-button text type="danger" size="small" @click="handleDelete(item)">删除</el-button>
          </div>
        </div>
      </div>

      <div v-else class="ai-card-tech table-wrap">
        <AiMobileCardList
          v-if="isMobile"
          :data="list"
          title-prop="name"
          :status-prop="row => ({ label: row.enabled ? '已启用' : '已停用', type: row.enabled ? 'success' : 'info' })"
          :fields="[
            { label: '编码', prop: 'code' },
            { label: '角色', prop: 'roleType' },
            { label: '模型别名', prop: 'modelAlias' },
            { label: '步数限额', prop: 'maxSteps' }
          ]"
          :row-actions="row => [
            { key: 'toggle', label: row.enabled ? '停用' : '启用', handler: () => handleToggle(row, !row.enabled) },
            { key: 'edit', label: '编辑', tone: 'primary', handler: () => openEditor(row) },
            { key: 'delete', label: '删除', danger: true, handler: () => handleDelete(row) }
          ]"
          :show-pagination="false"
        />
        <el-table v-else :data="list" stripe style="width: 100%">
          <el-table-column prop="code" label="编码" min-width="160" show-overflow-tooltip />
          <el-table-column prop="name" label="名称" min-width="150" show-overflow-tooltip />
          <el-table-column label="角色" width="130">
            <template #default="{ row }">
              <el-tag :type="row.roleType === 'SUPERVISOR' ? 'warning' : 'primary'" size="small">
                {{ row.roleType }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="modelAlias" label="模型别名" width="130" show-overflow-tooltip />
          <el-table-column prop="maxSteps" label="步数限额" width="100" align="center" />
          <el-table-column prop="description" label="能力描述" min-width="220" show-overflow-tooltip />
          <el-table-column label="状态" width="90" align="center">
            <template #default="{ row }">
              <el-switch :model-value="row.enabled" @change="(val) => handleToggle(row, val)" />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="130" align="center" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="openEditor(row)">编辑</el-button>
              <el-button link type="danger" @click="handleDelete(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </template>

    <el-drawer
      v-model="drawerVisible"
      :title="form.id ? '编辑智能体' : '新建智能体'"
      size="560px"
      class="ai-glass-drawer"
      destroy-on-close
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
      >
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="智能体编码" prop="code">
              <el-input v-model="form.code" :disabled="Boolean(form.id)" placeholder="如 kb-qa-specialist" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="智能体名称" prop="name">
              <el-input v-model="form.name" placeholder="如 知识问答专家" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="角色类型" prop="roleType">
              <el-select v-model="form.roleType" style="width: 100%">
                <el-option label="专职智能体 (SPECIALIST)" value="SPECIALIST" />
                <el-option label="主控路由 (SUPERVISOR)" value="SUPERVISOR" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="主推理模型别名" prop="modelAlias">
              <el-input v-model="form.modelAlias" placeholder="chat-default" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="路由快模型别名">
              <el-input v-model="form.routerModelAlias" placeholder="intent-fast" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="单次 Token 预算上限">
              <el-input-number v-model="form.tokenBudget" :min="1000" :max="128000" :step="2000" style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="最大执行步数 (1~20)" prop="maxSteps">
              <el-input-number v-model="form.maxSteps" :min="1" :max="20" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="关联知识空间">
              <el-select v-model="form.kbIds" multiple collapse-tags placeholder="可选绑定空间" style="width: 100%">
                <el-option v-for="kb in kbOptions" :key="kb.id" :label="kb.name" :value="kb.id" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="能力描述（Supervisor 路由识别依据）" prop="description">
          <el-input v-model="form.description" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="系统人设与执行约束 Prompt" prop="systemPrompt">
          <el-input v-model="form.systemPrompt" type="textarea" :rows="4" />
        </el-form-item>
        <el-form-item label="挂载渐进式 Skill（仅注入目录，按需解锁）">
          <el-select v-model="form.skillIds" multiple collapse-tags style="width: 100%">
            <el-option
              v-for="sk in skillOptions"
              :key="sk.id"
              :label="`${sk.name} (${sk.code})`"
              :value="sk.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="直挂工具白名单（含 WRITE 高危人工确认控制）">
          <el-select v-model="form.toolCodes" multiple collapse-tags style="width: 100%">
            <el-option
              v-for="t in toolOptions"
              :key="t.code"
              :label="`${t.name} [${t.riskLevel}]`"
              :value="t.code"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="drawerVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="handleSave">保存配置</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import { notifySuccess } from '@web/shared/utils/notify';
import { Plus, Refresh } from '@element-plus/icons-vue';
import { AiMobileCardList, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();
import {
  listAgents,
  createAgent,
  updateAgent,
  toggleAgent,
  deleteAgent,
  listSkills,
  listTools
} from '@web/shared/src/api/agent';
import { getKbBasePage } from '@web/shared/src/api/kb';
import { useRefreshSpin } from '@web/shared/src/utils/formUX';

const viewMode = ref('card');
const loading = ref(false);
const saving = ref(false);
const refreshing = ref(false);
const drawerVisible = ref(false);
const formRef = ref(null);

const list = ref([]);
const skillOptions = ref([]);
const toolOptions = ref([]);
const kbOptions = ref([]);

const filters = reactive({ keyword: '', roleType: '' });
const form = reactive({
  id: null,
  code: '',
  name: '',
  roleType: 'SPECIALIST',
  description: '',
  systemPrompt: '',
  modelAlias: 'chat-default',
  routerModelAlias: 'intent-fast',
  kbIds: [],
  maxSteps: 12,
  tokenBudget: 32000,
  enabled: true,
  skillIds: [],
  toolCodes: []
});

const rules = {
  code: [{ required: true, message: '请输入智能体编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入智能体名称', trigger: 'blur' }],
  description: [{ required: true, message: '请输入能力描述', trigger: 'blur' }],
  systemPrompt: [{ required: true, message: '请输入系统人设', trigger: 'blur' }]
};

const { spinning, triggerSpin } = useRefreshSpin();

async function loadOptions() {
  try {
    const [sk, tl, kbs] = await Promise.all([
      listSkills({ status: 'PUBLISHED' }),
      listTools({ enabled: true }),
      getKbBasePage({ pageNum: 1, pageSize: 100 }).catch(() => ({ records: [] }))
    ]);
    skillOptions.value = sk || [];
    toolOptions.value = tl || [];
    kbOptions.value = (kbs?.data?.records || kbs?.records || []).map((k) => ({ ...k, id: String(k.id) }));
  } catch {
    // options fallback
  }
}

async function loadData() {
  loading.value = true;
  try {
    list.value = (await listAgents(filters)) || [];
  } finally {
    loading.value = false;
  }
}

async function handleRefresh() {
  refreshing.value = true;
  triggerSpin();
  try {
    await loadData();
  } finally {
    refreshing.value = false;
  }
}

function openEditor(row) {
  if (row) {
    Object.assign(form, {
      id: row.id,
      code: row.code,
      name: row.name,
      roleType: row.roleType,
      description: row.description,
      systemPrompt: row.systemPrompt,
      modelAlias: row.modelAlias || 'chat-default',
      routerModelAlias: row.routerModelAlias || 'intent-fast',
      kbIds: (row.kbIds || []).map((id) => String(id)),
      maxSteps: row.maxSteps || 12,
      tokenBudget: row.tokenBudget || 32000,
      enabled: row.enabled !== false,
      skillIds: [...(row.skillIds || [])],
      toolCodes: [...(row.toolCodes || [])]
    });
  } else {
    Object.assign(form, {
      id: null,
      code: '',
      name: '',
      roleType: 'SPECIALIST',
      description: '',
      systemPrompt: '',
      modelAlias: 'chat-default',
      kbIds: [],
      maxSteps: 12,
      enabled: true,
      skillIds: [],
      toolCodes: []
    });
  }
  drawerVisible.value = true;
}

async function handleSave() {
  await formRef.value?.validate();
  saving.value = true;
  try {
    if (form.id) {
      await updateAgent({ ...form });
      notifySuccess('智能体已更新');
    } else {
      await createAgent({ ...form });
      notifySuccess('智能体已创建');
    }
    drawerVisible.value = false;
    await loadData();
  } finally {
    saving.value = false;
  }
}

async function handleToggle(row, val) {
  await toggleAgent(row.id, val);
  row.enabled = val;
  notifySuccess(val ? '已启用' : '已停用');
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(`确认删除智能体「${row.name}」吗？`, '删除确认', { type: 'warning' });
  } catch (err) {
    if (err === 'cancel' || err === 'close') return;
    throw err;
  }
  await deleteAgent(row.id);
  notifySuccess('已删除');
  await loadData();
}

let filterTimer = null;
watch(
  () => [filters.keyword, filters.roleType],
  () => {
    if (filterTimer) clearTimeout(filterTimer);
    filterTimer = setTimeout(() => loadData(), 300);
  }
);

onMounted(() => {
  loadOptions();
  loadData();
});
</script>

<style scoped>
.agent-manage-page {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.page-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 16px 20px;
  border-radius: var(--ai-radius-card, 0);
  flex-wrap: wrap;
  gap: 12px;
}

.page-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.page-sub {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--ai-text-secondary);
}

.head-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.ai-segmented {
  display: inline-flex;
  background: var(--ai-bg-subtle);
  padding: 3px;
  border-radius: 10px;
  border: 1px solid var(--ai-border-light);
}

.seg-btn {
  border: none;
  background: transparent;
  padding: 5px 12px;
  border-radius: 8px;
  cursor: pointer;
  font-size: 13px;
  color: var(--ai-text-secondary);
  transition: all 0.2s;
}

.seg-btn.active {
  background: var(--ai-color-primary);
  color: var(--ai-text-on-primary);
}

.filter-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 16px;
  border-radius: var(--ai-radius-card, 0);
  flex-wrap: wrap;
}

.ai-filter-actions {
  display: flex;
  gap: 8px;
}

.card-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(310px, 1fr));
  gap: 14px;
}

.agent-card {
  padding: 18px;
  border-radius: var(--ai-radius-card, 0);
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.card-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.card-title-group {
  display: flex;
  align-items: center;
  gap: 8px;
}

.role-badge {
  font-size: 11px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 999px;
}

.role-badge.is-sup {
  background: color-mix(in srgb, var(--ai-color-warning-strong) 16%, transparent);
  color: var(--ai-color-warning-strong);
}

.role-badge.is-spec {
  background: color-mix(in srgb, var(--ai-color-primary) 14%, transparent);
  color: var(--ai-color-primary);
}

.card-name {
  margin: 0;
  font-size: 15px;
  color: var(--ai-text-primary);
}

.card-code {
  font-size: 12px;
  color: var(--ai-text-muted);
  font-family: monospace;
}

.card-desc {
  margin: 0;
  font-size: 13px;
  color: var(--ai-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 38px;
}

.card-meta {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.card-tags {
  display: flex;
  gap: 6px;
}

.card-foot {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  border-top: 1px solid var(--ai-border-light);
  padding-top: 8px;
}

.table-wrap,
.skeleton-wrap {
  padding: 16px;
  border-radius: var(--ai-radius-card, 0);
}
</style>
