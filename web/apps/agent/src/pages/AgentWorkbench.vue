<template>
  <div class="workbench-layout">
    <!-- 左侧会话历史 -->
    <aside class="history-panel ai-card-tech">
      <div class="panel-head">
        <span class="panel-title">运行会话历史</span>
        <el-button text size="small" :loading="historyLoading" @click="loadRuns">
          <el-icon><Refresh /></el-icon>
        </el-button>
      </div>
      <el-skeleton v-if="historyLoading && runs.length === 0" :rows="5" animated />
      <div v-else class="history-list">
        <div
          v-for="r in runs"
          :key="r.id"
          class="history-item"
          :class="{ active: activeRunId === r.id }"
          @click="selectHistoryRun(r)"
        >
          <div class="item-top">
            <span class="item-agent">{{ r.agentName }}</span>
            <el-tag size="small" :type="statusTagType(r.status)">{{ r.status }}</el-tag>
          </div>
          <div class="item-q">{{ r.userMessage }}</div>
          <div class="item-meta">
            <span>{{ r.stepCount }} 步</span>
            <span>{{ r.totalTokens }} tok</span>
          </div>
        </div>
        <div v-if="runs.length === 0" class="empty-tip">暂无历史运行记录</div>
      </div>
    </aside>

    <!-- 中间对话与编排区 -->
    <main class="chat-panel ai-card-tech">
      <div class="chat-header">
        <div class="agent-selector">
          <span class="selector-label">调度智能体</span>
          <el-select v-model="selectedAgentId" placeholder="选择 Agent / Supervisor" style="width: 250px">
            <el-option
              v-for="a in agents"
              :key="a.id"
              :label="`${a.name} (${a.roleType})`"
              :value="a.id"
            />
          </el-select>
        </div>
        <div class="header-actions">
          <el-switch
            v-if="isAdmin"
            v-model="debugMode"
            inline-prompt
            active-text="调试模式"
            inactive-text="标准"
          />
          <el-button
            v-if="activeRunId && !streaming"
            size="small"
            @click="handleReconnect"
          >
            断线重连
          </el-button>
          <el-button v-if="activeRunId" size="small" @click="openTraceDrawer">
            <el-icon><Tickets /></el-icon>
            查看执行轨迹
          </el-button>
          <el-button size="small" @click="startNewChat">新对话</el-button>
        </div>
      </div>

      <div class="chat-body">
        <div v-if="!currentQuestion && !streaming" class="welcome-box">
          <h3>企业智能中枢 · 多 Agent 协作工作台</h3>
          <p>支持 Supervisor 意图路由、渐进式 Skill 加载、跨服务工具透传与高危写操作人工确认。</p>
        </div>

        <template v-else>
          <div class="msg-bubble user-msg">
            <div class="bubble-label">提问</div>
            <div class="bubble-content">{{ currentQuestion }}</div>
          </div>

          <div class="msg-bubble ai-msg">
            <div class="bubble-head">
              <span class="bubble-label">编排执行</span>
              <span v-if="runMeta.status" class="status-pill">{{ runMeta.status }}</span>
            </div>

            <!-- 可折叠思考/Skill/Tool步骤条 -->
            <el-collapse v-if="liveSteps.length > 0" v-model="expandedSteps" class="steps-collapse">
              <el-collapse-item name="steps">
                <template #title>
                  <span class="collapse-title">编排步骤轨迹（{{ liveSteps.length }} 步）</span>
                </template>
                <div class="live-steps">
                  <div v-for="(s, idx) in liveSteps" :key="idx" class="step-row">
                    <span class="step-tag" :class="`type-${s.type}`">{{ s.label }}</span>
                    <span class="step-detail">{{ s.detail }}</span>
                  </div>
                </div>
              </el-collapse-item>
            </el-collapse>

            <!-- WRITE 高危人工确认内联卡片 -->
            <div v-if="pendingApproval" class="approval-card">
              <div class="approval-head">
                <el-icon color="#d97706"><WarningFilled /></el-icon>
                <span>高危写操作需人工确认</span>
              </div>
              <div class="approval-info">
                <div>工具：<strong>{{ pendingApproval.toolName }}</strong> (<code>{{ pendingApproval.toolCode }}</code>)</div>
                <pre class="approval-args">{{ JSON.stringify(pendingApproval.toolArgs || {}, null, 2) }}</pre>
              </div>
              <div class="approval-actions">
                <el-button type="danger" plain size="small" :loading="approving" @click="handleApprove(false)">
                  拒绝中止
                </el-button>
                <el-button type="primary" size="small" :loading="approving" @click="handleApprove(true)">
                  批准并继续执行
                </el-button>
              </div>
            </div>

            <!-- 流式答案区 -->
            <div class="answer-box">
              <span>{{ answerText }}</span>
              <span v-if="streaming" class="ai-stream-cursor" />
            </div>
          </div>
        </template>
      </div>

      <div class="chat-footer">
        <el-input
          v-model="promptInput"
          type="textarea"
          :rows="2"
          placeholder="输入业务问题，例如：查询近期告警并给出排障建议，或检索知识库规范..."
          @keydown.enter.exact.prevent="handleSend"
        />
        <div class="footer-btns">
          <el-button v-if="streaming" type="danger" plain @click="handleStop">
            停止生成
          </el-button>
          <el-button v-else type="primary" :disabled="!promptInput.trim() || !selectedAgentId" @click="handleSend">
            发送执行
          </el-button>
        </div>
      </div>
    </main>

    <!-- 右侧毛玻璃轨迹抽屉（含管理员调试瀑布图与单步 Replay） -->
    <el-drawer
      v-model="traceDrawerVisible"
      title="执行轨迹与调试瀑布图"
      size="540px"
      class="ai-glass-drawer"
    >
      <div v-if="traceSummary" class="trace-summary">
        <div class="sum-item"><span>状态</span><strong>{{ traceSummary.status }}</strong></div>
        <div class="sum-item"><span>步数</span><strong>{{ traceSummary.stepCount }}</strong></div>
        <div class="sum-item"><span>Token</span><strong>{{ traceSummary.totalTokens }}</strong></div>
        <div class="sum-item"><span>耗时</span><strong>{{ traceSummary.latencyMs }} ms</strong></div>
      </div>
      <el-timeline class="trace-timeline">
        <el-timeline-item
          v-for="st in traceSteps"
          :key="st.id"
          :timestamp="`Step #${st.stepNo} · ${st.agentCode} · ${st.latencyMs}ms`"
          placement="top"
        >
          <div class="trace-card">
            <div class="trace-type">
              <el-tag size="small">{{ st.stepType }}</el-tag>
              <span v-if="st.skillCode" class="code-chip">Skill: {{ st.skillCode }}</span>
              <span v-if="st.toolCode" class="code-chip">Tool: {{ st.toolCode }}</span>
              <el-tag v-if="st.guardrailAction && st.guardrailAction !== 'NONE'" size="small" type="danger">
                {{ st.guardrailAction }}
              </el-tag>
              <el-tag v-if="st.approvalStatus !== 'NONE'" size="small" type="warning">
                {{ st.approvalStatus }}
              </el-tag>
              <el-button
                v-if="debugMode && isAdmin"
                link
                type="primary"
                size="small"
                style="margin-left: auto"
                @click="handleReplay(st.stepNo)"
              >
                从此步重跑
              </el-button>
            </div>
            <!-- 耗时瀑布条 -->
            <div v-if="debugMode" class="waterfall-track">
              <div
                class="waterfall-bar"
                :style="{ width: waterfallWidth(st.latencyMs) }"
              />
            </div>
            <div v-if="st.toolArgsJson" class="trace-sub">入参：{{ st.toolArgsJson }}</div>
            <div class="trace-result">{{ st.toolResultSummary }}</div>
          </div>
        </el-timeline-item>
      </el-timeline>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElNotification } from 'element-plus';
import { Refresh, Tickets, WarningFilled } from '@element-plus/icons-vue';
import {
  listAgents,
  listAgentRuns,
  getAgentRunSteps,
  approveAgentRun,
  cancelAgentRun,
  streamAgentRun,
  reconnectAgentRunStream,
  replayAgentRun
} from '@web/shared/src/api/agent';
import { hasPermission } from '@web/shared/src/utils/permission';

const isAdmin = computed(() => hasPermission('agent:manage:edit'));
const debugMode = ref(false);

const agents = ref([]);
const selectedAgentId = ref(null);
const runs = ref([]);
const historyLoading = ref(false);

const activeRunId = ref(null);
const currentQuestion = ref('');
const answerText = ref('');
const promptInput = ref('');
const streaming = ref(false);
const approving = ref(false);
const expandedSteps = ref(['steps']);
const liveSteps = ref([]);
const pendingApproval = ref(null);
const runMeta = reactive({ status: '', stepCount: 0, totalTokens: 0, latencyMs: 0 });

const traceDrawerVisible = ref(false);
const traceSteps = ref([]);
const traceSummary = ref(null);

let abortController = null;

function statusTagType(status) {
  if (status === 'COMPLETED') return 'success';
  if (status === 'WAITING_APPROVAL') return 'warning';
  if (status === 'FAILED' || status === 'ABORTED') return 'danger';
  return 'info';
}

async function initData() {
  const list = (await listAgents({ enabled: true })) || [];
  agents.value = list;
  if (list.length > 0 && !selectedAgentId.value) {
    selectedAgentId.value = list[0].id;
  }
  await loadRuns();
}

async function loadRuns() {
  historyLoading.value = true;
  try {
    const res = await listAgentRuns({ pageNum: 1, pageSize: 20 });
    runs.value = res?.records || [];
  } finally {
    historyLoading.value = false;
  }
}

function startNewChat() {
  activeRunId.value = null;
  currentQuestion.value = '';
  answerText.value = '';
  liveSteps.value = [];
  pendingApproval.value = null;
  Object.assign(runMeta, { status: '', stepCount: 0, totalTokens: 0, latencyMs: 0 });
}

async function selectHistoryRun(row) {
  activeRunId.value = row.id;
  currentQuestion.value = row.userMessage;
  answerText.value = row.finalAnswer || '';
  pendingApproval.value = null;
  Object.assign(runMeta, {
    status: row.status,
    stepCount: row.stepCount,
    totalTokens: row.totalTokens,
    latencyMs: row.latencyMs
  });
  const steps = (await getAgentRunSteps(row.id)) || [];
  liveSteps.value = steps.map((s) => ({
    type: s.stepType,
    label: s.stepType,
    detail: s.toolCode || s.skillCode || s.toolResultSummary || ''
  }));
  const pending = steps.find((s) => s.approvalStatus === 'PENDING');
  if (row.status === 'WAITING_APPROVAL' && pending) {
    let parsedArgs = {};
    try {
      parsedArgs = JSON.parse(pending.toolArgsJson || '{}');
    } catch {
      // ignore malformed JSON
    }
    pendingApproval.value = {
      runId: row.id,
      stepId: pending.id,
      toolCode: pending.toolCode,
      toolName: pending.toolCode,
      toolArgs: parsedArgs
    };
  }
}

async function handleSend() {
  const q = promptInput.value.trim();
  if (!q || !selectedAgentId.value || streaming.value) return;

  promptInput.value = '';
  currentQuestion.value = q;
  answerText.value = '';
  liveSteps.value = [];
  pendingApproval.value = null;
  Object.assign(runMeta, { status: 'RUNNING', stepCount: 0, totalTokens: 0, latencyMs: 0 });
  streaming.value = true;
  abortController = new AbortController();

  try {
    await streamAgentRun(
      { agentId: selectedAgentId.value, message: q },
      {
        signal: abortController.signal,
        onEvent: (eventName, data) => {
          if (eventName === 'meta') {
            activeRunId.value = data.runId;
          } else if (eventName === 'thinking') {
            liveSteps.value.push({ type: 'THINKING', label: `思考 #${data.stepNo}`, detail: data.thought });
          } else if (eventName === 'skill_loaded') {
            liveSteps.value.push({
              type: 'SKILL',
              label: `加载 Skill: ${data.skillName}`,
              detail: `解锁工具: ${(data.unlockedTools || []).join(', ') || '无'}`
            });
          } else if (eventName === 'tool_call') {
            liveSteps.value.push({
              type: 'TOOL',
              label: `调用 ${data.toolCode}`,
              detail: JSON.stringify(data.args || {})
            });
          } else if (eventName === 'tool_result') {
            liveSteps.value.push({
              type: 'RESULT',
              label: `返回 ${data.toolCode}`,
              detail: data.summary
            });
          } else if (eventName === 'approval_required') {
            pendingApproval.value = data;
          } else if (eventName === 'token') {
            answerText.value += data.delta || '';
          } else if (eventName === 'done') {
            Object.assign(runMeta, data);
          } else if (eventName === 'error') {
            ElMessage.error(data.message || '执行异常');
          }
        }
      }
    );
  } catch (err) {
    if (err.name !== 'AbortError') {
      ElMessage.error(err.message || '流式连接中断');
    }
  } finally {
    streaming.value = false;
    abortController = null;
    await loadRuns();
  }
}

async function handleStop() {
  if (activeRunId.value) {
    await cancelAgentRun(activeRunId.value).catch(() => {});
  }
  abortController?.abort();
  streaming.value = false;
  ElMessage.info('已停止生成');
}

async function handleApprove(approved) {
  if (!pendingApproval.value) return;
  approving.value = true;
  try {
    const res = await approveAgentRun({
      runId: pendingApproval.value.runId,
      stepId: pendingApproval.value.stepId,
      approved,
      comment: approved ? '工作台确认执行' : '工作台拒绝执行'
    });
    pendingApproval.value = null;
    answerText.value = res?.finalAnswer || answerText.value;
    Object.assign(runMeta, {
      status: res?.status || 'COMPLETED',
      stepCount: res?.stepCount || runMeta.stepCount,
      totalTokens: res?.totalTokens || runMeta.totalTokens,
      latencyMs: res?.latencyMs || runMeta.latencyMs
    });
    ElNotification({
      type: approved ? 'success' : 'warning',
      title: approved ? '已批准并恢复执行' : '已拒绝高危操作',
      message: `任务状态：${runMeta.status}`
    });
    await loadRuns();
  } finally {
    approving.value = false;
  }
}

async function openTraceDrawer() {
  if (!activeRunId.value) return;
  traceSteps.value = (await getAgentRunSteps(activeRunId.value)) || [];
  traceSummary.value = { ...runMeta };
  traceDrawerVisible.value = true;
}

function waterfallWidth(ms) {
  const total = Math.max(traceSummary.value?.latencyMs || 1, 1);
  const pct = Math.min(100, Math.max(6, Math.round(((ms || 0) / total) * 100)));
  return `${pct}%`;
}

async function handleReconnect() {
  if (!activeRunId.value || streaming.value) return;
  streaming.value = true;
  answerText.value = '';
  liveSteps.value = [];
  pendingApproval.value = null;
  try {
    await reconnectAgentRunStream(activeRunId.value, {
      onEvent: (eventName, data) => {
        if (eventName === 'skill_loaded') {
          liveSteps.value.push({ type: 'SKILL', label: `加载 Skill: ${data.skillName}`, detail: '' });
        } else if (eventName === 'tool_call') {
          liveSteps.value.push({ type: 'TOOL', label: `调用 ${data.toolCode}`, detail: JSON.stringify(data.args || {}) });
        } else if (eventName === 'tool_result') {
          liveSteps.value.push({ type: 'RESULT', label: `返回 ${data.toolCode}`, detail: data.summary });
        } else if (eventName === 'approval_required') {
          pendingApproval.value = data;
        } else if (eventName === 'token') {
          answerText.value += data.delta || '';
        } else if (eventName === 'done') {
          Object.assign(runMeta, data);
        }
      }
    });
    ElMessage.success('断线状态已同步');
  } finally {
    streaming.value = false;
  }
}

async function handleReplay(fromStepNo) {
  if (!activeRunId.value) return;
  const branch = await replayAgentRun(activeRunId.value, fromStepNo);
  ElNotification.success({
    title: '分支重跑完成',
    message: `新会话 #${branch?.id} 状态：${branch?.status}`
  });
  traceDrawerVisible.value = false;
  await loadRuns();
  if (branch) {
    await selectHistoryRun(branch);
  }
}

onMounted(initData);
</script>

<style scoped>
.workbench-layout {
  display: grid;
  grid-template-columns: 270px 1fr;
  gap: 14px;
  height: calc(100vh - 130px);
  min-height: 560px;
}

.history-panel,
.chat-panel {
  border-radius: 14px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.panel-head,
.chat-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 14px 16px;
  border-bottom: 1px solid var(--ai-border-subtle);
}

.panel-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.history-list {
  flex: 1;
  overflow-y: auto;
  padding: 10px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.history-item {
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid var(--ai-border-subtle);
  cursor: pointer;
  transition: all 0.2s;
}

.history-item.active,
.history-item:hover {
  border-color: var(--ai-primary);
  background: var(--ai-bg-elevated);
}

.item-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 4px;
}

.item-agent {
  font-size: 12px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.item-q {
  font-size: 12px;
  color: var(--ai-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.item-meta {
  display: flex;
  justify-content: space-between;
  font-size: 11px;
  color: var(--ai-text-muted);
  margin-top: 4px;
}

.agent-selector {
  display: flex;
  align-items: center;
  gap: 10px;
}

.selector-label {
  font-size: 13px;
  font-weight: 500;
  color: var(--ai-text-secondary);
}

.header-actions {
  display: flex;
  gap: 8px;
}

.chat-body {
  flex: 1;
  overflow-y: auto;
  padding: 18px 20px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.welcome-box {
  margin: auto;
  text-align: center;
  max-width: 480px;
  color: var(--ai-text-secondary);
}

.msg-bubble {
  padding: 14px 16px;
  border-radius: 10px;
  border: 1px solid var(--ai-border-subtle);
}

.user-msg {
  background: var(--ai-bg-elevated);
}

.ai-msg {
  background: var(--ai-bg-surface);
}

.bubble-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
}

.bubble-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--ai-primary);
  margin-bottom: 4px;
}

.status-pill {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--ai-bg-elevated);
  color: var(--ai-text-secondary);
}

.steps-collapse {
  margin: 8px 0 12px;
}

.live-steps {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.step-row {
  display: flex;
  gap: 8px;
  font-size: 12px;
  align-items: flex-start;
}

.step-tag {
  padding: 1px 8px;
  border-radius: 999px;
  background: rgba(59, 130, 246, 0.14);
  color: var(--ai-primary);
  white-space: nowrap;
}

.step-detail {
  color: var(--ai-text-secondary);
  word-break: break-word;
}

.approval-card {
  border: 1px solid #f59e0b;
  background: rgba(245, 158, 11, 0.08);
  border-radius: 10px;
  padding: 12px 14px;
  margin-bottom: 12px;
}

.approval-head {
  display: flex;
  align-items: center;
  gap: 6px;
  font-weight: 600;
  font-size: 13px;
  margin-bottom: 8px;
}

.approval-args {
  margin: 6px 0;
  padding: 8px;
  border-radius: 8px;
  background: var(--ai-bg-elevated);
  font-size: 12px;
  overflow-x: auto;
}

.approval-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.answer-box {
  font-size: 14px;
  line-height: 1.7;
  white-space: pre-wrap;
  color: var(--ai-text-primary);
}

.ai-stream-cursor {
  display: inline-block;
  width: 8px;
  height: 15px;
  background: var(--ai-primary);
  margin-left: 4px;
  vertical-align: middle;
  animation: pulse-cursor 0.9s infinite;
}

@keyframes pulse-cursor {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.2; }
}

.chat-footer {
  padding: 12px 16px;
  border-top: 1px solid var(--ai-border-subtle);
  display: flex;
  gap: 10px;
  align-items: flex-end;
}

.footer-btns {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.trace-summary {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 8px;
  margin-bottom: 16px;
}

.sum-item {
  padding: 10px;
  border-radius: 10px;
  background: var(--ai-bg-elevated);
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
}

.trace-card {
  padding: 10px;
  border-radius: 8px;
  border: 1px solid var(--ai-border-subtle);
}

.trace-type {
  display: flex;
  gap: 6px;
  align-items: center;
  flex-wrap: wrap;
  margin-bottom: 6px;
}

.code-chip {
  font-size: 12px;
  font-family: monospace;
  color: var(--ai-text-secondary);
}

.trace-sub,
.trace-result {
  font-size: 12px;
  color: var(--ai-text-secondary);
  white-space: pre-wrap;
  word-break: break-word;
}

.waterfall-track {
  height: 6px;
  border-radius: 999px;
  background: var(--ai-bg-elevated);
  margin: 6px 0;
  overflow: hidden;
}

.waterfall-bar {
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, var(--ai-primary), #38bdf8);
}

.empty-tip {
  text-align: center;
  color: var(--ai-text-muted);
  font-size: 12px;
  padding: 20px 0;
}
</style>
