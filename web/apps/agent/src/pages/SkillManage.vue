<template>
  <div class="skill-manage-page tm-page">
    <div class="page-head ai-card-tech">
      <div>
        <h2 class="page-title">技能中心（Skills）</h2>
        <p class="page-sub">声明式 Markdown SOP 与平台 Tool 组合，支持渐进式加载与标准 SKILL.md 导入导出</p>
      </div>
      <div class="head-actions">
        <el-button :loading="refreshing" @click="handleRefresh">
          <el-icon :class="{ 'is-spinning': spinning }"><Refresh /></el-icon>
          刷新
        </el-button>
        <el-button @click="importVisible = true">
          <el-icon><Upload /></el-icon>
          导入 SKILL.md
        </el-button>
        <el-button type="primary" @click="openEditor()">
          <el-icon><Plus /></el-icon>
          新建技能
        </el-button>
      </div>
    </div>

    <div class="filter-bar ai-card-tech">
      <el-input
        v-model="filters.keyword"
        placeholder="搜索技能编码、名称或触发描述"
        clearable
        style="width: 240px"
        @keyup.enter="loadData"
      />
      <el-select v-model="filters.status" placeholder="发布状态" clearable style="width: 140px">
        <el-option label="已发布" value="PUBLISHED" />
        <el-option label="草稿" value="DRAFT" />
      </el-select>
    </div>

    <el-skeleton v-if="loading" :rows="6" animated class="ai-card-tech table-wrap" />

    <div v-else class="ai-card-tech table-wrap">
      <AiMobileCardList
        v-if="isMobile"
        :data="list"
        title-prop="name"
        :status-prop="row => ({ label: row.status === 'PUBLISHED' ? '已发布' : '草稿', type: row.status === 'PUBLISHED' ? 'success' : 'info' })"
        :fields="[
          { label: '技能编码', prop: 'code' },
          { label: '版本', formatter: row => `v${row.version}` },
          { label: '绑定工具', formatter: row => (row.toolCodes || []).join(', ') || '-' },
          { label: '触发描述', prop: 'description' }
        ]"
        :row-actions="getRowActions"
        :show-pagination="false"
      />
      <el-table v-else :data="list" stripe style="width: 100%">
        <el-table-column prop="code" label="技能编码" min-width="150" show-overflow-tooltip />
        <el-table-column prop="name" label="技能名称" min-width="160" show-overflow-tooltip />
        <el-table-column prop="description" label="触发描述（首轮注入）" min-width="240" show-overflow-tooltip />
        <el-table-column label="绑定工具" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="single-line-cell">{{ (row.toolCodes || []).join(', ') || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="版本" width="80" align="center">
          <template #default="{ row }">v{{ row.version }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 'PUBLISHED' ? 'success' : 'info'" size="small">
              {{ row.status === 'PUBLISHED' ? '已发布' : '草稿' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" :width="actionColumnWidth" align="center" fixed="right">
          <template #default="{ row }">
            <AiTableActions :actions="getRowActions(row)" />
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 双栏 Markdown 编辑抽屉 -->
    <el-drawer
      v-model="drawerVisible"
      :title="form.id ? '编辑技能 SOP' : '新建技能 SOP'"
      size="860px"
      class="ai-glass-drawer"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-row :gutter="12">
          <el-col :span="8">
            <el-form-item label="技能编码" prop="code">
              <el-input v-model="form.code" :disabled="Boolean(form.id)" placeholder="如 kb-qa-sop" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="技能名称" prop="name">
              <el-input v-model="form.name" placeholder="企业知识问答 SOP" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="绑定平台 Tool">
              <el-select v-model="form.toolCodes" multiple collapse-tags style="width: 100%">
                <el-option
                  v-for="t in toolOptions"
                  :key="t.code"
                  :label="`${t.name} [${t.riskLevel}]`"
                  :value="t.code"
                />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="触发描述（Progressive Disclosure 首轮目录可见）" prop="description">
          <el-input v-model="form.description" placeholder="说明何种业务意图触发此 Skill" />
        </el-form-item>
        <el-form-item label="声明式 SOP 正文（双栏实时预览，严禁内嵌可执行脚本）" prop="instructionsMd">
          <div class="md-split">
            <el-input
              v-model="form.instructionsMd"
              type="textarea"
              :rows="14"
              placeholder="# 操作步骤&#10;1. 先调用 ..."
            />
            <div class="md-preview">
              <div class="preview-head">Markdown SOP 预览</div>
              <pre class="preview-body">{{ form.instructionsMd || '暂无内容' }}</pre>
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="drawerVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="handleSave">保存</el-button>
      </template>
    </el-drawer>

    <!-- 导入 SKILL.md 弹窗 -->
    <el-drawer v-model="importVisible" title="导入标准 SKILL.md" size="min(92vw, 640px)" class="ai-drawer">
      <el-input
        v-model="importText"
        type="textarea"
        :rows="12"
        placeholder="---&#10;code: my-sop&#10;name: 业务规范&#10;description: 触发描述&#10;tools: [kb_hybrid_search]&#10;---&#10;# SOP 正文"
      />
      <template #footer>
        <el-button @click="importVisible = false">取消</el-button>
        <el-button type="primary" :loading="importing" @click="handleImport">解析并导入</el-button>
      </template>
    </el-drawer>

    <!-- 导出预览弹窗 -->
    <el-drawer v-model="exportVisible" title="导出 SKILL.md" size="min(92vw, 640px)" class="ai-drawer">
      <el-input v-model="exportText" type="textarea" :rows="12" readonly />
      <template #footer>
        <el-button @click="exportVisible = false">关闭</el-button>
        <el-button type="primary" @click="copyExport">复制全文</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import { AiTableActions, AiMobileCardList, computeTableActionColumnWidth, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();

const actionColumnWidth = computed(() => computeTableActionColumnWidth(list.value, getRowActions));
import { notifyLongTask, notifySuccess, notifyWarning } from '@web/shared/utils/notify';

function getRowActions(row) {
  return [
    { key: 'edit', label: '编辑', tone: 'primary', handler: () => openEditor(row) },
    { key: 'publish', label: '发布', tone: 'primary', visible: row.status !== 'PUBLISHED', handler: () => handlePublish(row) },
    { key: 'export', label: '导出', tone: 'primary', handler: () => handleExport(row) },
    { key: 'delete', label: '删除', danger: true, handler: () => handleDelete(row) }
  ];
}
import { Plus, Refresh, Upload } from '@element-plus/icons-vue';
import {
  listSkills,
  createSkill,
  updateSkill,
  publishSkill,
  importSkillMd,
  exportSkillMd,
  deleteSkill,
  listTools
} from '@web/shared/src/api/agent';
import { useRefreshSpin } from '@web/shared/src/utils/formUX';

const loading = ref(false);
const saving = ref(false);
const refreshing = ref(false);
const importing = ref(false);
const drawerVisible = ref(false);
const importVisible = ref(false);
const exportVisible = ref(false);
const importText = ref('');
const exportText = ref('');
const formRef = ref(null);

const list = ref([]);
const toolOptions = ref([]);
const filters = reactive({ keyword: '', status: '' });
const form = reactive({
  id: null,
  code: '',
  name: '',
  description: '',
  instructionsMd: '',
  toolCodes: []
});

const rules = {
  code: [{ required: true, message: '请输入技能编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入技能名称', trigger: 'blur' }],
  description: [{ required: true, message: '请输入触发描述', trigger: 'blur' }],
  instructionsMd: [{ required: true, message: '请输入 SOP 正文', trigger: 'blur' }]
};

const { spinning, triggerSpin } = useRefreshSpin();

async function loadData() {
  loading.value = true;
  try {
    const [skills, tools] = await Promise.all([
      listSkills(filters),
      listTools({ enabled: true })
    ]);
    list.value = skills || [];
    toolOptions.value = tools || [];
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
      description: row.description,
      instructionsMd: row.instructionsMd,
      toolCodes: [...(row.toolCodes || [])]
    });
  } else {
    Object.assign(form, {
      id: null,
      code: '',
      name: '',
      description: '',
      instructionsMd: '',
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
      await updateSkill({ ...form });
      notifySuccess('技能已更新');
    } else {
      await createSkill({ ...form });
      notifySuccess('技能草稿已创建');
    }
    drawerVisible.value = false;
    await loadData();
  } finally {
    saving.value = false;
  }
}

async function handlePublish(row) {
  await publishSkill(row.id);
  notifyLongTask({ type: 'success', title: '技能已发布', message: `「${row.name}」已可被 Agent 渐进式加载` });
  await loadData();
}

async function handleImport() {
  if (!importText.value.trim()) {
    notifyWarning('请粘贴 SKILL.md 内容');
    return;
  }
  importing.value = true;
  try {
    await importSkillMd(importText.value);
    notifySuccess('SKILL.md 导入成功');
    importVisible.value = false;
    importText.value = '';
    await loadData();
  } finally {
    importing.value = false;
  }
}

async function handleExport(row) {
  const res = await exportSkillMd(row.id);
  exportText.value = res?.markdown || '';
  exportVisible.value = true;
}

async function copyExport() {
  await navigator.clipboard.writeText(exportText.value);
  notifySuccess('已复制到剪贴板');
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(`确认删除技能「${row.name}」吗？`, '删除确认', { type: 'warning' });
  } catch (err) {
    if (err === 'cancel' || err === 'close') return;
    throw err;
  }
  await deleteSkill(row.id);
  notifySuccess('已删除');
  await loadData();
}

let filterTimer = null;
watch(
  () => [filters.keyword, filters.status],
  () => {
    if (filterTimer) clearTimeout(filterTimer);
    filterTimer = setTimeout(() => loadData(), 300);
  }
);

onMounted(loadData);
</script>

<style scoped>
.skill-manage-page {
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

.head-actions,
.ai-filter-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.filter-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 16px;
  border-radius: var(--ai-radius-card, 0);
  flex-wrap: wrap;
}

.table-wrap {
  padding: 16px;
  border-radius: var(--ai-radius-card, 0);
}

.single-line-cell {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.md-split {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  width: 100%;
}

.md-preview {
  border: 1px solid var(--ai-border-light);
  border-radius: 10px;
  background: var(--ai-bg-subtle);
  display: flex;
  flex-direction: column;
  max-height: 312px;
}

.preview-head {
  padding: 6px 12px;
  font-size: 12px;
  font-weight: 600;
  color: var(--ai-text-secondary);
  border-bottom: 1px solid var(--ai-border-light);
}

.preview-body {
  margin: 0;
  padding: 10px 12px;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  overflow-y: auto;
  color: var(--ai-text-primary);
}

@media (max-width: 767.98px) {
  .md-split {
    grid-template-columns: 1fr;
  }
}
</style>
