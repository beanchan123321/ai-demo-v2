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
      <div v-if="historyLoading && runs.length === 0" class="history-loading">
        <AiLoadingState variant="list" :rows="5" label="正在加载运行历史" />
      </div>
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
            <AiStatusBadge
              v-if="r.status === 'WAITING_APPROVAL'"
              tone="warning"
              :label="runStatusLabel(r.status)"
            />
            <span
              v-else
              class="run-status-quiet"
            >
              {{ runStatusLabel(r.status) }}
            </span>
          </div>
          <div class="item-q">{{ r.userMessage }}</div>
          <div class="item-meta">
            <span>{{ r.stepCount }} 步</span>
            <span>{{ r.totalTokens }} tok</span>
          </div>
        </div>
        <AiEmptyState
          v-if="runs.length === 0"
          compact
          description="暂无历史运行记录"
        />
      </div>
    </aside>

    <!-- 中间对话与编排区 -->
    <main class="chat-panel ai-card-tech">
      <div class="chat-header">
        <div class="agent-selector">
          <span class="selector-label">调度智能体</span>
          <el-select
            v-model="selectedAgentId"
            class="agent-select"
            placeholder="选择 Agent / Supervisor"
          >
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
        <div v-if="!currentQuestion && !streaming && conversationTurns.length === 0" class="welcome-box">
          <h3>企业智能中枢 · 多 Agent 协作工作台</h3>
          <p>支持 Supervisor 意图路由、渐进式 Skill 加载、跨服务工具透传与高危写操作人工确认。</p>
        </div>

        <template v-else>
          <template v-for="turn in conversationTurns" :key="turn.id">
            <div class="msg-bubble user-msg">
              <div class="bubble-label">提问</div>
              <div class="bubble-content">{{ turn.question }}</div>
            </div>
            <div class="msg-bubble ai-msg">
              <div class="bubble-head">
                <span class="bubble-label">编排执行</span>
                <div class="bubble-head-right">
                  <AiStatusBadge
                    v-if="turn.runMeta?.status === 'WAITING_APPROVAL'"
                    tone="warning"
                    :label="runStatusLabel(turn.runMeta.status)"
                  />
                  <span
                    v-else-if="turn.runMeta?.status && turn.runMeta.status !== 'COMPLETED'"
                    class="run-status-quiet"
                  >
                    {{ runStatusLabel(turn.runMeta.status) }}
                  </span>
                </div>
              </div>
              <el-collapse v-if="turn.steps && turn.steps.length > 0" class="steps-collapse">
                <el-collapse-item name="steps">
                  <template #title>
                    <span class="collapse-title">编排步骤轨迹（{{ turn.steps.length }} 步）</span>
                  </template>
                  <div class="live-steps">
                    <div
                      v-for="(s, idx) in turn.steps"
                      :key="idx"
                      class="step-card"
                      :class="[`card-${s.type}`, `tone-${s.tone || 'running'}`]"
                    >
                      <div class="step-card-head">
                        <span class="step-tag" :class="`type-${s.type}`">{{ s.label }}</span>
                        <span v-if="s.title" class="step-title">{{ s.title }}</span>
                      </div>
                      <div v-if="s.text" class="step-detail">{{ s.text }}</div>
                    </div>
                  </div>
                </el-collapse-item>
              </el-collapse>
              <div class="answer-box">
                <!-- eslint-disable vue/no-v-html -->
                <div v-if="turn.answerHtml" class="answer-markdown" v-html="turn.answerHtml" />
                <!-- eslint-enable vue/no-v-html -->
              </div>
              <SemanticProvenanceBar
                v-if="turn.evidenceData"
                :evidence="turn.evidenceData"
              />
              <div
                v-if="turn.evidenceData && (turn.evidenceData.citations?.length || turn.evidenceData.aligned || turn.evidenceData.citationVerified === false)"
                class="evidence-card"
              >
                <div class="evidence-head">
                  <span class="evidence-title">双路溯源与证据对齐</span>
                  <el-tag
                    v-if="turn.evidenceData.citationVerified === false"
                    size="small"
                    effect="plain"
                    type="warning"
                  >
                    部分引用已自动核验过滤
                  </el-tag>
                </div>
                <div v-if="turn.evidenceData.citations?.length" class="evidence-citations">
                  <el-tag
                    v-for="(cit, cIdx) in filterVerifiedCitations(turn.evidenceData)"
                    :key="cIdx"
                    size="small"
                    effect="plain"
                    class="evidence-chip"
                  >
                    {{ formatCitationLabel(cit) }}
                  </el-tag>
                </div>
              </div>
            </div>
          </template>

          <template v-if="currentQuestion || streaming">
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
                <AiStatusBadge
                  v-if="runMeta.status === 'WAITING_APPROVAL'"
                  tone="warning"
                  :label="runStatusLabel(runMeta.status)"
                />
                <span
                  v-else-if="runMeta.status && runMeta.status !== 'COMPLETED'"
                  class="run-status-quiet"
                >
                  {{ runStatusLabel(runMeta.status) }}
                </span>
              </div>
            </div>

            <!-- 可折叠思考/Skill/Tool步骤条 -->
            <el-collapse v-if="liveSteps.length > 0" v-model="expandedSteps" class="steps-collapse">
              <el-collapse-item name="steps">
                <template #title>
                  <span class="collapse-title">编排步骤轨迹（{{ liveSteps.length }} 步）</span>
                </template>
                <div class="live-steps">
                  <div
                    v-for="(s, idx) in liveSteps"
                    :key="idx"
                    class="step-card"
                    :class="[`card-${s.type}`, `tone-${s.tone || 'running'}`]"
                  >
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
                <el-icon class="status-icon status-icon--warning"><WarningFilled /></el-icon>
                <span>高危写操作需人工确认</span>
                <AiStatusBadge tone="warning" label="待审批" />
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
              <AiLoadingState
                v-else-if="streaming"
                variant="block"
                :rows="2"
                label="正在编排思考中"
              />
              <span v-if="streaming && renderedAnswerHtml" class="ai-stream-cursor" />
            </div>

            <!-- 语义层口径溯源与一键明细下钻 -->
            <SemanticProvenanceBar
              v-if="evidenceData"
              :evidence="evidenceData"
            />

            <!-- DAG 双路溯源与对齐证据卡片 -->
            <div
              v-if="evidenceData && (evidenceData.citations?.length || evidenceData.aligned || evidenceData.citationVerified === false)"
              class="evidence-card"
            >
              <div class="evidence-head">
                <span class="evidence-title">双路溯源与证据对齐</span>
                <el-tag
                  v-if="evidenceData.mode"
                  size="small"
                  effect="plain"
                  type="info"
                >
                  {{ evidenceData.mode }}
                </el-tag>
                <el-tag
                  v-if="evidenceData.citationVerified === false"
                  size="small"
                  effect="plain"
                  type="warning"
                >
                  部分引用已自动核验过滤
                </el-tag>
              </div>
              <div v-if="evidenceData.aligned?.chained" class="evidence-aligned">
                <span>KB 实体：{{ evidenceData.aligned.kbEntityCount }}</span>
                <span>DW 命中：{{ evidenceData.aligned.dwMatchedCount }}</span>
                <span>对齐：{{ evidenceData.aligned.alignedCount }}</span>
                <span v-if="evidenceData.aligned.kbOnlyCount > 0">仅 KB：{{ evidenceData.aligned.kbOnlyCount }}</span>
              </div>
              <div v-if="evidenceData.citations?.length" class="evidence-citations">
                <el-tag
                  v-for="(cit, cIdx) in filterVerifiedCitations(evidenceData)"
                  :key="cIdx"
                  size="small"
                  effect="plain"
                  class="evidence-chip"
                >
                  {{ formatCitationLabel(cit) }}
                </el-tag>
              </div>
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
                  <el-icon class="status-icon status-icon--warning"><WarningFilled /></el-icon>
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
          <el-button
            v-if="streaming"
            plain
            @click="handleStop"
          >
            停止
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
      :size="TRACE_DRAWER_SIZE"
      class="ai-glass-drawer"
    >
      <div v-if="traceSummary" class="trace-summary">
        <div class="sum-item">
          <span>状态</span>
          <AiStatusBadge
            v-if="traceSummary.status === 'WAITING_APPROVAL'"
            tone="warning"
            :label="runStatusLabel(traceSummary.status)"
          />
          <span v-else class="run-status-quiet">
            {{ runStatusLabel(traceSummary.status) }}
          </span>
        </div>
        <div class="sum-item"><span>步数</span><strong>{{ traceSummary.stepCount }}</strong></div>
        <div class="sum-item"><span>Token</span><strong>{{ traceSummary.totalTokens }}</strong></div>
        <div class="sum-item"><span>耗时</span><strong>{{ traceSummary.latencyMs }} ms</strong></div>
      </div>
      <AiLoadingState
        v-if="traceLoading"
        variant="list"
        :rows="4"
        label="正在加载执行轨迹"
      />
      <AiEmptyState
        v-else-if="traceSteps.length === 0"
        compact
        description="暂无执行轨迹"
      />
      <el-timeline v-else class="trace-timeline">
        <el-timeline-item
          v-for="st in traceSteps"
          :key="st.id"
          :timestamp="`Step #${st.stepNo} · ${st.agentCode} · ${st.latencyMs}ms`"
          placement="top"
        >
          <div class="trace-card" :class="`tone-${traceStepTone(st)}`">
            <div class="trace-type">
              <el-tag size="small">{{ st.stepType }}</el-tag>
              <span v-if="st.skillCode" class="code-chip">Skill: {{ st.skillCode }}</span>
              <span v-if="st.toolCode" class="code-chip">Tool: {{ st.toolCode }}</span>
              <el-tag v-if="st.guardrailAction && st.guardrailAction !== 'NONE'" size="small" type="danger">
                {{ st.guardrailAction }}
              </el-tag>
              <AiStatusBadge
                v-if="st.approvalStatus && st.approvalStatus !== 'NONE'"
                :tone="traceStepTone(st)"
                :label="st.approvalStatus"
              />
              <el-button
                v-if="debugMode && isAdmin"
                class="trace-replay"
                link
                type="primary"
                size="small"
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
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';
import AiLoadingState from '@web/shared/src/components/AiLoadingState.vue';
import AiStatusBadge from '@web/shared/src/components/AiStatusBadge.vue';
import SemanticProvenanceBar from '../components/SemanticProvenanceBar.vue';
import {
  listAgents,
  listAgentRuns,
  getAgentRunSteps,
  approveAgentRunStream,
  cancelAgentRun,
  supplementAgentRun,
  streamAgentRun,
  reconnectAgentRunStream,
  replayAgentRun
} from '@web/shared/src/api/agent';
import { hasPermission } from '@web/shared/src/utils/permission';
import { normalizeResponseType } from '../types/chat';
import {
  formatCitationLabel,
  formatHistorySteps,
  formatJsonPretty,
  formatLiveEvent,
  renderSafeMarkdown,
  runStatusLabel,
  runStatusTone,
  traceStepTone,
  tryParseJson,
  unwrapAgentAnswer
} from '../utils/workbenchFormatter';

const isAdmin = computed(() => hasPermission('agent:manage:edit'));
const renderedSourceText = ref('');
const renderedAnswerHtml = computed(() => renderSafeMarkdown(unwrapAgentAnswer(renderedSourceText.value)));
let renderRafId = null;
let lastEventId = '';

function scheduleAnswerRender(immediate = false) {
  if (immediate) {
    if (renderRafId !== null && typeof cancelAnimationFrame === 'function') {
      cancelAnimationFrame(renderRafId);
      renderRafId = null;
    }
    renderedSourceText.value = answerText.value;
    return;
  }
  if (renderRafId !== null) return;
  if (typeof requestAnimationFrame === 'function') {
    renderRafId = requestAnimationFrame(() => {
      renderRafId = null;
      renderedSourceText.value = answerText.value;
    });
  } else {
    renderedSourceText.value = answerText.value;
  }
}

function stripInvalidInlineCitations(text, invalidCitations) {
  if (!text || !Array.isArray(invalidCitations) || invalidCitations.length === 0) {
    return text;
  }
  let cleaned = text;
  for (const rawRef of invalidCitations) {
    const token = String(rawRef || '').trim();
    if (!token) continue;
    const escaped = token.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    cleaned = cleaned.replace(new RegExp(`\\[${escaped}\\]`, 'g'), '');
  }
  return cleaned;
}

function applyCitationVerification(data) {
  evidenceData.value = data || null;
  if (Array.isArray(data?.invalidCitations) && data.invalidCitations.length > 0) {
    answerText.value = stripInvalidInlineCitations(answerText.value, data.invalidCitations);
    scheduleAnswerRender(true);
  }
}

function filterVerifiedCitations(data) {
  const list = Array.isArray(data?.citations) ? data.citations : [];
  const invalidSet = new Set(
    (Array.isArray(data?.invalidCitations) ? data.invalidCitations : []).map((x) => String(x || '').trim())
  );
  if (invalidSet.size === 0) {
    return list;
  }
  return list.filter((cit) => {
    const docId = cit?.docId ?? cit?.refId;
    const chunkIds = Array.isArray(cit?.chunkIds) ? cit.chunkIds : [];
    if (docId && chunkIds.length > 0) {
      return !chunkIds.every((cid) => invalidSet.has(`${docId}:${cid}`));
    }
    return true;
  });
}
const isJsonText = (val) => tryParseJson(val) !== null;
/** 抽屉宽度取自令牌，避免页面内再写一份 px */
const TRACE_DRAWER_SIZE = 'var(--ai-layout-workbench-trace-width)';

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
const conversationTurns = ref([]);
const promptInput = ref('');
const inputRef = ref(null);
const inputPlaceholder = ref(DEFAULT_PLACEHOLDER);
const streaming = ref(false);
const approving = ref(false);
const expandedSteps = ref(['steps']);
const liveSteps = ref([]);
const pendingApproval = ref(null);
const evidenceData = ref(null);
const responseType = ref('ANSWER');
const actionPayload = ref(null);
const cardLocked = ref(false);
const cardResolution = ref('');
const supplements = ref([]);
const runMeta = reactive({ status: '', stepCount: 0, totalTokens: 0, latencyMs: 0 });

const traceDrawerVisible = ref(false);
const traceSteps = ref([]);
const traceSummary = ref(null);
const traceLoading = ref(false);

let abortController = null;
const sessionStreams = new Map();

function saveSessionState(sid) {
  if (!sid) return;
  sessionStreams.set(sid, {
    activeRunId: activeRunId.value,
    currentQuestion: currentQuestion.value,
    answerText: answerText.value,
    conversationTurns: [...conversationTurns.value],
    liveSteps: [...liveSteps.value],
    pendingApproval: pendingApproval.value,
    evidenceData: evidenceData.value,
    responseType: responseType.value,
    actionPayload: actionPayload.value,
    supplements: [...supplements.value],
    streaming: streaming.value,
    lastEventId
  });
}

function restoreSessionState(sid) {
  const snap = sid ? sessionStreams.get(sid) : null;
  if (!snap) return false;
  activeRunId.value = snap.activeRunId;
  currentQuestion.value = snap.currentQuestion;
  answerText.value = snap.answerText;
  conversationTurns.value = [...(snap.conversationTurns || [])];
  scheduleAnswerRender(true);
  liveSteps.value = [...snap.liveSteps];
  pendingApproval.value = snap.pendingApproval;
  evidenceData.value = snap.evidenceData;
  responseType.value = snap.responseType;
  actionPayload.value = snap.actionPayload;
  supplements.value = [...snap.supplements];
  streaming.value = snap.streaming;
  lastEventId = snap.lastEventId || '';
  return true;
}

async function initData() {
  const list = (await listAgents({ enabled: true })) || [];
  agents.value = list;
  if (list.length > 0 && !selectedAgentId.value) {
    selectedAgentId.value = list[0].id;
  }
  await loadRuns();
  const latestRunning = runs.value.find((r) => r.status === 'RUNNING');
  if (latestRunning && !streaming.value) {
    activeRunId.value = latestRunning.id;
    currentQuestion.value = latestRunning.userMessage || '';
    await handleReconnect();
  }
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
  saveSessionState(sessionId.value);
  activeRunId.value = null;
  sessionId.value = createSessionId();
  conversationTurns.value = [];
  currentQuestion.value = '';
  answerText.value = '';
  scheduleAnswerRender(true);
  lastEventId = '';
  liveSteps.value = [];
  pendingApproval.value = null;
  evidenceData.value = null;
  responseType.value = 'ANSWER';
  actionPayload.value = null;
  cardLocked.value = false;
  cardResolution.value = '';
  supplements.value = [];
  inputPlaceholder.value = DEFAULT_PLACEHOLDER;
  Object.assign(runMeta, { status: '', stepCount: 0, totalTokens: 0, latencyMs: 0 });
}

async function selectHistoryRun(row) {
  saveSessionState(sessionId.value);
  if (row.sessionId && restoreSessionState(row.sessionId)) {
    sessionId.value = row.sessionId;
    return;
  }
  activeRunId.value = row.id;
  conversationTurns.value = [];
  currentQuestion.value = row.userMessage;
  answerText.value = row.finalAnswer || '';
  scheduleAnswerRender(true);
  lastEventId = '';
  pendingApproval.value = null;
  evidenceData.value = null;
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

  // 生成期间允许打断补充：走独立非流式 /supplement 接口，彻底隔离主 SSE 生命周期
  if (streaming.value) {
    const supId = `sup-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`;
    supplements.value.push({
      id: supId,
      text: q,
      status: 'QUEUED_SUPPLEMENT'
    });
    try {
      if (activeRunId.value) {
        const res = await supplementAgentRun(activeRunId.value, {
          message: q,
          sessionId: sessionId.value
        });
        if (res && res.accepted === false) {
          supplements.value = supplements.value.filter((s) => s.id !== supId);
          notifyInfo('当前任务已结束，补充内容未排队，请重新发送');
        }
      } else {
        await streamAgentRun(
          { agentId: selectedAgentId.value, message: q, sessionId: sessionId.value },
          { signal: abortController?.signal, onEvent: () => {} }
        );
      }
    } catch (err) {
      supplements.value = supplements.value.filter((s) => s.id !== supId);
      if (err.name !== 'AbortError') {
        notifyError(err.message || '补充输入发送失败');
      }
    }
    return;
  }

  if (currentQuestion.value) {
    conversationTurns.value.push({
      id: activeRunId.value || `turn-${Date.now()}-${conversationTurns.value.length}`,
      question: currentQuestion.value,
      steps: [...liveSteps.value],
      answerHtml: renderedAnswerHtml.value || renderSafeMarkdown(unwrapAgentAnswer(answerText.value)),
      evidenceData: evidenceData.value,
      runMeta: { ...runMeta }
    });
  }

  currentQuestion.value = q;
  answerText.value = '';
  scheduleAnswerRender(true);
  lastEventId = '';
  liveSteps.value = [];
  pendingApproval.value = null;
  evidenceData.value = null;
  responseType.value = 'ANSWER';
  actionPayload.value = null;
  cardLocked.value = false;
  cardResolution.value = '';
  supplements.value = [];
  Object.assign(runMeta, { status: 'RUNNING', stepCount: 0, totalTokens: 0, latencyMs: 0 });
  streaming.value = true;
  abortController = new AbortController();

  let receivedMeta = false;
  try {
    await streamAgentRun(
      { agentId: selectedAgentId.value, message: q, sessionId: sessionId.value },
      {
        signal: abortController.signal,
        onEvent: (eventName, data, eventId) => {
          if (eventId) {
            lastEventId = eventId;
          }
          if (eventName === 'meta') {
            receivedMeta = true;
            activeRunId.value = data.runId;
          } else if (eventName === 'supplement_applied') {
            markQueuedSupplementsApplied();
          } else if (['thinking', 'skill_loaded', 'tool_call', 'tool_result'].includes(eventName)) {
            markQueuedSupplementsApplied();
            const formatted = formatLiveEvent(eventName, data);
            if (formatted) liveSteps.value.push(formatted);
          } else if (eventName === 'approval_required') {
            pendingApproval.value = data;
          } else if (eventName === 'evidence' || eventName === 'citations') {
            applyCitationVerification(data);
          } else if (eventName === 'token') {
            markQueuedSupplementsApplied();
            answerText.value += data?.delta ?? data?.text ?? '';
            scheduleAnswerRender();
          } else if (eventName === 'done') {
            scheduleAnswerRender(true);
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
      if (!receivedMeta && !promptInput.value) {
        promptInput.value = q;
      }
      notifyError(err.message || '流式连接中断');
    }
  } finally {
    scheduleAnswerRender(true);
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
  const approvedRunId = pendingApproval.value.runId;
  const stepId = pendingApproval.value.stepId;
  approving.value = true;
  streaming.value = true;
  abortController = new AbortController();
  try {
    pendingApproval.value = null;
    await approveAgentRunStream(
      {
        runId: approvedRunId,
        stepId,
        approved,
        comment: approved ? '工作台确认执行' : '工作台拒绝执行',
        expectedStepNo: runMeta.stepCount || undefined
      },
      {
        signal: abortController.signal,
        onEvent: (eventName, data) => {
          if (['thinking', 'skill_loaded', 'tool_call', 'tool_result'].includes(eventName)) {
            const formatted = formatLiveEvent(eventName, data);
            if (formatted) liveSteps.value.push(formatted);
          } else if (eventName === 'approval_required') {
            pendingApproval.value = data;
          } else if (eventName === 'evidence' || eventName === 'citations') {
            applyCitationVerification(data);
          } else if (eventName === 'token') {
            answerText.value += data?.delta ?? data?.text ?? '';
            scheduleAnswerRender();
          } else if (eventName === 'done') {
            scheduleAnswerRender(true);
            Object.assign(runMeta, data);
            responseType.value = normalizeResponseType(data?.responseType);
            actionPayload.value = data?.actionPayload || null;
          } else if (eventName === 'error') {
            notifyError(data?.message || '执行异常');
          }
        }
      }
    );
    const steps = (await getAgentRunSteps(approvedRunId)) || [];
    liveSteps.value = formatHistorySteps(steps);
    notifyLongTask({
      type: approved ? 'success' : 'warning',
      title: approved ? '已批准并恢复执行' : '已拒绝高危操作',
      message: `任务状态：${runMeta.status}`
    });
    await loadRuns();
  } catch (err) {
    if (err.name !== 'AbortError') {
      notifyError(err.message || '审批续跑失败');
    }
  } finally {
    scheduleAnswerRender(true);
    approving.value = false;
    streaming.value = false;
    abortController = null;
  }
}

async function openTraceDrawer() {
  if (!activeRunId.value) return;
  traceSteps.value = [];
  traceSummary.value = { ...runMeta };
  traceDrawerVisible.value = true;
  traceLoading.value = true;
  try {
    traceSteps.value = (await getAgentRunSteps(activeRunId.value)) || [];
  } finally {
    traceLoading.value = false;
  }
}

function waterfallWidth(ms) {
  const total = Math.max(traceSummary.value?.latencyMs || 1, 1);
  const pct = Math.min(100, Math.max(6, Math.round(((ms || 0) / total) * 100)));
  return `${pct}%`;
}

async function handleReconnect() {
  if (!activeRunId.value || streaming.value) return;
  streaming.value = true;
  if (!lastEventId) {
    answerText.value = '';
    scheduleAnswerRender(true);
    liveSteps.value = [];
    pendingApproval.value = null;
    evidenceData.value = null;
  }
  try {
    await reconnectAgentRunStream(activeRunId.value, {
      lastEventId,
      onEvent: (eventName, data, eventId) => {
        if (eventId) {
          lastEventId = eventId;
        }
        if (eventName === 'supplement_applied') {
          markQueuedSupplementsApplied();
        } else if (['thinking', 'skill_loaded', 'tool_call', 'tool_result'].includes(eventName)) {
          const formatted = formatLiveEvent(eventName, data);
          if (formatted) liveSteps.value.push(formatted);
        } else if (eventName === 'approval_required') {
          pendingApproval.value = data;
        } else if (eventName === 'evidence' || eventName === 'citations') {
          applyCitationVerification(data);
        } else if (eventName === 'token') {
          answerText.value += data?.delta ?? data?.text ?? '';
          scheduleAnswerRender();
        } else if (eventName === 'done') {
          scheduleAnswerRender(true);
          Object.assign(runMeta, data);
          responseType.value = normalizeResponseType(data?.responseType);
          actionPayload.value = data?.actionPayload || null;
        } else if (eventName === 'error') {
          notifyError(data?.message || '执行异常');
        }
      }
    });
    notifySuccess('断线状态已同步');
  } finally {
    scheduleAnswerRender(true);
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
  grid-template-columns: var(--ai-layout-workbench-history-width) 1fr;
  gap: var(--ai-space-4);
  height: calc(100vh - var(--ai-layout-workbench-viewport-offset));
  min-height: var(--ai-layout-workbench-min-height);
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
  gap: var(--ai-space-3);
  padding: var(--ai-space-3) var(--ai-space-4);
  border-bottom: 1px solid var(--ai-border-light);
}

.panel-title {
  font-size: var(--ai-font-size-base);
  font-weight: var(--ai-font-weight-strong);
  color: var(--ai-text-primary);
}

.history-loading {
  padding: var(--ai-space-3) var(--ai-space-2);
}

.history-list {
  flex: 1;
  overflow-y: auto;
  padding: var(--ai-space-2);
  display: flex;
  flex-direction: column;
  gap: var(--ai-space-2);
}

.history-item {
  padding: var(--ai-space-2) var(--ai-space-3);
  border-radius: var(--ai-radius-md);
  border: 1px solid var(--ai-border-light);
  cursor: pointer;
  transition:
    border-color var(--ai-motion-fast, 150ms) var(--ai-ease-standard, ease),
    background-color var(--ai-motion-fast, 150ms) var(--ai-ease-standard, ease);
}

.history-item.active,
.history-item:hover {
  border-color: var(--ai-border-primary-soft);
  background: var(--ai-bg-hover);
}

.item-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: var(--ai-space-2);
  margin-bottom: var(--ai-space-1);
}

.item-agent {
  font-size: var(--ai-font-size-xs);
  font-weight: var(--ai-font-weight-strong);
  color: var(--ai-text-primary);
}

.item-q {
  font-size: var(--ai-font-size-xs);
  color: var(--ai-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.item-meta {
  display: flex;
  justify-content: space-between;
  font-size: var(--ai-font-size-xs);
  color: var(--ai-text-muted);
  margin-top: var(--ai-space-1);
}

.agent-selector {
  display: flex;
  align-items: center;
  gap: var(--ai-space-2);
}

.agent-select {
  width: var(--ai-layout-workbench-agent-select-width);
}

.selector-label {
  font-size: var(--ai-font-size-md);
  font-weight: var(--ai-font-weight-medium);
  color: var(--ai-text-secondary);
}

.header-actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--ai-space-2);
}

.chat-body {
  flex: 1;
  overflow-y: auto;
  padding: var(--ai-space-4) var(--ai-space-5);
  display: flex;
  flex-direction: column;
  gap: var(--ai-space-4);
}

.welcome-box {
  margin: auto;
  text-align: center;
  max-width: var(--ai-layout-content-narrow);
  color: var(--ai-text-secondary);
}

.welcome-box h3 {
  margin-bottom: var(--ai-space-2);
  font-size: var(--ai-font-size-xl);
  font-weight: var(--ai-font-weight-strong);
  color: var(--ai-text-primary);
}

.welcome-box p {
  margin: 0;
  font-size: var(--ai-font-size-base);
  line-height: var(--ai-line-height-loose);
}

.msg-bubble {
  padding: var(--ai-space-3) var(--ai-space-4);
  border-radius: var(--ai-radius-md);
  border: 1px solid var(--ai-border-light);
}

.user-msg {
  background: var(--ai-bg-subtle);
}

.ai-msg {
  background: var(--ai-bg-card);
}

.bubble-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: var(--ai-space-2);
  margin-bottom: var(--ai-space-2);
}

.bubble-head-right {
  display: flex;
  align-items: center;
  gap: var(--ai-space-2);
}

.bubble-label {
  font-size: var(--ai-font-size-xs);
  font-weight: var(--ai-font-weight-strong);
  color: var(--ai-color-primary);
  margin-bottom: var(--ai-space-1);
}

.steps-collapse {
  margin: var(--ai-space-2) 0 var(--ai-space-3);
}

.live-steps {
  display: flex;
  flex-direction: column;
  gap: var(--ai-space-2);
}

.step-card {
  padding: var(--ai-space-2) var(--ai-space-3);
  border: 1px solid var(--ai-border-light);
  border-left: 2px solid transparent;
  border-radius: var(--ai-radius-sm);
  background: var(--ai-bg-subtle);
  font-size: var(--ai-font-size-xs);
  display: flex;
  flex-direction: column;
  gap: var(--ai-space-1);
}

/* 四类运行状态共用一套语义描边（B11-3） */
.step-card.tone-running,
.trace-card.tone-running {
  border-left-color: var(--ai-border-strong);
}

.step-card.tone-success,
.trace-card.tone-success {
  border-left-color: var(--ai-color-success);
}

.step-card.tone-danger,
.trace-card.tone-danger {
  border-left-color: var(--ai-border-strong);
}

.step-card.tone-warning,
.trace-card.tone-warning {
  border-left-color: var(--ai-color-warning-strong);
}

.step-card-head {
  display: flex;
  align-items: center;
  gap: var(--ai-space-2);
  flex-wrap: wrap;
}

.step-title {
  font-weight: var(--ai-font-weight-strong);
  color: var(--ai-text-primary);
}

.step-tag {
  padding: 1px var(--ai-space-2);
  border-radius: var(--ai-radius-pill);
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-light);
  color: var(--ai-text-secondary);
  white-space: nowrap;
  font-weight: var(--ai-font-weight-medium);
}

.step-tag.type-SKILL,
.step-tag.type-DELEGATE {
  background: var(--ai-bg-card);
  color: var(--ai-text-secondary);
}

.step-tag.type-TOOL {
  background: var(--ai-bg-card);
  color: var(--ai-text-secondary);
}

.step-tag.type-RESULT {
  background: color-mix(in srgb, var(--ai-color-success) 14%, transparent);
  color: var(--ai-color-success-ink);
}

.step-tag.type-THINKING {
  background: color-mix(in srgb, var(--ai-text-muted) 16%, transparent);
  color: var(--ai-text-secondary);
}

.step-badges {
  display: flex;
  flex-wrap: wrap;
  gap: var(--ai-space-1);
}

.step-kv-list {
  display: flex;
  flex-wrap: wrap;
  gap: var(--ai-space-1);
}

.step-kv-item {
  display: inline-flex;
  align-items: center;
  gap: var(--ai-space-1);
  padding: 2px var(--ai-space-2);
  border-radius: var(--ai-radius-sm);
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-light);
  max-width: 100%;
}

.kv-key {
  color: var(--ai-text-muted);
  font-family: var(--ai-font-family-mono);
}

.kv-val {
  color: var(--ai-text-primary);
  word-break: break-all;
}

.step-detail {
  color: var(--ai-text-secondary);
  overflow-wrap: anywhere;
  line-height: var(--ai-line-height-base);
}

.step-json-details summary {
  cursor: pointer;
  color: var(--ai-color-primary);
  font-size: var(--ai-font-size-xs);
  user-select: none;
}

.step-json-pre,
.trace-pre {
  margin: var(--ai-space-1) 0 0;
  padding: var(--ai-space-2) var(--ai-space-3);
  border-radius: var(--ai-radius-sm);
  background: var(--ai-bg-faint);
  border: 1px solid var(--ai-border-light);
  font-family: var(--ai-font-family-mono);
  font-size: var(--ai-font-size-xs);
  line-height: var(--ai-line-height-base);
  overflow-x: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.approval-card {
  border: 1px solid var(--ai-border-warning-soft);
  background: var(--ai-bg-warning-soft);
  border-radius: var(--ai-radius-md);
  padding: var(--ai-space-3) var(--ai-space-4);
  margin-bottom: var(--ai-space-3);
}

.approval-head {
  display: flex;
  align-items: center;
  gap: var(--ai-space-2);
  font-weight: var(--ai-font-weight-strong);
  font-size: var(--ai-font-size-md);
  margin-bottom: var(--ai-space-2);
}

.status-icon--warning {
  color: var(--ai-color-warning-strong);
}

.approval-args {
  margin: var(--ai-space-1) 0;
  padding: var(--ai-space-2);
  border-radius: var(--ai-radius-sm);
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-light);
  font-family: var(--ai-font-family-mono);
  font-size: var(--ai-font-size-xs);
  overflow-x: auto;
}

.approval-actions {
  display: flex;
  justify-content: flex-end;
  gap: var(--ai-space-2);
}

.clarify-card,
.confirm-card {
  margin-top: var(--ai-space-3);
  padding: var(--ai-space-3) var(--ai-space-4);
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-light);
  border-radius: var(--ai-radius-md);
}

.clarify-head,
.confirm-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: var(--ai-space-2);
  margin-bottom: var(--ai-space-2);
  font-size: var(--ai-font-size-md);
  font-weight: var(--ai-font-weight-strong);
  color: var(--ai-text-primary);
}

.clarify-options {
  display: flex;
  flex-wrap: wrap;
  gap: var(--ai-space-2);
  align-items: center;
}

.clarify-other-btn {
  color: var(--ai-text-muted);
}

.confirm-title {
  display: inline-flex;
  align-items: center;
  gap: var(--ai-space-1);
}

.confirm-grid {
  display: flex;
  flex-direction: column;
  gap: var(--ai-space-2);
  margin-bottom: var(--ai-space-3);
  font-size: var(--ai-font-size-md);
}

.confirm-row {
  display: grid;
  grid-template-columns: var(--ai-layout-workbench-confirm-label) 1fr;
  gap: var(--ai-space-2);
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
  padding: var(--ai-space-1) var(--ai-space-2);
  border-radius: var(--ai-radius-sm);
  background: var(--ai-bg-faint);
  border: 1px solid var(--ai-border-light);
  font-family: var(--ai-font-family-mono);
  font-size: var(--ai-font-size-xs);
  overflow-x: auto;
}

.confirm-actions {
  display: flex;
  justify-content: flex-end;
  gap: var(--ai-space-2);
}

.supplement-msg .bubble-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--ai-space-2);
  margin-bottom: var(--ai-space-1);
}

.answer-box {
  font-size: var(--ai-font-size-base);
  line-height: var(--ai-line-height-loose);
  color: var(--ai-text-primary);
}

.answer-markdown :deep(h1),
.answer-markdown :deep(h2),
.answer-markdown :deep(h3),
.answer-markdown :deep(h4) {
  margin: var(--ai-space-3) 0 var(--ai-space-1);
  font-weight: var(--ai-font-weight-strong);
  color: var(--ai-text-primary);
}

.answer-markdown :deep(p) {
  margin: var(--ai-space-1) 0;
}

.answer-markdown :deep(.md-list) {
  margin: var(--ai-space-1) 0;
  padding-left: var(--ai-space-5);
}

.answer-markdown :deep(.md-quote) {
  margin: var(--ai-space-2) 0;
  padding: var(--ai-space-1) var(--ai-space-3);
  border-left: 3px solid var(--ai-color-primary);
  background: var(--ai-bg-subtle);
  color: var(--ai-text-secondary);
}

.answer-markdown :deep(.md-inline-code) {
  padding: 1px var(--ai-space-1);
  border-radius: var(--ai-radius-sm);
  background: var(--ai-bg-subtle);
  font-family: var(--ai-font-family-mono);
  font-size: var(--ai-font-size-xs);
}

.answer-markdown :deep(.md-code-wrap) {
  margin: var(--ai-space-2) 0;
  border-radius: var(--ai-radius-sm);
  border: 1px solid var(--ai-border-light);
  background: var(--ai-bg-faint);
  overflow: hidden;
}

.answer-markdown :deep(.md-code-lang) {
  padding: var(--ai-space-1) var(--ai-space-3);
  font-size: var(--ai-font-size-xs);
  color: var(--ai-text-muted);
  border-bottom: 1px solid var(--ai-border-light);
  text-transform: uppercase;
}

.answer-markdown :deep(.md-code) {
  margin: 0;
  padding: var(--ai-space-2) var(--ai-space-3);
  font-family: var(--ai-font-family-mono);
  font-size: var(--ai-font-size-xs);
  line-height: var(--ai-line-height-base);
  overflow-x: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.answer-markdown :deep(.md-table-wrap) {
  margin: var(--ai-space-2) 0;
  overflow-x: auto;
}

.answer-markdown :deep(.md-table) {
  width: 100%;
  border-collapse: collapse;
  font-size: var(--ai-font-size-md);
}

.answer-markdown :deep(.md-table th),
.answer-markdown :deep(.md-table td) {
  padding: var(--ai-space-1) var(--ai-space-3);
  border: 1px solid var(--ai-border-light);
  text-align: left;
}

.answer-markdown :deep(.md-table th) {
  background: var(--ai-bg-subtle);
  font-weight: var(--ai-font-weight-strong);
}

.answer-markdown :deep(.md-hr) {
  border: none;
  border-top: 1px solid var(--ai-border-light);
  margin: var(--ai-space-2) 0;
}

.chat-footer {
  padding: var(--ai-space-3) var(--ai-space-4);
  border-top: 1px solid var(--ai-border-light);
  display: flex;
  gap: var(--ai-space-2);
  align-items: flex-end;
}

.footer-btns {
  display: flex;
  flex-direction: row;
  align-items: center;
  gap: var(--ai-space-2);
  flex-shrink: 0;
}

.run-status-quiet {
  font-size: var(--ai-font-size-xs);
  color: var(--ai-text-muted);
}

.trace-summary {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: var(--ai-space-2);
  margin-bottom: var(--ai-space-4);
}

.sum-item {
  padding: var(--ai-space-2);
  border-radius: var(--ai-radius-md);
  background: var(--ai-bg-subtle);
  display: flex;
  flex-direction: column;
  gap: var(--ai-space-1);
  font-size: var(--ai-font-size-xs);
}

.sum-item > span:first-child {
  color: var(--ai-text-muted);
}

.trace-card {
  padding: var(--ai-space-2) var(--ai-space-3);
  border: 1px solid var(--ai-border-light);
  border-left: 2px solid transparent;
  border-radius: var(--ai-radius-sm);
}

.trace-type {
  display: flex;
  gap: var(--ai-space-1);
  align-items: center;
  flex-wrap: wrap;
  margin-bottom: var(--ai-space-1);
}

.trace-replay {
  margin-left: auto;
}

.code-chip {
  font-size: var(--ai-font-size-xs);
  font-family: var(--ai-font-family-mono);
  color: var(--ai-text-secondary);
}

.trace-sub,
.trace-result {
  font-size: var(--ai-font-size-xs);
  color: var(--ai-text-secondary);
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  margin-top: var(--ai-space-1);
}

.trace-field-label {
  display: inline-block;
  font-size: var(--ai-font-size-xs);
  font-weight: var(--ai-font-weight-strong);
  color: var(--ai-text-muted);
  margin-bottom: 2px;
}

.waterfall-track {
  height: var(--ai-space-2);
  border-radius: var(--ai-radius-pill);
  background: var(--ai-bg-subtle);
  margin: var(--ai-space-1) 0;
  overflow: hidden;
}

.waterfall-bar {
  height: 100%;
  border-radius: var(--ai-radius-pill);
  background: linear-gradient(90deg, var(--ai-color-primary), var(--ai-color-info));
}

.evidence-card {
  margin-top: var(--ai-space-3);
  padding: var(--ai-space-2) var(--ai-space-3);
  border-radius: var(--ai-radius-md);
  background: var(--ai-bg-subtle);
  border: 1px solid var(--ai-border-light);
  display: flex;
  flex-direction: column;
  gap: var(--ai-space-2);
}

.evidence-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.evidence-title {
  font-size: var(--ai-font-size-xs);
  font-weight: var(--ai-font-weight-strong);
  color: var(--ai-text-secondary);
}

.evidence-aligned {
  display: flex;
  flex-wrap: wrap;
  gap: var(--ai-space-3);
  font-size: var(--ai-font-size-xs);
  color: var(--ai-text-muted);
}

.evidence-citations {
  display: flex;
  flex-wrap: wrap;
  gap: var(--ai-space-1);
}

@media (max-width: 767.98px) {
  .workbench-layout {
    grid-template-columns: 1fr;
    height: auto;
    min-height: calc(100dvh - 80px);
  }
  .history-panel {
    max-height: 200px;
  }
  .chat-panel {
    min-height: 62dvh;
  }
  .chat-header {
    flex-wrap: wrap;
    gap: 8px;
  }
  .approval-grid,
  .confirm-row {
    grid-template-columns: 1fr;
  }
}
</style>
