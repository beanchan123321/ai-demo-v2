<template>
  <div class="workbench-layout tm-page">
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
              <div class="bubble-head-right">
                <el-button
                  v-if="answerText && !streaming"
                  text
                  size="small"
                  @click="copyAnswer"
                >
                  复制回答
                </el-button>
                <span v-if="runMeta.status" class="status-pill">{{ runMeta.status }}</span>
              </div>
            </div>

            <!-- 可折叠思考/Skill/Tool步骤条 -->
            <el-collapse v-if="liveSteps.length > 0" v-model="expandedSteps" class="steps-collapse">
              <el-collapse-item name="steps">
                <template #title>
                  <span class="collapse-title">编排步骤轨迹（{{ liveSteps.length }} 步）</span>
                </template>
                <div class="live-steps">
                  <div v-for="(s, idx) in liveSteps" :key="idx" class="step-card" :class="`card-${s.type}`">
                    <div class="step-card-head">
                      <span class="step-tag" :class="`type-${s.type}`">{{ s.label }}</span>
                      <span v-if="s.title" class="step-title">{{ s.title }}</span>
                    </div>
                    <div v-if="s.badges && s.badges.length > 0" class="step-badges">
                      <el-tag v-for="b in s.badges" :key="b" size="small" effect="plain" type="info">
                        {{ b }}
                      </el-tag>
                    </div>
                    <div v-if="s.kvItems && s.kvItems.length > 0" class="step-kv-list">
                      <div v-for="kv in s.kvItems" :key="kv.key" class="step-kv-item">
                        <span class="kv-key">{{ kv.key }}</span>
                        <span class="kv-val">{{ kv.value }}</span>
                      </div>
                    </div>
                    <div v-if="s.text" class="step-detail">{{ s.text }}</div>
                    <details v-if="debugMode && isAdmin && s.prettyJson" class="step-json-details">
                      <summary>查看结构化数据 (JSON)</summary>
                      <pre class="step-json-pre">{{ s.prettyJson }}</pre>
                    </details>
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

            <!-- 流式答案区（Markdown + 自动解包 ReAct JSON） -->
            <div class="answer-box">
              <!-- eslint-disable vue/no-v-html -->
              <div v-if="renderedAnswerHtml" class="answer-markdown" v-html="renderedAnswerHtml" />
              <!-- eslint-enable vue/no-v-html -->
              <span v-else-if="streaming" class="answer-placeholder">正在编排思考中...</span>
              <span v-if="streaming" class="ai-stream-cursor" />
            </div>

            <!-- CLARIFY 2+1 意图澄清选项组 -->
            <div v-if="responseType === 'CLARIFY' && actionPayload?.options?.length" class="clarify-card">
              <div class="clarify-head">
                <span>请确认您的具体意图</span>
                <el-tag v-if="cardLocked && cardResolution" size="small" type="info" effect="plain">
                  {{ cardResolution }}
                </el-tag>
              </div>
              <div class="clarify-options">
                <el-button
                  v-for="opt in actionPayload.options"
                  :key="opt.id"
                  size="small"
                  :plain="opt.id !== 'OTHER'"
                  :text="opt.id === 'OTHER'"
                  :type="opt.id === 'OTHER' ? 'info' : 'primary'"
                  :class="{ 'clarify-other-btn': opt.id === 'OTHER' }"
                  :disabled="cardLocked || streaming"
                  @click="handleClarifySelect(opt)"
                >
                  {{ opt.label }}
                </el-button>
              </div>
            </div>

            <!-- CONFIRM_REQUIRED 高危写操作二次确认卡片 -->
            <div v-if="responseType === 'CONFIRM_REQUIRED' && actionPayload" class="confirm-card">
              <div class="confirm-head">
                <div class="confirm-title">
                  <el-icon color="#d97706"><WarningFilled /></el-icon>
                  <span>高危操作二次确认</span>
                </div>
                <el-tag
                  v-if="cardLocked && cardResolution"
                  size="small"
                  :type="cardResolution === '已确认' ? 'success' : 'info'"
                  effect="plain"
                >
                  {{ cardResolution }}
                </el-tag>
              </div>
              <div class="confirm-grid">
                <div class="confirm-row">
                  <span class="confirm-label">待执行动作</span>
                  <span class="confirm-value">
                    {{ actionPayload.actionName || actionPayload.actionCode || '-' }}
                    <code v-if="actionPayload.actionCode">({{ actionPayload.actionCode }})</code>
                  </span>
                </div>
                <div class="confirm-row">
                  <span class="confirm-label">目标对象</span>
                  <span class="confirm-value">{{ actionPayload.target || '-' }}</span>
                </div>
                <div class="confirm-row">
                  <span class="confirm-label">核心参数</span>
                  <pre class="confirm-params">{{ formatJsonPretty(actionPayload.params || {}) }}</pre>
                </div>
                <div class="confirm-row">
                  <span class="confirm-label">预期影响</span>
                  <span class="confirm-value">{{ actionPayload.impact || '将对目标对象执行变更操作' }}</span>
                </div>
              </div>
              <div class="confirm-actions">
                <el-button size="small" :disabled="cardLocked || streaming" @click="handleConfirmDecision(false)">
                  {{ actionPayload.cancelButtonLabel }}
                </el-button>
                <el-button
                  type="primary"
                  size="small"
                  :disabled="cardLocked || streaming"
                  @click="handleConfirmDecision(true)"
                >
                  {{ actionPayload.confirmButtonLabel }}
                </el-button>
              </div>
            </div>
          </div>

          <!-- 生成期间打断补充的会话消息 -->
          <div v-for="sup in supplements" :key="sup.id" class="msg-bubble user-msg supplement-msg">
            <div class="bubble-head">
              <span class="bubble-label">补充输入</span>
              <el-tag
                size="small"
                :type="sup.status === 'APPLIED' ? 'success' : 'warning'"
                effect="plain"
              >
                {{ sup.status === 'APPLIED' ? '已纳入推理' : '已补充，将在当前步骤后纳入推理' }}
              </el-tag>
            </div>
            <div class="bubble-content">{{ sup.text }}</div>
          </div>
        </template>
      </div>

      <div class="chat-footer">
        <el-input
          ref="inputRef"
          v-model="promptInput"
          type="textarea"
          :rows="2"
          :placeholder="inputPlaceholder"
          @keydown.enter.exact.prevent="handleSend"
        />
        <div class="footer-btns">
          <el-button v-if="streaming" type="danger" plain @click="handleStop">
            停止生成
          </el-button>
          <el-button
            type="primary"
            :disabled="!promptInput.trim() || !selectedAgentId"
            @click="handleSend"
          >
            {{ streaming ? '补充发送' : '发送执行' }}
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
            <div v-if="st.toolArgsJson" class="trace-sub">
              <span class="trace-field-label">入参</span>
              <pre class="trace-pre">{{ formatJsonPretty(st.toolArgsJson) }}</pre>
            </div>
            <div v-if="st.toolResultSummary" class="trace-result">
              <span class="trace-field-label">结果</span>
              <pre v-if="isJsonText(st.toolResultSummary)" class="trace-pre">{{ formatJsonPretty(st.toolResultSummary) }}</pre>
              <span v-else>{{ st.toolResultSummary }}</span>
            </div>
          </div>
        </el-timeline-item>
      </el-timeline>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue';
import { notifyLongTask, notifySuccess, notifyWarning, notifyError, notifyInfo } from '@web/shared/utils/notify';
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
import { normalizeResponseType } from '../types/chat';
import {
  formatHistorySteps,
  formatJsonPretty,
  formatLiveEvent,
  renderSafeMarkdown,
  tryParseJson,
  unwrapAgentAnswer
} from '../utils/workbenchFormatter';

const isAdmin = computed(() => hasPermission('agent:manage:edit'));
const renderedAnswerHtml = computed(() => renderSafeMarkdown(unwrapAgentAnswer(answerText.value)));
const isJsonText = (val) => tryParseJson(val) !== null;

async function copyAnswer() {
  const clean = unwrapAgentAnswer(answerText.value);
  if (!clean) return;
  try {
    await navigator.clipboard.writeText(clean);
    notifySuccess('已复制回答内容');
  } catch {
    notifyWarning('当前浏览器不支持自动复制');
  }
}
const debugMode = ref(false);

const agents = ref([]);
const selectedAgentId = ref(null);
const runs = ref([]);
const historyLoading = ref(false);

const DEFAULT_PLACEHOLDER = '输入业务问题，例如：查询近期告警并给出排障建议，或检索知识库规范...';

function createSessionId() {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `sess-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
}

const activeRunId = ref(null);
const sessionId = ref(createSessionId());
const currentQuestion = ref('');
const answerText = ref('');
const promptInput = ref('');
const inputRef = ref(null);
const inputPlaceholder = ref(DEFAULT_PLACEHOLDER);
const streaming = ref(false);
const approving = ref(false);
const expandedSteps = ref(['steps']);
const liveSteps = ref([]);
const pendingApproval = ref(null);
const responseType = ref('ANSWER');
const actionPayload = ref(null);
const cardLocked = ref(false);
const cardResolution = ref('');
const supplements = ref([]);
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
  sessionId.value = createSessionId();
  currentQuestion.value = '';
  answerText.value = '';
  liveSteps.value = [];
  pendingApproval.value = null;
  responseType.value = 'ANSWER';
  actionPayload.value = null;
  cardLocked.value = false;
  cardResolution.value = '';
  supplements.value = [];
  inputPlaceholder.value = DEFAULT_PLACEHOLDER;
  Object.assign(runMeta, { status: '', stepCount: 0, totalTokens: 0, latencyMs: 0 });
}

async function selectHistoryRun(row) {
  activeRunId.value = row.id;
  currentQuestion.value = row.userMessage;
  answerText.value = row.finalAnswer || '';
  pendingApproval.value = null;
  responseType.value = normalizeResponseType(row.responseType);
  actionPayload.value = row.actionPayload || null;
  cardLocked.value = true;
  cardResolution.value = '';
  supplements.value = [];
  Object.assign(runMeta, {
    status: row.status,
    stepCount: row.stepCount,
    totalTokens: row.totalTokens,
    latencyMs: row.latencyMs
  });
  const steps = (await getAgentRunSteps(row.id)) || [];
  liveSteps.value = formatHistorySteps(steps);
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

function markQueuedSupplementsApplied() {
  supplements.value.forEach((s) => {
    if (s.status === 'QUEUED_SUPPLEMENT') {
      s.status = 'APPLIED';
    }
  });
}

async function sendMessageText(q) {
  if (!q || !selectedAgentId.value) return;
  inputPlaceholder.value = DEFAULT_PLACEHOLDER;

  // 生成期间允许打断补充：不中断当前 SSE，直接排队补充
  if (streaming.value) {
    supplements.value.push({
      id: `sup-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
      text: q,
      status: 'QUEUED_SUPPLEMENT'
    });
    try {
      await streamAgentRun(
        { agentId: selectedAgentId.value, message: q, sessionId: sessionId.value },
        { onEvent: () => {} }
      );
    } catch (err) {
      notifyError(err.message || '补充输入发送失败');
    }
    return;
  }

  currentQuestion.value = q;
  answerText.value = '';
  liveSteps.value = [];
  pendingApproval.value = null;
  responseType.value = 'ANSWER';
  actionPayload.value = null;
  cardLocked.value = false;
  cardResolution.value = '';
  supplements.value = [];
  Object.assign(runMeta, { status: 'RUNNING', stepCount: 0, totalTokens: 0, latencyMs: 0 });
  streaming.value = true;
  abortController = new AbortController();

  try {
    await streamAgentRun(
      { agentId: selectedAgentId.value, message: q, sessionId: sessionId.value },
      {
        signal: abortController.signal,
        onEvent: (eventName, data) => {
          if (eventName === 'meta') {
            activeRunId.value = data.runId;
          } else if (eventName === 'supplement_applied') {
            markQueuedSupplementsApplied();
          } else if (['thinking', 'skill_loaded', 'tool_call', 'tool_result'].includes(eventName)) {
            markQueuedSupplementsApplied();
            const formatted = formatLiveEvent(eventName, data);
            if (formatted) liveSteps.value.push(formatted);
          } else if (eventName === 'approval_required') {
            pendingApproval.value = data;
          } else if (eventName === 'token') {
            markQueuedSupplementsApplied();
            answerText.value += data.delta || '';
          } else if (eventName === 'done') {
            Object.assign(runMeta, data);
            responseType.value = normalizeResponseType(data?.responseType);
            actionPayload.value = data?.actionPayload || null;
            cardLocked.value = false;
            cardResolution.value = '';
          } else if (eventName === 'error') {
            notifyError(data.message || '执行异常');
          }
        }
      }
    );
  } catch (err) {
    if (err.name !== 'AbortError') {
      notifyError(err.message || '流式连接中断');
    }
  } finally {
    streaming.value = false;
    abortController = null;
    await loadRuns();
  }
}

async function handleSend() {
  const q = promptInput.value.trim();
  if (!q || !selectedAgentId.value) return;
  promptInput.value = '';
  await sendMessageText(q);
}

async function handleClarifySelect(opt) {
  if (cardLocked.value || streaming.value) return;
  cardLocked.value = true;
  if (opt.id === 'OTHER') {
    cardResolution.value = '已选择：其他补充说明';
    inputPlaceholder.value = '请补充说明您的具体需求...';
    await nextTick();
    inputRef.value?.focus();
    return;
  }
  cardResolution.value = `已选择：${opt.label}`;
  await sendMessageText(opt.label);
}

async function handleConfirmDecision(confirmed) {
  if (cardLocked.value || streaming.value) return;
  cardLocked.value = true;
  cardResolution.value = confirmed ? '已确认' : '已取消';
  // 回传 token 由后端随 actionPayload 下发，与后端识别词表同源，前端不持有副本
  const token = confirmed ? actionPayload.value?.confirmReplyToken : actionPayload.value?.cancelReplyToken;
  if (!token) {
    cardLocked.value = false;
    notifyInfo('确认参数缺失，请刷新页面后重试');
    return;
  }
  await sendMessageText(token);
}

async function handleStop() {
  if (activeRunId.value) {
    await cancelAgentRun(activeRunId.value).catch(() => {});
  }
  abortController?.abort();
  streaming.value = false;
  notifyInfo('已停止生成');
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
    notifyLongTask({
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
        if (['thinking', 'skill_loaded', 'tool_call', 'tool_result'].includes(eventName)) {
          const formatted = formatLiveEvent(eventName, data);
          if (formatted) liveSteps.value.push(formatted);
        } else if (eventName === 'approval_required') {
          pendingApproval.value = data;
        } else if (eventName === 'token') {
          answerText.value += data.delta || '';
        } else if (eventName === 'done') {
          Object.assign(runMeta, data);
        }
      }
    });
    notifySuccess('断线状态已同步');
  } finally {
    streaming.value = false;
  }
}

async function handleReplay(fromStepNo) {
  if (!activeRunId.value) return;
  const branch = await replayAgentRun(activeRunId.value, fromStepNo);
  notifyLongTask({ type: 'success',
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
  border-radius: var(--ai-radius-card, 0);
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

.bubble-head-right {
  display: flex;
  align-items: center;
  gap: 8px;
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
  gap: 8px;
}

.step-card {
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--ai-border-subtle);
  background: var(--ai-bg-elevated);
  font-size: 12px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.step-card-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.step-title {
  font-weight: 600;
  color: var(--ai-text-primary);
}

.step-tag {
  padding: 1px 8px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--ai-color-primary) 14%, transparent);
  color: var(--ai-primary);
  white-space: nowrap;
  font-weight: 500;
}

.step-tag.type-SKILL {
  background: color-mix(in srgb, var(--ai-color-info) 14%, transparent);
  color: var(--ai-color-info);
}

.step-tag.type-TOOL {
  background: color-mix(in srgb, var(--ai-color-primary) 14%, transparent);
  color: var(--ai-color-primary);
}

.step-tag.type-RESULT {
  background: color-mix(in srgb, var(--ai-color-success) 14%, transparent);
  color: var(--ai-color-success);
}

.step-tag.type-THINKING {
  background: color-mix(in srgb, var(--ai-text-muted) 16%, transparent);
  color: var(--ai-text-secondary);
}

.step-badges {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.step-kv-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.step-kv-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border-radius: 6px;
  background: var(--ai-bg-surface);
  border: 1px solid var(--ai-border-subtle);
  max-width: 100%;
}

.kv-key {
  color: var(--ai-text-muted);
  font-family: monospace;
}

.kv-val {
  color: var(--ai-text-primary);
  word-break: break-all;
}

.step-detail {
  color: var(--ai-text-secondary);
  overflow-wrap: anywhere;
  line-height: 1.5;
}

.step-json-details summary {
  cursor: pointer;
  color: var(--ai-primary);
  font-size: 11px;
  user-select: none;
}

.step-json-pre,
.trace-pre {
  margin: 6px 0 0;
  padding: 8px 10px;
  border-radius: 6px;
  background: var(--ai-bg-faint);
  border: 1px solid var(--ai-border-subtle);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 11px;
  line-height: 1.5;
  overflow-x: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.approval-card {
  border: 1px solid var(--ai-color-warning-strong);
  background: color-mix(in srgb, var(--ai-color-warning-strong) 8%, transparent);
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

.clarify-card,
.confirm-card {
  margin-top: 12px;
  padding: 12px 14px;
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-light);
  border-radius: 10px;
}

.clarify-head,
.confirm-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.clarify-options {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}

.clarify-other-btn {
  color: var(--ai-text-muted);
}

.confirm-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.confirm-grid {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 12px;
  font-size: 13px;
}

.confirm-row {
  display: grid;
  grid-template-columns: 88px 1fr;
  gap: 8px;
  align-items: start;
}

.confirm-label {
  color: var(--ai-text-muted);
}

.confirm-value {
  color: var(--ai-text-primary);
  overflow-wrap: anywhere;
}

.confirm-params {
  margin: 0;
  padding: 6px 8px;
  border-radius: 6px;
  background: var(--ai-bg-faint);
  border: 1px solid var(--ai-border-light);
  font-size: 12px;
  overflow-x: auto;
}

.confirm-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.supplement-msg .bubble-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 4px;
}

.answer-box {
  font-size: 14px;
  line-height: 1.7;
  color: var(--ai-text-primary);
}

.answer-placeholder {
  color: var(--ai-text-muted);
  font-size: 13px;
}

.answer-markdown :deep(h1),
.answer-markdown :deep(h2),
.answer-markdown :deep(h3),
.answer-markdown :deep(h4) {
  margin: 12px 0 6px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.answer-markdown :deep(p) {
  margin: 6px 0;
}

.answer-markdown :deep(.md-list) {
  margin: 6px 0;
  padding-left: 20px;
}

.answer-markdown :deep(.md-quote) {
  margin: 8px 0;
  padding: 6px 12px;
  border-left: 3px solid var(--ai-primary);
  background: var(--ai-bg-elevated);
  color: var(--ai-text-secondary);
}

.answer-markdown :deep(.md-inline-code) {
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--ai-bg-elevated);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}

.answer-markdown :deep(.md-code-wrap) {
  margin: 8px 0;
  border-radius: 8px;
  border: 1px solid var(--ai-border-subtle);
  background: var(--ai-bg-faint);
  overflow: hidden;
}

.answer-markdown :deep(.md-code-lang) {
  padding: 4px 10px;
  font-size: 11px;
  color: var(--ai-text-muted);
  border-bottom: 1px solid var(--ai-border-subtle);
  text-transform: uppercase;
}

.answer-markdown :deep(.md-code) {
  margin: 0;
  padding: 10px 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.55;
  overflow-x: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.answer-markdown :deep(.md-table-wrap) {
  margin: 8px 0;
  overflow-x: auto;
}

.answer-markdown :deep(.md-table) {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.answer-markdown :deep(.md-table th),
.answer-markdown :deep(.md-table td) {
  padding: 6px 10px;
  border: 1px solid var(--ai-border-subtle);
  text-align: left;
}

.answer-markdown :deep(.md-table th) {
  background: var(--ai-bg-elevated);
  font-weight: 600;
}

.answer-markdown :deep(.md-hr) {
  border: none;
  border-top: 1px solid var(--ai-border-subtle);
  margin: 10px 0;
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
  overflow-wrap: anywhere;
  margin-top: 6px;
}

.trace-field-label {
  display: inline-block;
  font-size: 11px;
  font-weight: 600;
  color: var(--ai-text-muted);
  margin-bottom: 2px;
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
  background: linear-gradient(90deg, var(--ai-primary), var(--ai-color-info));
}

.empty-tip {
  text-align: center;
  color: var(--ai-text-muted);
  font-size: 12px;
  padding: 20px 0;
}
</style>
