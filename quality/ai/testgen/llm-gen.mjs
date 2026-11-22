#!/usr/bin/env node
/**
 * AI 单元测试生成（LLM 模式）—— OpenAI 兼容网关（DashScope 兼容端点）。
 * 来源：V1 quality-platform/testgen/llm-gen.mjs 移植适配（ADV-127）。
 * EvoSuite 进化引擎未移植：V1 的 --evo-scaffold 入口改为通用 --scaffold 覆盖线索输入。
 * 用法：node llm-gen.mjs --class-source <file> --fqcn <FQCN> [--out <dir>] [--scaffold <file>] [--model <id>]
 * 配置优先级：process.env > quality/ai/.env.local（gitignored）；
 *           超时 120s、重试 2 次、失败降级备用模型；Token 用量落 meta.json。
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '../../..');

const args = Object.fromEntries(process.argv.slice(2).reduce((a, v, i, arr) => {
  if (v.startsWith('--')) a.push([v.slice(2), arr[i + 1]]);
  return a;
}, []));

const env = {};
const envLocal = path.join(ROOT, 'quality/ai/.env.local');
if (fs.existsSync(envLocal)) {
  for (const line of fs.readFileSync(envLocal, 'utf8').split(/\r?\n/)) {
    const m = line.match(/^([A-Z0-9_]+)=(.*)$/);
    if (m) env[m[1]] = m[2].trim();
  }
}
const val = (k) => process.env[k] || env[k];
const BASE = val('AI_GATEWAY_BASE_URL'), KEY = val('AI_GATEWAY_API_KEY');
const MODEL = args.model || val('AI_GATEWAY_MODEL') || val('AI_GATEWAY_MODEL_PRIMARY') || 'qwen-plus';
const FALLBACK = val('AI_GATEWAY_MODEL_FALLBACK') || '';
if (!BASE || !KEY) { console.error('[llm-gen] 缺 AI_GATEWAY_BASE_URL / AI_GATEWAY_API_KEY（process.env 或 quality/ai/.env.local）'); process.exit(1); }
if (!args['class-source'] || !args.fqcn) { console.error('[llm-gen] 用法：node llm-gen.mjs --class-source <file> --fqcn <FQCN> [--out <dir>] [--scaffold <file>] [--model <id>]'); process.exit(2); }

const cls = args.fqcn.split('.').pop();
const src = fs.readFileSync(args['class-source'], 'utf8');
const scaffold = args.scaffold ? fs.readFileSync(args.scaffold, 'utf8') : null;
const sys = fs.readFileSync(path.join(__dirname, 'prompts/java-unittest.md'), 'utf8');

const TICK = String.fromCharCode(96);
const fence = (lang, body) => TICK.repeat(3) + lang + '\n' + body + '\n' + TICK.repeat(3);

const user = [
  '## 被测类（' + args.fqcn + '）\n' + fence('java', src),
  scaffold ? '## 覆盖线索脚手架（保留其触达的分支意图，重写为 JUnit5+业务断言）\n' + fence('java', scaffold) : '',
].filter(Boolean).join('\n\n');

async function call(model) {
  const ctrl = new AbortController();
  const t = setTimeout(() => ctrl.abort(), 120000);
  try {
    const r = await fetch(BASE + '/chat/completions', {
      method: 'POST',
      headers: { Authorization: 'Bearer ' + KEY, 'Content-Type': 'application/json' },
      body: JSON.stringify({ model, messages: [{ role: 'system', content: sys }, { role: 'user', content: user }], temperature: 0.2 }),
      signal: ctrl.signal,
    });
    if (!r.ok) throw new Error('HTTP ' + r.status + ': ' + (await r.text()).slice(0, 200));
    return await r.json();
  } finally { clearTimeout(t); }
}

let out = null, usedModel = MODEL; const attempts = [];
for (let i = 0; i < 3 && !out; i++) {
  const m = i < 2 ? MODEL : FALLBACK;
  if (!m) break;
  try { out = await call(m); usedModel = m; attempts.push(m + ':ok'); }
  catch (e) { attempts.push(m + ':' + String(e).slice(0, 80)); }
}
if (!out) { console.error('[llm-gen] 全部尝试失败：', attempts.join(' | ')); process.exit(1); }

const content = out.choices?.[0]?.message?.content || '';
const code = (content.match(new RegExp(TICK + '{3}java\\r?\\n([\\s\\S]*?)' + TICK + '{3}')) || [])[1] || content;
const OUT = args.out || path.join(__dirname, 'out', new Date().toISOString().replace(/[-:T.]/g, '').slice(0, 14));
fs.mkdirSync(OUT, { recursive: true });
const outFile = path.join(OUT, cls + 'LLMTest.java');
fs.writeFileSync(outFile, code.trimEnd() + '\n');
fs.writeFileSync(path.join(OUT, 'meta.json'), JSON.stringify({
  fqcn: args.fqcn, model: usedModel, attempts,
  usage: out.usage || null, generatedAt: new Date().toISOString(), file: outFile,
}, null, 2));
console.log('[llm-gen] ' + usedModel + ' -> ' + outFile + '（tokens: ' + JSON.stringify(out.usage || {}) + '）');
