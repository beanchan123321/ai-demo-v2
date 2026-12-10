import request from '../../utils/request';
import { getToken, setToken, isTokenExpired } from '../../utils/authStorage';
import { encryptRequestConfig } from '../../utils/sm4';

/**
 * 多 Agent + Skill 编排服务（ai-agent-service）统一 API 封装。
 * 所有业务查询与操作接口统一使用 POST + JSON Body，避免 URL 参数泄露。
 */
const unwrap = (promise) => promise.then((res) => (res && res.data !== undefined ? res.data : res));

// ---- 智能体管理 ----
export const listAgents = (data) => unwrap(request.post('/agent/agents/list', data || {}));
export const getAgentDetail = (id) => unwrap(request.post('/agent/agents/detail', { id }));
export const createAgent = (data) => unwrap(request.post('/agent/agents/create', data, { processing: false }));
export const updateAgent = (data) => unwrap(request.post('/agent/agents/update', data, { processing: false }));
export const toggleAgent = (id, enabled) => unwrap(request.post('/agent/agents/toggle', { id, enabled }, { processing: false }));
export const deleteAgent = (id) => unwrap(request.post('/agent/agents/delete', { id }));

// ---- 技能中心 ----
export const listSkills = (data) => unwrap(request.post('/agent/skills/list', data || {}));
export const getSkillDetail = (id) => unwrap(request.post('/agent/skills/detail', { id }));
export const createSkill = (data) => unwrap(request.post('/agent/skills/create', data, { processing: false }));
export const updateSkill = (data) => unwrap(request.post('/agent/skills/update', data, { processing: false }));
export const publishSkill = (id) => unwrap(request.post('/agent/skills/publish', { id }, { processing: false }));
export const importSkillMd = (markdown) => unwrap(request.post('/agent/skills/import-md', { markdown }, { processing: false }));
export const exportSkillMd = (id) => unwrap(request.post('/agent/skills/export-md', { id }));
export const deleteSkill = (id) => unwrap(request.post('/agent/skills/delete', { id }));

// ---- 平台工具注册表 ----
export const listTools = (data) => unwrap(request.post('/agent/tools/list', data || {}));
export const toggleTool = (id, enabled) => unwrap(request.post('/agent/tools/toggle', { id, enabled }, { processing: false }));
export const saveTool = (data) => unwrap(request.post('/agent/tools/save', data, { processing: false }));

// ---- 运行会话、审批与轨迹 ----
export const listAgentRuns = (data) => unwrap(request.post('/agent/runs/list', data || {}));
export const getAgentRunSteps = (runId) => unwrap(request.post('/agent/runs/steps', { runId }));
export const approveAgentRun = (data) => unwrap(request.post('/agent/runs/approve', data, { processing: false }));
export const cancelAgentRun = (runId) => unwrap(request.post(`/agent/runs/${runId}/cancel`, {}, { processing: false }));
export const supplementAgentRun = (runId, data) =>
  unwrap(request.post(`/agent/runs/${runId}/supplement`, data, { processing: false }));

// ---- Phase 2.5：断线重连、分支重跑、MCP 工具源、路由评测 ----
export const replayAgentRun = (runId, fromStepNo) =>
  unwrap(request.post(`/agent/runs/${runId}/replay?fromStepNo=${fromStepNo}`, {}, { processing: false }));

export const listMcpServers = (data) => unwrap(request.post('/agent/mcp-servers/list', data || {}));
export const saveMcpServer = (data) => unwrap(request.post('/agent/mcp-servers/save', data, { processing: false }));
export const syncMcpTools = (id) => unwrap(request.post(`/agent/mcp-servers/${id}/sync-tools`, {}, { processing: false }));
export const deleteMcpServer = (id) => unwrap(request.post('/agent/mcp-servers/delete', { id }));

export const listRouteEvalCases = () => unwrap(request.post('/agent/eval/cases/list', {}));
export const createRouteEvalCase = (data) => unwrap(request.post('/agent/eval/cases', data, { processing: false }));
export const deleteRouteEvalCase = (id) => unwrap(request.post('/agent/eval/cases/delete', { id }));
export const runRouteEval = () => unwrap(request.post('/agent/eval/runs', {}, { processing: false }));
export const listRouteEvalRuns = () => unwrap(request.post('/agent/eval/runs/list', {}));

/**
 * 发起多 Agent SSE 流式对话。
 * @param {object} payload { agentId, message, kbId?, sessionId? }
 * @param {{ onEvent?: (event: string, data: any) => void, signal?: AbortSignal }} handlers
 */
let refreshingPromise = null;

async function trySilentRefreshToken() {
  if (refreshingPromise) return refreshingPromise;
  refreshingPromise = (async () => {
    const current = getToken();
    if (!current) return '';
    try {
      const resp = await fetch('/api/auth/refresh', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${current}`
        }
      });
      if (!resp.ok) return '';
      const json = await resp.json();
      const nextToken = json?.data?.token || json?.token || '';
      if (nextToken && nextToken.split('.').length === 3) {
        setToken(nextToken);
        return nextToken;
      }
      return '';
    } catch {
      return '';
    } finally {
      refreshingPromise = null;
    }
  })();
  return refreshingPromise;
}

async function fetchWithAuthRefresh(url, options = {}) {
  let token = getToken();
  if (token && isTokenExpired(token)) {
    const refreshed = await trySilentRefreshToken();
    if (refreshed) token = refreshed;
  }
  const headers = { ...(options.headers || {}) };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  let response = await fetch(url, { ...options, headers });
  if (response.status === 401) {
    const refreshed = await trySilentRefreshToken();
    if (refreshed) {
      response = await fetch(url, {
        ...options,
        headers: { ...headers, Authorization: `Bearer ${refreshed}` }
      });
    }
  }
  return response;
}
export async function streamAgentRun(payload, { onEvent, signal } = {}) {
  const clientRequestId = payload?.clientRequestId
    || (globalThis.crypto?.randomUUID
      ? globalThis.crypto.randomUUID()
      : `req-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`);
  const fetchConfig = {
    method: 'POST',
    url: '/agent/runs/stream',
    headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
    data: { ...payload, clientRequestId }
  };
  encryptRequestConfig(fetchConfig);
  const body = typeof fetchConfig.data === 'string' ? fetchConfig.data : JSON.stringify(fetchConfig.data);
  const response = await fetchWithAuthRefresh('/api/agent/runs/stream', {
    method: 'POST',
    headers: fetchConfig.headers,
    body,
    signal
  });
  if (!response.ok || !response.body) {
    throw new Error(`流式对话请求失败 (${response.status})`);
  }

  await consumeSseResponse(response, onEvent);
}

/**
 * 审批高危工具后流式续跑（POST /api/agent/runs/approve/stream）。
 */
export async function approveAgentRunStream(payload, { onEvent, signal } = {}) {
  const fetchConfig = {
    method: 'POST',
    url: '/agent/runs/approve/stream',
    headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
    data: payload
  };
  encryptRequestConfig(fetchConfig);
  const body = typeof fetchConfig.data === 'string' ? fetchConfig.data : JSON.stringify(fetchConfig.data);
  const response = await fetchWithAuthRefresh('/api/agent/runs/approve/stream', {
    method: 'POST',
    headers: fetchConfig.headers,
    body,
    signal
  });
  if (!response.ok || !response.body) {
    throw new Error(`审批续跑请求失败 (${response.status})`);
  }
  await consumeSseResponse(response, onEvent);
}

function dispatchSseFrame(frame, onEvent) {
  if (!frame) return;
  let currentEvent = 'message';
  let eventId = '';
  const dataLines = [];
  for (const line of frame.split(/\r?\n/)) {
    if (!line || line.startsWith(':')) continue;
    if (line.startsWith('id:')) {
      eventId = line.slice(3).trim();
    } else if (line.startsWith('event:')) {
      currentEvent = line.slice(6).trim();
    } else if (line.startsWith('data:')) {
      dataLines.push(line.slice(5).trimStart());
    }
  }
  if (dataLines.length === 0) return;
  const raw = dataLines.join('\n').trim();
  if (!raw) return;
  let parsed = raw;
  try {
    parsed = JSON.parse(raw);
  } catch {
    // keep raw text
  }
  onEvent?.(currentEvent, parsed, eventId);
}

async function consumeSseResponse(response, onEvent) {
  const reader = response.body.getReader();
  const decoder = new TextDecoder('utf-8');
  let buffer = '';

  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    const frames = buffer.split(/\r?\n\r?\n/);
    buffer = frames.pop() || '';
    for (const frame of frames) {
      dispatchSseFrame(frame, onEvent);
    }
  }
  buffer += decoder.decode();
  if (buffer.trim()) {
    dispatchSseFrame(buffer, onEvent);
  }
}

/**
 * SSE 断线重连回放（GET /api/agent/runs/{runId}/stream）。
 */
export async function reconnectAgentRunStream(runId, { lastEventId, onEvent, signal } = {}) {
  const headers = { Accept: 'text/event-stream' };
  if (lastEventId) {
    headers['Last-Event-ID'] = String(lastEventId);
  }
  const response = await fetchWithAuthRefresh(`/api/agent/runs/${runId}/stream`, { method: 'GET', headers, signal });
  if (!response.ok || !response.body) {
    throw new Error(`重连失败 (${response.status})`);
  }
  await consumeSseResponse(response, onEvent);
}
