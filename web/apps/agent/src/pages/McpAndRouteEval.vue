<template>
  <div class="mcp-eval-page">
    <div class="page-head ai-card-tech">
      <div>
        <h2 class="page-title">
          MCP 工具源与路由评测
        </h2>
        <p class="page-sub">
          动态接入标准 MCP Server（新发现工具默认禁用、标为 WRITE），并持续回归验证 Agent / Skill 路由准确率
        </p>
      </div>
      <div class="head-actions">
        <el-button
          :loading="refreshing"
          @click="handleRefresh"
        >
          <el-icon :class="{ 'is-spinning': spinning }">
            <Refresh />
          </el-icon>
          刷新
        </el-button>
      </div>
    </div>

    <el-tabs
      v-model="activeTab"
      class="ai-card-tech tabs-wrap"
    >
      <!-- Tab 1: MCP 工具源 -->
      <el-tab-pane
        label="MCP 工具源管理"
        name="mcp"
      >
        <div class="tab-toolbar">
          <el-button
            type="primary"
            @click="openMcpDialog()"
          >
            <el-icon><Plus /></el-icon>
            注册 MCP Server
          </el-button>
          <el-button @click="openToolApproveDrawer">
            工具白名单审核（{{ mcpTools.length }}）
          </el-button>
        </div>

        <el-table
          :data="mcpServers"
          stripe
          style="width: 100%"
        >
          <el-table-column
            prop="code"
            label="编码"
            min-width="140"
            show-overflow-tooltip
          />
          <el-table-column
            prop="name"
            label="名称"
            min-width="140"
            show-overflow-tooltip
          />
          <el-table-column
            prop="endpointUrl"
            label="端点 URL"
            min-width="240"
            show-overflow-tooltip
          />
          <el-table-column
            prop="transport"
            label="传输协议"
            width="150"
            align="center"
          />
          <el-table-column
            label="鉴权凭据"
            width="120"
            align="center"
          >
            <template #default>
              <el-tag
                size="small"
                type="info"
              >
                加密托管
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="240"
            align="center"
            fixed="right"
          >
            <template #default="{ row }">
              <el-button
                link
                type="primary"
                :loading="syncingId === row.id"
                @click="handleSyncTools(row)"
              >
                一键同步工具
              </el-button>
              <el-button
                link
                @click="openMcpDialog(row)"
              >
                编辑
              </el-button>
              <el-button
                link
                type="danger"
                @click="handleDeleteMcp(row)"
              >
                删除
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- Tab 2: Agent/Skill 路由回归评测 -->
      <el-tab-pane
        label="路由回归评测"
        name="eval"
      >
        <div class="eval-grid">
          <div class="eval-left">
            <div class="tab-toolbar">
              <el-button
                type="primary"
                @click="caseDialogVisible = true"
              >
                新增评测用例
              </el-button>
              <el-button
                type="success"
                :loading="runningEval"
                @click="handleRunEval"
              >
                一键跑测
              </el-button>
            </div>
            <el-table
              :data="evalCases"
              stripe
              style="width: 100%"
            >
              <el-table-column
                prop="question"
                label="标准测试问句"
                min-width="220"
                show-overflow-tooltip
              />
              <el-table-column
                prop="expectedAgentCode"
                label="期望 Agent"
                width="160"
                show-overflow-tooltip
              />
              <el-table-column
                prop="expectedSkillCode"
                label="期望 Skill"
                width="150"
                show-overflow-tooltip
              />
              <el-table-column
                label="操作"
                width="90"
                align="center"
              >
                <template #default="{ row }">
                  <el-button
                    link
                    type="danger"
                    @click="handleDeleteCase(row)"
                  >
                    删除
                  </el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>

          <div class="eval-right">
            <h4 class="sub-title">
              历史跑测趋势
            </h4>
            <el-table
              :data="evalRuns"
              stripe
              style="width: 100%"
            >
              <el-table-column
                prop="totalCases"
                label="用例数"
                width="80"
                align="center"
              />
              <el-table-column
                label="Agent 命中率"
                width="120"
                align="center"
              >
                <template #default="{ row }">
                  <el-tag
                    type="success"
                    size="small"
                  >
                    {{ ((row.agentAccuracy || 0) * 100).toFixed(1) }}%
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column
                label="Skill 命中率"
                width="120"
                align="center"
              >
                <template #default="{ row }">
                  <el-tag
                    type="primary"
                    size="small"
                  >
                    {{ ((row.skillAccuracy || 0) * 100).toFixed(1) }}%
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column
                prop="avgLatencyMs"
                label="平均耗时(ms)"
                width="120"
                align="center"
              />
            </el-table>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- MCP Server 编辑弹窗 -->
    <el-dialog
      v-model="mcpDialogVisible"
      :title="mcpForm.id ? '编辑 MCP Server' : '注册 MCP Server'"
      width="540px"
    >
      <el-form
        :model="mcpForm"
        label-position="top"
      >
        <el-form-item label="编码">
          <el-input
            v-model="mcpForm.code"
            :disabled="Boolean(mcpForm.id)"
            placeholder="如 crm-mcp"
          />
        </el-form-item>
        <el-form-item label="名称">
          <el-input
            v-model="mcpForm.name"
            placeholder="CRM 业务 MCP"
          />
        </el-form-item>
        <el-form-item label="端点 URL">
          <el-input
            v-model="mcpForm.endpointUrl"
            placeholder="http://localhost:9000/mcp"
          />
        </el-form-item>
        <el-form-item label="传输协议">
          <el-select
            v-model="mcpForm.transport"
            style="width: 100%"
          >
            <el-option
              label="Streamable HTTP"
              value="STREAMABLE_HTTP"
            />
            <el-option
              label="SSE"
              value="SSE"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="鉴权 Header JSON（留空则不修改，AES-GCM 加密存储）">
          <el-input
            v-model="mcpForm.authHeaderJson"
            type="textarea"
            :rows="2"
            placeholder='{"Authorization":"Bearer xxx"}'
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="mcpDialogVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          @click="handleSaveMcp"
        >
          保存
        </el-button>
      </template>
    </el-dialog>

    <!-- MCP 工具白名单审核抽屉 -->
    <el-drawer
      v-model="toolDrawerVisible"
      title="MCP 同步工具安全审核与放行"
      size="560px"
      class="ai-glass-drawer"
    >
      <el-table
        :data="mcpTools"
        stripe
      >
        <el-table-column
          prop="code"
          label="工具编码"
          min-width="150"
          show-overflow-tooltip
        />
        <el-table-column
          prop="targetService"
          label="来源 Server"
          width="110"
          show-overflow-tooltip
        />
        <el-table-column
          prop="riskLevel"
          label="风险级别"
          width="90"
          align="center"
        />
        <el-table-column
          label="白名单放行"
          width="100"
          align="center"
        >
          <template #default="{ row }">
            <el-switch
              :model-value="row.enabled"
              @change="(val) => handleToggleTool(row, val)"
            />
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <!-- 新增路由评测用例弹窗 -->
    <el-dialog
      v-model="caseDialogVisible"
      title="新增路由评测用例"
      width="500px"
    >
      <el-form
        :model="caseForm"
        label-position="top"
      >
        <el-form-item label="标准问句">
          <el-input
            v-model="caseForm.question"
            placeholder="输入业务测试问题"
          />
        </el-form-item>
        <el-form-item label="期望命中 Agent 编码">
          <el-input
            v-model="caseForm.expectedAgentCode"
            placeholder="如 kb-qa-specialist"
          />
        </el-form-item>
        <el-form-item label="期望命中 Skill 编码（可选）">
          <el-input
            v-model="caseForm.expectedSkillCode"
            placeholder="如 kb-qa-sop"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="caseDialogVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          @click="handleSaveCase"
        >
          保存
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus';
import { Plus, Refresh } from '@element-plus/icons-vue';
import {
  listMcpServers,
  saveMcpServer,
  syncMcpTools,
  deleteMcpServer,
  listTools,
  toggleTool,
  listRouteEvalCases,
  createRouteEvalCase,
  deleteRouteEvalCase,
  runRouteEval,
  listRouteEvalRuns
} from '@web/shared/src/api/agent';
import { useRefreshSpin } from '@web/shared/src/utils/formUX';

const activeTab = ref('mcp');
const refreshing = ref(false);
const syncingId = ref(null);
const runningEval = ref(false);
const mcpDialogVisible = ref(false);
const toolDrawerVisible = ref(false);
const caseDialogVisible = ref(false);

const mcpServers = ref([]);
const allTools = ref([]);
const evalCases = ref([]);
const evalRuns = ref([]);

const mcpTools = computed(() => allTools.value.filter((t) => t.sourceType === 'MCP'));

const mcpForm = reactive({
  id: null,
  code: '',
  name: '',
  endpointUrl: '',
  transport: 'STREAMABLE_HTTP',
  authHeaderJson: ''
});

const caseForm = reactive({
  question: '',
  expectedAgentCode: '',
  expectedSkillCode: ''
});

const { spinning, triggerSpin } = useRefreshSpin();

async function loadAll() {
  const [servers, tools, cases, runs] = await Promise.all([
    listMcpServers({}),
    listTools({}),
    listRouteEvalCases(),
    listRouteEvalRuns()
  ]);
  mcpServers.value = servers || [];
  allTools.value = tools || [];
  evalCases.value = cases || [];
  evalRuns.value = runs || [];
}

async function handleRefresh() {
  refreshing.value = true;
  triggerSpin();
  try {
    await loadAll();
  } finally {
    refreshing.value = false;
  }
}

function openMcpDialog(row) {
  if (row) {
    Object.assign(mcpForm, {
      id: row.id,
      code: row.code,
      name: row.name,
      endpointUrl: row.endpointUrl,
      transport: row.transport || 'STREAMABLE_HTTP',
      authHeaderJson: ''
    });
  } else {
    Object.assign(mcpForm, {
      id: null,
      code: '',
      name: '',
      endpointUrl: '',
      transport: 'STREAMABLE_HTTP',
      authHeaderJson: ''
    });
  }
  mcpDialogVisible.value = true;
}

async function handleSaveMcp() {
  await saveMcpServer({ ...mcpForm });
  ElMessage.success('MCP Server 已保存');
  mcpDialogVisible.value = false;
  await loadAll();
}

async function handleSyncTools(row) {
  syncingId.value = row.id;
  try {
    const synced = (await syncMcpTools(row.id)) || [];
    ElNotification.success({
      title: 'MCP 工具同步完成',
      message: `拉取 ${synced.length} 个工具（默认禁用且标为 WRITE），请审核放行`
    });
    await loadAll();
  } finally {
    syncingId.value = null;
  }
}

async function handleDeleteMcp(row) {
  await ElMessageBox.confirm(`确认删除 MCP Server「${row.name}」？`, '删除确认', { type: 'warning' });
  await deleteMcpServer(row.id);
  ElMessage.success('已删除');
  await loadAll();
}

function openToolApproveDrawer() {
  toolDrawerVisible.value = true;
}

async function handleToggleTool(row, val) {
  await toggleTool(row.id, val);
  row.enabled = val;
  ElMessage.success(val ? '已放行启用' : '已禁用');
}

async function handleSaveCase() {
  await createRouteEvalCase({ ...caseForm });
  ElMessage.success('评测用例已添加');
  caseDialogVisible.value = false;
  Object.assign(caseForm, { question: '', expectedAgentCode: '', expectedSkillCode: '' });
  await loadAll();
}

async function handleDeleteCase(row) {
  await deleteRouteEvalCase(row.id);
  ElMessage.success('已删除');
  await loadAll();
}

async function handleRunEval() {
  runningEval.value = true;
  try {
    const run = await runRouteEval();
    ElNotification.success({
      title: '路由回归评测完成',
      message: `Agent 命中率 ${((run?.agentAccuracy || 0) * 100).toFixed(1)}%`
    });
    await loadAll();
  } finally {
    runningEval.value = false;
  }
}

onMounted(loadAll);
</script>

<style scoped>
.mcp-eval-page {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.page-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 16px 20px;
  border-radius: 14px;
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

.tabs-wrap {
  padding: 16px 20px;
  border-radius: 14px;
}

.tab-toolbar {
  display: flex;
  gap: 10px;
  margin-bottom: 12px;
}

.eval-grid {
  display: grid;
  grid-template-columns: 1.2fr 1fr;
  gap: 16px;
}

.sub-title {
  margin: 0 0 12px;
  font-size: 14px;
  color: var(--ai-text-primary);
}
</style>
