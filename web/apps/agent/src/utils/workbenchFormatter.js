/**
 * Agent 工作台输出格式化工具：
 * 1. 解包意外透出的 ReAct JSON 信封，避免页面直接输出原始 JSON；
 * 2. 将 Skill 加载、Function Call 入参/出参结构化为可读摘要与可折叠 JSON；
 * 3. 提供 XSS 安全的 Markdown 渲染（先全量 HTML 转义再转换标签）。
 */

const REACT_KEYS = ['thought', 'action', 'finalAnswer', 'skillCode', 'toolCode', 'toolArgs', 'toolCalls'];

/**
 * 运行状态 → 视觉语义的映射（B11-3）。
 * 这里是唯一的枚举映射点：页面只消费 tone，不再各自判断状态该用什么颜色。
 * 新增后端状态时只需在此登记；未登记状态按「进行中」处理，不会渲染成错误态。
 */
export const RUN_STATUS_TONE = Object.freeze({
  PENDING: 'running',
  RUNNING: 'running',
  WAITING_APPROVAL: 'warning',
  COMPLETED: 'success',
  FAILED: 'danger',
  ABORTED: 'danger',
  CANCELLED: 'danger'
});

const RUN_STATUS_LABEL = {
  COMPLETED: '已完成',
  RUNNING: '执行中',
  PENDING: '排队中',
  WAITING_APPROVAL: '待审批',
  FAILED: '执行失败',
  ABORTED: '已中止',
  CANCELLED: '已停止',
  QUEUED_SUPPLEMENT: '已补充'
};

/**
 * 格式化双路溯源标签：仅展示角标与文档/数据集名称，严禁暴露内部 ID（docId / ds:xxx）。
 */
export function formatCitationLabel(cit = {}) {
  const kind = String(cit.kind || '').toUpperCase();
  const badge = cit.badge || (kind === 'DATASET' ? '[DW]' : '[KB]');
  const rawTitle = typeof cit.title === 'string' ? cit.title.trim() : '';
  const isRawId = !rawTitle
    || /^文档\s*#\d+$/.test(rawTitle)
    || /^ds:\d+$/i.test(rawTitle)
    || /^\d+$/.test(rawTitle);
  const title = isRawId
    ? (kind === 'DATASET' ? '数据仓数据集' : '知识库文档')
    : rawTitle;
  return `${badge} ${title}`;
}

export function runStatusLabel(status) {
  const key = String(status ?? '').trim().toUpperCase();
  return RUN_STATUS_LABEL[key] || status || '';
}

export function runStatusTone(status) {
  return RUN_STATUS_TONE[String(status ?? '').trim().toUpperCase()] || 'running';
}

/**
 * 轨迹步骤 → 视觉语义。步骤表没有独立状态列，按审批/护栏/结果三要素推导。
 */
export function traceStepTone(step = {}) {
  const approval = String(step.approvalStatus || '').toUpperCase();
  if (approval === 'PENDING') return 'warning';
  if (approval === 'REJECTED') return 'danger';
  const guardrail = String(step.guardrailAction || '').toUpperCase();
  if (guardrail && guardrail !== 'NONE') return 'danger';
  if (String(step.stepType || '').toUpperCase() === 'TOOL_CALL') {
    return step.toolResultSummary ? 'success' : 'running';
  }
  return 'success';
}

export function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

export function stripCodeFence(raw) {
  const trimmed = String(raw ?? '').trim();
  if (!trimmed.startsWith('```')) return trimmed;
  const firstNl = trimmed.indexOf('\n');
  const lastFence = trimmed.lastIndexOf('```');
  if (firstNl > 0 && lastFence > firstNl) {
    return trimmed.slice(firstNl + 1, lastFence).trim();
  }
  return trimmed;
}

export function tryParseJson(raw) {
  if (raw == null) return null;
  if (typeof raw === 'object') return raw;
  const text = stripCodeFence(raw);
  if (!text || (text[0] !== '{' && text[0] !== '[')) return null;
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

export function formatJsonPretty(val) {
  if (val == null) return '';
  if (typeof val === 'string') {
    const parsed = tryParseJson(val);
    return parsed !== null ? JSON.stringify(parsed, null, 2) : val;
  }
  try {
    return JSON.stringify(val, null, 2);
  } catch {
    return String(val);
  }
}

function isReactEnvelope(obj) {
  if (!obj || typeof obj !== 'object' || Array.isArray(obj)) return false;
  return REACT_KEYS.filter((k) => Object.prototype.hasOwnProperty.call(obj, k)).length >= 2
    || (Object.prototype.hasOwnProperty.call(obj, 'action') && (
      Object.prototype.hasOwnProperty.call(obj, 'finalAnswer')
      || Object.prototype.hasOwnProperty.call(obj, 'thought')
    ));
}

function formatStructuredPayload(val) {
  if (typeof val === 'string') return val;
  if (val == null) return '';
  return `\`\`\`json\n${JSON.stringify(val, null, 2)}\n\`\`\``;
}

/**
 * 若流式或历史回答中包含 ReAct JSON 信封或裸 JSON，转换为更友好的 Markdown 展示。
 */
export function unwrapAgentAnswer(raw) {
  const text = String(raw ?? '');
  if (!text.trim()) return '';

  const parsed = tryParseJson(text);
  if (parsed !== null) {
    const unwrapped = (parsed && typeof parsed === 'object' && !Array.isArray(parsed)
      && parsed.type === 'object' && parsed.properties && typeof parsed.properties === 'object')
      ? parsed.properties
      : parsed;
    if (isReactEnvelope(unwrapped)) {
      const candidate = unwrapped.finalAnswer ?? unwrapped.question ?? unwrapped.answer ?? unwrapped.message ?? unwrapped.content;
      if (candidate !== undefined && candidate !== null && String(candidate).trim() !== '') {
        return typeof candidate === 'string' ? candidate : formatStructuredPayload(candidate);
      }
      if (unwrapped.thought) {
        return String(unwrapped.thought);
      }
    }
    return `\`\`\`json\n${JSON.stringify(parsed, null, 2)}\n\`\`\``;
  }

  // 流式输出尚未闭合的 ReAct JSON 时，提前抽取 finalAnswer 字段内容避免闪烁原始 JSON
  const trimmed = text.trim();
  if (trimmed.startsWith('{') && (trimmed.includes('"thought"') || trimmed.includes('"action"'))) {
    const match = trimmed.match(/"finalAnswer"\s*:\s*"([\s\S]*)$/);
    if (match) {
      return match[1]
        .replace(/"\s*,?\s*\}?\s*$/, '')
        .replace(/\\n/g, '\n')
        .replace(/\\"/g, '"')
        .replace(/\\\\/g, '\\');
    }
  }
  return text;
}

export function summarizeKeyValues(obj, maxItems = 6) {
  if (!obj || typeof obj !== 'object' || Array.isArray(obj)) return [];
  const HIDDEN_ID_KEYS = new Set(['kbId', 'docId', 'datasetId', 'chunkId']);
  return Object.entries(obj)
    .filter(([key]) => !HIDDEN_ID_KEYS.has(key))
    .slice(0, maxItems)
    .map(([key, value]) => {
      let display;
      if (value === null || value === undefined) {
        display = '-';
      } else if (key === 'datasetOrTable' && typeof value === 'string' && /^ds:\d+$/i.test(value.trim())) {
        display = '已关联数据集';
      } else if (Array.isArray(value)) {
        display = `共 ${value.length} 项`;
      } else if (typeof value === 'object') {
        const innerName = value.className || value.name || value.title || value.label || value.code || value.classCode;
        display = innerName ? String(innerName) : `包含 ${Object.keys(value).length} 个字段`;
      } else {
        display = String(value);
      }
      if (display.length > 80) {
        display = `${display.slice(0, 80)}…`;
      }
      return { key, value: display };
    });
}

function summarizeTruncatedJson(rawText) {
  const kvItems = [];
  const codeMatch = rawText.match(/"code"\s*:\s*(\d+)/);
  const successMatch = rawText.match(/"success"\s*:\s*(true|false)/);
  const msgMatch = rawText.match(/"message"\s*:\s*"([^"]*)"/);
  const classNameMatch = rawText.match(/"className"\s*:\s*"([^"]*)"/);
  const classCodeMatch = rawText.match(/"classCode"\s*:\s*"([^"]*)"/);

  const isSuccess = successMatch ? successMatch[1] === 'true' : (codeMatch ? Number(codeMatch[1]) < 400 : true);
  kvItems.push({ key: '状态', value: isSuccess ? '执行成功' : '执行失败' });
  if (classNameMatch?.[1]) {
    kvItems.push({ key: '对象', value: classCodeMatch?.[1] ? `${classNameMatch[1]} (${classCodeMatch[1]})` : classNameMatch[1] });
  }
  if (msgMatch?.[1] && msgMatch[1] !== 'ok' && msgMatch[1] !== 'success') {
    kvItems.push({ key: '说明', value: msgMatch[1] });
  }
  return {
    kvItems,
    text: isSuccess ? '已返回结构化数据' : (msgMatch?.[1] || '工具执行未通过'),
    ok: isSuccess
  };
}

function buildResultStep(toolCode, rawSummary) {
  const parsed = tryParseJson(rawSummary);
  if (parsed !== null) {
    let kvItems = [];
    let text = '';
    let tone = 'success';
    if (Array.isArray(parsed)) {
      kvItems = [{ key: '条数', value: `${parsed.length} 条记录` }];
      text = `共返回 ${parsed.length} 条数据`;
    } else if (parsed && typeof parsed === 'object' && ('code' in parsed || 'success' in parsed) && 'data' in parsed) {
      const ok = parsed.success !== false && (parsed.code == null || Number(parsed.code) < 400);
      tone = ok ? 'success' : 'danger';
      kvItems.push({ key: '状态', value: ok ? '执行成功' : '执行失败' });
      if (parsed.message && parsed.message !== 'ok' && parsed.message !== 'success') {
        kvItems.push({ key: '说明', value: String(parsed.message) });
      }
      if (Array.isArray(parsed.data)) {
        kvItems.push({ key: '结果数', value: `${parsed.data.length} 条` });
      } else if (parsed.data && typeof parsed.data === 'object') {
        kvItems.push(...summarizeKeyValues(parsed.data, 4));
      }
    } else {
      kvItems = summarizeKeyValues(parsed, 5);
    }
    return {
      type: 'RESULT',
      label: '工具返回',
      title: toolCode || '执行结果',
      badges: [],
      kvItems,
      text,
      prettyJson: JSON.stringify(parsed, null, 2),
      tone
    };
  }
  const rawStr = String(rawSummary || '').trim();
  const stripped = stripCodeFence(rawStr);
  if (stripped.startsWith('{') || stripped.startsWith('[')) {
    const fallback = summarizeTruncatedJson(stripped);
    return {
      type: 'RESULT',
      label: '工具返回',
      title: toolCode || '执行结果',
      badges: [],
      kvItems: fallback.kvItems,
      text: fallback.text,
      prettyJson: rawStr,
      tone: fallback.ok ? 'success' : 'danger'
    };
  }
  return {
    type: 'RESULT',
    label: '工具返回',
    title: toolCode || '执行结果',
    badges: [],
    kvItems: [],
    text: rawStr || '执行完成',
    prettyJson: '',
    tone: 'success'
  };
}

export function formatLiveEvent(eventName, data = {}) {
  if (eventName === 'thinking') {
    return {
      type: 'THINKING',
      label: `思考 #${data.stepNo || ''}`.trim(),
      title: '',
      badges: [],
      kvItems: [],
      text: data.thought || '',
      prettyJson: '',
      tone: 'running'
    };
  }
  if (eventName === 'skill_loaded') {
    const tools = Array.isArray(data.unlockedTools) ? data.unlockedTools : [];
    return {
      type: 'SKILL',
      label: '加载技能',
      title: data.skillName || data.skillCode || '未命名技能',
      badges: tools,
      kvItems: [],
      text: tools.length > 0 ? `已解锁 ${tools.length} 个工具` : '已加载技能 SOP',
      prettyJson: '',
      tone: 'running'
    };
  }
  if (eventName === 'tool_call') {
    const args = data.args && typeof data.args === 'object' ? data.args : {};
    const hasArgs = Object.keys(args).length > 0;
    return {
      type: 'TOOL',
      label: '调用工具',
      title: data.toolName ? `${data.toolName} (${data.toolCode})` : (data.toolCode || '未知工具'),
      badges: [],
      kvItems: summarizeKeyValues(args, 6),
      text: hasArgs ? '' : '无入参',
      prettyJson: hasArgs ? JSON.stringify(args, null, 2) : '',
      tone: 'running'
    };
  }
  if (eventName === 'tool_result') {
    return buildResultStep(data.toolCode, data.summary);
  }
  return null;
}

export function formatHistorySteps(steps = []) {
  const result = [];
  for (const s of steps) {
    if (s.stepType === 'SKILL_LOAD') {
      result.push({
        type: 'SKILL',
        label: `加载技能 #${s.stepNo}`,
        title: s.skillCode || 'Skill',
        badges: [],
        kvItems: [],
        text: s.toolResultSummary ? String(s.toolResultSummary).split('\n')[0] : '已加载技能 SOP',
        prettyJson: '',
        tone: 'success'
      });
    } else if (s.stepType === 'TOOL_CALL') {
      const parsedArgs = tryParseJson(s.toolArgsJson);
      const argsObj = parsedArgs && typeof parsedArgs === 'object' ? parsedArgs : {};
      const hasArgs = Object.keys(argsObj).length > 0;
      result.push({
        type: 'TOOL',
        label: `调用工具 #${s.stepNo}`,
        title: s.toolCode || 'Tool',
        badges: [],
        kvItems: summarizeKeyValues(argsObj, 6),
        text: hasArgs ? '' : '无入参',
        prettyJson: hasArgs ? JSON.stringify(argsObj, null, 2) : '',
        tone: 'success'
      });
      if (s.toolResultSummary) {
        result.push(buildResultStep(s.toolCode, s.toolResultSummary));
      }
    } else if (s.stepType === 'DELEGATE') {
      result.push({
        type: 'DELEGATE',
        label: `委派专职 #${s.stepNo}`,
        title: s.agentCode || 'Specialist',
        badges: [],
        kvItems: [],
        text: s.toolResultSummary || '',
        prettyJson: '',
        tone: 'success'
      });
    }
  }
  return result;
}

function renderInlineMarkdown(escapedLine) {
  return escapedLine
    .replace(/`([^`]+)`/g, '<code class="md-inline-code">$1</code>')
    .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
    .replace(/(^|[^*])\*([^*]+)\*(?!\*)/g, '$1<em>$2</em>');
}

function isTableRow(line) {
  const t = line.trim();
  return t.startsWith('|') && t.endsWith('|') && t.includes('|');
}

function isTableDivider(line) {
  const t = line.trim();
  return /^\|[\s:|-]+\|$/.test(t);
}

/**
 * XSS 安全的轻量 Markdown 渲染器（用于 Agent 回答区）。
 */
export function renderSafeMarkdown(md) {
  const source = String(md ?? '');
  if (!source.trim()) return '';
  const escaped = escapeHtml(source);
  const lines = escaped.split(/\r?\n/);
  const html = [];
  let inCode = false;
  let listType = null;
  let inTable = false;

  const closeList = () => {
    if (listType) {
      html.push(listType === 'ol' ? '</ol>' : '</ul>');
      listType = null;
    }
  };
  const closeTable = () => {
    if (inTable) {
      html.push('</tbody></table></div>');
      inTable = false;
    }
  };

  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    if (line.trim().startsWith('```')) {
      closeList();
      closeTable();
      if (!inCode) {
        const lang = line.trim().slice(3).trim();
        const badge = lang ? `<div class="md-code-lang">${lang}</div>` : '';
        html.push(`<div class="md-code-wrap">${badge}<pre class="md-code"><code>`);
        inCode = true;
      } else {
        html.push('</code></pre></div>');
        inCode = false;
      }
      continue;
    }
    if (inCode) {
      html.push(`${line}\n`);
      continue;
    }

    if (isTableRow(line)) {
      closeList();
      const cells = line.trim().slice(1, -1).split('|').map((c) => c.trim());
      if (!inTable) {
        const nextLine = lines[i + 1] || '';
        const hasHeader = isTableDivider(nextLine);
        html.push('<div class="md-table-wrap"><table class="md-table">');
        if (hasHeader) {
          html.push(`<thead><tr>${cells.map((c) => `<th>${renderInlineMarkdown(c)}</th>`).join('')}</tr></thead><tbody>`);
          i++;
        } else {
          html.push(`<tbody><tr>${cells.map((c) => `<td>${renderInlineMarkdown(c)}</td>`).join('')}</tr>`);
        }
        inTable = true;
      } else if (!isTableDivider(line)) {
        html.push(`<tr>${cells.map((c) => `<td>${renderInlineMarkdown(c)}</td>`).join('')}</tr>`);
      }
      continue;
    }
    closeTable();

    if (/^---+$/.test(line.trim())) {
      closeList();
      html.push('<hr class="md-hr"/>');
    } else if (line.startsWith('#### ')) {
      closeList();
      html.push(`<h4>${renderInlineMarkdown(line.slice(5))}</h4>`);
    } else if (line.startsWith('### ')) {
      closeList();
      html.push(`<h3>${renderInlineMarkdown(line.slice(4))}</h3>`);
    } else if (line.startsWith('## ')) {
      closeList();
      html.push(`<h2>${renderInlineMarkdown(line.slice(3))}</h2>`);
    } else if (line.startsWith('# ')) {
      closeList();
      html.push(`<h1>${renderInlineMarkdown(line.slice(2))}</h1>`);
    } else if (line.startsWith('&gt; ')) {
      closeList();
      html.push(`<blockquote class="md-quote">${renderInlineMarkdown(line.slice(5))}</blockquote>`);
    } else if (/^[-*]\s+/.test(line)) {
      if (listType !== 'ul') {
        closeList();
        html.push('<ul class="md-list">');
        listType = 'ul';
      }
      html.push(`<li>${renderInlineMarkdown(line.replace(/^[-*]\s+/, ''))}</li>`);
    } else if (/^\d+\.\s+/.test(line)) {
      if (listType !== 'ol') {
        closeList();
        html.push('<ol class="md-list">');
        listType = 'ol';
      }
      html.push(`<li>${renderInlineMarkdown(line.replace(/^\d+\.\s+/, ''))}</li>`);
    } else if (!line.trim()) {
      closeList();
    } else {
      closeList();
      html.push(`<p>${renderInlineMarkdown(line)}</p>`);
    }
  }

  closeList();
  closeTable();
  if (inCode) html.push('</code></pre></div>');
  return html.join('');
}
