#!/usr/bin/env node
/**
 * EvoLLM 式混合管线的 LLM 侧：调用 OpenAI 兼容网关（zcode）生成 JUnit5 测试
 * 用法：node llm-gen.mjs --class-source <file> --fqcn <FQCN> --out <dir> [--evo-scaffold <file>] [--coverage <file>]
 * 配置：v2 移植（ADV-151）——按顺序探测 ../../.env.quality.local → ../../.env，取首个存在的文件；
 *       超时 120s、重试 2 次、失败降级备用模型；Token 用量落 meta.json
 */
import fs from 'node:fs';
import path from 'node:path';

const args = Object.fromEntries(process.argv.slice(2).reduce((a, v, i, arr) => {
  if (v.startsWith('--')) a.push([v.slice(2), arr[i + 1]]);
  return a;
}, []));

// v2 凭据文件探测：优先 .env.quality.local（gitignore），回退 .env（v2 本地编排约定）
const envCandidates = [
  new URL('../../.env.quality.local', import.meta.url),
  new URL('../../.env', import.meta.url),
];
const envFile = envCandidates.find((u) => fs.existsSync(u));
const env = {};
if (envFile) {
  for (const line of fs.readFileSync(envFile, 'utf8').split(/\r?\n/)) {
    const m = line.match(/^([A-Z0-9_]+)=(.*)$/);
    if (m) env[m[1]] = m[2];
  }
}
const BASE = env.AI_GATEWAY_BASE_URL, KEY = env.AI_GATEWAY_API_KEY;
const MODEL = args.model || env.AI_GATEWAY_MODEL_PRIMARY || 'glm-5.3-flash';
const FALLBACK = env.AI_GATEWAY_MODEL_FALLBACK || '';
if (!BASE || !KEY) { console.error('[llm-gen] 凭据文件缺 AI_GATEWAY_* 配置（探测顺序：.env.quality.local → .env）'); process.exit(1); }

const cls = args.fqcn.split('.').pop();
const src = fs.readFileSync(args['class-source'], 'utf8');
const scaffold = args['evo-scaffold'] ? fs.readFileSync(args['evo-scaffold'], 'utf8') : null;
const coverage = args['coverage'] ? fs.readFileSync(args['coverage'], 'utf8') : null;
const sys = fs.readFileSync(new URL('./prompts/java-unittest.md', import.meta.url), 'utf8');

const user = [
  `## 被测类（${args.fqcn}）\n\`\`\`java\n${src}\n\`\`\``,
  scaffold ? `## EvoSuite 脚手架（覆盖线索，重写为 JUnit5+业务断言）\n\`\`\`java\n${scaffold}\n\`\`\`` : '',
  coverage ? `## 覆盖率缺口（优先补）\n\`\`\`\n${coverage}\n\`\`\`` : '',
].filter(Boolean).join('\n\n');

async function call(model) {
  const ctrl = new AbortController();
  const t = setTimeout(() => ctrl.abort(), 120000);
  try {
    const r = await fetch(`${BASE}/chat/completions`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${KEY}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ model, messages: [{ role: 'system', content: sys }, { role: 'user', content: user }], temperature: 0.2 }),
      signal: ctrl.signal,
    });
    if (!r.ok) throw new Error(`HTTP ${r.status}: ${(await r.text()).slice(0, 200)}`);
    return await r.json();
  } finally { clearTimeout(t); }
}

let out = null, usedModel = MODEL, attempts = [];
for (let i = 0; i < 3 && !out; i++) {
  const m = i < 2 ? MODEL : FALLBACK;
  if (!m) break;
  try { out = await call(m); usedModel = m; attempts.push(`${m}:ok`); }
  catch (e) { attempts.push(`${m}:${String(e).slice(0, 80)}`); }
}
if (!out) { console.error('[llm-gen] 全部尝试失败：', attempts.join(' | ')); process.exit(1); }

const content = out.choices?.[0]?.message?.content || '';
const code = (content.match(/```java\r?\n([\s\S]*?)```/) || [])[1] || content;
fs.mkdirSync(args.out, { recursive: true });
const outFile = path.join(args.out, `${cls}LLMTest.java`);
fs.writeFileSync(outFile, code.trimEnd() + '\n');
fs.writeFileSync(path.join(args.out, 'meta.json'), JSON.stringify({
  fqcn: args.fqcn, model: usedModel, attempts,
  usage: out.usage || null, generatedAt: new Date().toISOString(), file: outFile,
}, null, 2));
console.log(`[llm-gen] ${usedModel} -> ${outFile}（tokens: ${JSON.stringify(out.usage || {})}）`);
