#!/usr/bin/env node
/**
 * 前端 AI 业务逻辑审查 Agent（CLI 侧核心：review / gen-tests 两模式）
 * 来源：V1 quality-platform/vue-review/review.mjs 移植适配（ADV-127）。
 * 适配点：仓库根相对路径（v2 无 ai-admin，前端根由 FRONTEND_ROOT 配置，默认 frontend/）；
 *         规则源内联（L01-L10 权威表，随 v2 standards 演进需同步更新本文件 RULES 段）；
 *         前端目录不存在时 SKIP（exit 0，findings=[] + meta 标记 skip），对齐编排 SKIP 语义。
 * 用法：
 *   node review.mjs review --out <dir> [--req <需求md>] [--limit N]
 *   node review.mjs gen-tests [--findings <findings.json>] [--min-conf 0.55]
 * 配置优先级：process.env > quality/ai/.env.local（gitignored）；超时 180s、重试 2 次；token 落 meta.json。
 */
import fs from 'node:fs';
import path from 'node:path';
import { execSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '../../..');
const FRONTEND_ROOT = (process.env.FRONTEND_ROOT || (fs.existsSync(path.join(ROOT, 'frontend')) ? 'frontend' : (fs.existsSync(path.join(ROOT, 'web')) ? 'web' : 'frontend'))).replace(/\\/g, '/').replace(/\/$/, '');

const RULES = [
  '## 2. L01-L10 审查维度定义与条款映射（权威表）',
  '',
  '| 维度 | 规则 | 典型示例 | 权威条款/素材（映射） |',
  '|---|---|---|---|',
  '| L01 | 条件遗漏 | 缺少状态判断 | REQ/BIZ 维（SPEC-ACCEPTANCE-CRITERIA / SPEC-BUSINESS-PROCESS） |',
  '| L02 | 分支错误 | if/else 条件反 | 同上 |',
  '| L03 | 状态异常 | 已结束流程仍能编辑 | 三态完整（SPEC-INTERACTION-STATE-FEEDBACK） |',
  '| L04 | 数据异常 | 空值导致计算错误 | 空的三态契约（SPEC-VUE-DEVELOPMENT 表单校验约定） |',
  '| L05 | 数据一致性 | 删除成功但列表未更新 | SPEC-API-REQUESTS 写后一致性约定 |',
  '| L06 | 异步竞态 | 旧请求覆盖新请求 | 轮询与用户操作交错；请求序号/取消令牌 |',
  '| L07 | 交互异常 | 按钮重复提交 | 保存中防重复提交（SPEC-INTERACTION-STATE-FEEDBACK） |',
  '| L08 | 权限漏洞 | 无权限用户调用管理操作 | handler 首行权限守卫（SPEC-AUTHORIZATION / SPEC-RBAC-ENGINEERING）；按钮权限码同码 |',
  '| L09 | 流程缺陷 | 审批流程可以跳过 | BIZ 业务规则；--req 需求文档 |',
  '| L10 | 异常处理 | 接口失败后页面状态未恢复 | 错误口径与状态恢复（SPEC-VUE-DEVELOPMENT / SPEC-INTERACTION-STATE-FEEDBACK） |',
  '',
  '**项目特定审查素材**：',
  '',
  '- 写请求必须 data 传体、禁止 params（会绕过 SM4 上行加密，SPEC-CODE-SECURITY-14）；',
  '- 权限守卫必须放 handler 第一行、先于网络请求；',
  '- 千行级组件禁止继续扩张，新增功能拆子组件/composable（SPEC-FRONTEND-COMPONENTS）。'
].join('\n');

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
const MODEL = val('AI_GATEWAY_MODEL') || val('AI_GATEWAY_MODEL_PRIMARY') || 'qwen-plus';
const FALLBACK = val('AI_GATEWAY_MODEL_FALLBACK') || '';
if (!BASE || !KEY) { console.error('[vue-review] 缺 AI_GATEWAY_BASE_URL / AI_GATEWAY_API_KEY（process.env 或 quality/ai/.env.local）'); process.exit(1); }

const RULES_SET = new Set(Array.from({ length: 10 }, (_, i) => 'L' + String(i + 1).padStart(2, '0')));
const trunc = (s, n) => (s.length <= n ? s : s.slice(0, n) + '\n…（截断，原 ' + s.length + ' 字符）');
const num = (s) => s.split('\n').map((l, i) => (i + 1) + '│' + l).join('\n');
const rel = (p) => path.relative(ROOT, p).replace(/\\/g, '/');

async function call(model, sys, user, temperature) {
  const ctrl = new AbortController();
  const t = setTimeout(() => ctrl.abort(), 180000);
  try {
    const r = await fetch(BASE + '/chat/completions', {
      method: 'POST',
      headers: { Authorization: 'Bearer ' + KEY, 'Content-Type': 'application/json' },
      body: JSON.stringify({ model, messages: [{ role: 'system', content: sys }, { role: 'user', content: user }], temperature }),
      signal: ctrl.signal,
    });
    if (!r.ok) throw new Error('HTTP ' + r.status + ': ' + (await r.text()).slice(0, 200));
    return await r.json();
  } finally { clearTimeout(t); }
}
async function callRetry(sys, user, temperature, meta) {
  let out = null; const attempts = [];
  for (let i = 0; i < 3 && !out; i++) {
    const m = i < 2 ? MODEL : FALLBACK;
    if (!m) break;
    try { out = await call(m, sys, user, temperature); attempts.push(m + ':ok'); }
    catch (e) { attempts.push(m + ':' + String(e).slice(0, 80)); }
  }
  if (!out) { meta.failures.push(attempts.join(' | ')); return null; }
  meta.calls++; meta.tokens += out.usage?.total_tokens || 0;
  return out.choices?.[0]?.message?.content || '';
}
function parseJsonArray(text) {
  if (!text) return [];
  let t = text.replace(/```(?:json)?\r?\n?/g, '').trim();
  const s = t.indexOf('['), e = t.lastIndexOf(']');
  if (s === -1 || e <= s) return [];
  try { return JSON.parse(t.slice(s, e + 1)); } catch { return []; }
}

// ---- 改动面收集（git status porcelain，限 FRONTEND_ROOT 的 src 与 tests）----
function collectScope(limit) {
  const st = execSync('git status --porcelain -- ' + FRONTEND_ROOT + '/src ' + FRONTEND_ROOT + '/tests', { cwd: ROOT, encoding: 'utf8', maxBuffer: 16 * 1024 * 1024 });
  const files = [];
  const re = new RegExp('^(' + FRONTEND_ROOT.replace(/\./g, '\\.') + '\\/(src|tests)\\/).+\\.(vue|js|ts)$');
  for (const line of st.split('\n')) {
    if (line.length < 4) continue;
    const xy = line.slice(0, 2), rest = line.slice(3);
    let f = rest.includes(' -> ') ? rest.split(' -> ').pop() : rest;
    f = f.trim().replace(/^"|"$/g, '');
    if (xy.includes('D') && !xy.includes('M') && !xy.includes('A')) continue;
    if (!re.test(f)) continue;
    if (f.includes('/generated/')) continue;
    files.push(f);
  }
  return [...new Set(files)].sort().slice(0, limit || Infinity);
}
function diffOf(f) {
  try { return execSync('git diff HEAD -- "' + f + '"', { cwd: ROOT, encoding: 'utf8', maxBuffer: 8 * 1024 * 1024 }); }
  catch { return ''; }
}
// 依赖解析：@/ 别名（指向 FRONTEND_ROOT/src）+ 相对路径 → 源文件
function resolveDeps(absFile) {
  const src = fs.readFileSync(absFile, 'utf8');
  const dir = path.dirname(absFile);
  const out = new Set();
  for (const m of src.matchAll(/from\s+['"](@\/[^'"]+|\.{1,2}\/[^'"]+)['"]/g)) {
    let p = m[1];
    if (p.startsWith('@/')) p = path.join(ROOT, FRONTEND_ROOT, 'src', p.slice(2));
    else p = path.resolve(dir, p);
    for (const cand of [p, p + '.js', p + '.ts', p + '.vue', path.join(p, 'index.js'), path.join(p, 'index.ts')]) {
      if (fs.existsSync(cand) && fs.statSync(cand).isFile()) { out.add(cand); break; }
    }
  }
  return [...out].filter((p) => !p.includes('node_modules'));
}

// ---- 分组：同目录相邻优先，代码预算 36KB/组、≤3 文件/组 ----
function groupFiles(files) {
  const groups = []; let cur = [], curBytes = 0;
  for (const f of files) {
    let size;
    try { size = fs.statSync(path.join(ROOT, f)).size; } catch { continue; }
    if (cur.length && (cur.length >= 3 || curBytes + size > 36 * 1024)) { groups.push(cur); cur = []; curBytes = 0; }
    cur.push(f); curBytes += size;
  }
  if (cur.length) groups.push(cur);
  return groups;
}

// ============ review 模式 ============
async function doReview() {
  const t0 = Date.now();
  const feAbs = path.join(ROOT, FRONTEND_ROOT);
  const OUT = args.out || path.join(__dirname, 'out', new Date().toISOString().replace(/[-:T.]/g, '').slice(0, 14));
  fs.mkdirSync(OUT, { recursive: true });
  if (!fs.existsSync(feAbs)) {
    const msg = '前端目录不存在（FRONTEND_ROOT=' + FRONTEND_ROOT + '），跳过审查（SKIP 语义，不阻断）';
    fs.writeFileSync(path.join(OUT, 'findings.json'), '[]');
    fs.writeFileSync(path.join(OUT, 'meta.json'), JSON.stringify({ mode: 'review', status: 'SKIP', reason: msg, generatedAt: new Date().toISOString() }, null, 2));
    console.log('[vue-review] SKIP：' + msg);
    return;
  }
  const files = collectScope(+args.limit || 0);
  if (!files.length) {
    fs.writeFileSync(path.join(OUT, 'findings.json'), '[]');
    console.log('[vue-review] 无前端改动（' + FRONTEND_ROOT + '/src|tests），findings=[]');
    return;
  }
  const reqDoc = args.req && fs.existsSync(args.req) ? trunc(fs.readFileSync(args.req, 'utf8'), 8 * 1024) : null;
  const sys = fs.readFileSync(path.join(__dirname, 'prompts/vue-logic-review.md'), 'utf8').replace('{{RULES}}', RULES);
  const meta = { mode: 'review', model: MODEL, frontendRoot: FRONTEND_ROOT, files: files.length, groups: 0, calls: 0, tokens: 0, failures: [], generatedAt: new Date().toISOString() };
  const findings = [];
  let seq = 0;
  const groups = groupFiles(files); meta.groups = groups.length;
  let gi = 0;
  for (const group of groups) {
    gi++;
    const parts = [];
    if (reqDoc) parts.push('## 需求文档（业务规则判定依据）\n' + reqDoc);
    for (const f of group) {
      const abs = path.join(ROOT, f);
      const content = fs.existsSync(abs) ? fs.readFileSync(abs, 'utf8') : '';
      const d = diffOf(f);
      parts.push('### 文件 ' + f + (d ? '（本次改动 ' + d.split('\n').filter((l) => l.startsWith('+') && !l.startsWith('+++')).length + ' 行）' : '（新增未跟踪文件，全部为本次改动）') + '\n**改动 diff：**\n```diff\n' + trunc(d || '（无，新文件）', 10 * 1024) + '\n```\n**当前实现（带行号，evidence 行号以此为准）：**\n````\n' + num(trunc(content, 30 * 1024)) + '\n````');
    }
    const seen = new Set(group);
    const deps = [];
    for (const f of group) { for (const d of resolveDeps(path.join(ROOT, f))) { if (!seen.has(d) && deps.length < 5) { seen.add(d); deps.push(d); } } }
    if (deps.length) {
      parts.push('### 依赖上下文（业务链下游：api/store/utils）\n' + deps.map((d) => '````\n// ' + rel(d) + '\n' + trunc(fs.readFileSync(d, 'utf8'), 10 * 1024) + '\n````').join('\n'));
    }
    const content = await callRetry(sys, parts.join('\n\n'), 0.1, meta);
    for (const raw of parseJsonArray(content)) {
      const rule = String(raw.rule || '').toUpperCase();
      if (!RULES_SET.has(rule)) continue;
      const evidence = String(raw.evidence || '').trim();
      if (!evidence) continue;
      findings.push({
        id: 'F-' + String(++seq).padStart(3, '0'), rule,
        severity: ['P0', 'P1', 'P2', 'P3'].includes(raw.severity) ? raw.severity : 'P2',
        category: ['真实缺陷', '潜在风险', '建议'].includes(raw.category) ? raw.category : '潜在风险',
        confidence: Math.min(1, Math.max(0, Number(raw.confidence) || 0)),
        evidence, scene: String(raw.scene || ''), suggestion: String(raw.suggestion || ''),
        testScenario: String(raw.testScenario || ''),
      });
    }
    console.log('[vue-review] 组 ' + gi + '/' + groups.length + '：' + group.join(', ').slice(0, 80) + ' → 累计 ' + findings.length + ' findings');
  }
  fs.writeFileSync(path.join(OUT, 'findings.json'), JSON.stringify(findings, null, 2));
  meta.durationMs = Date.now() - t0;
  fs.writeFileSync(path.join(OUT, 'meta.json'), JSON.stringify(meta, null, 2));
  writeReport(OUT, findings, meta, reqDoc);
  console.log('[vue-review] 完成：' + findings.length + ' findings，报告 ' + path.join(OUT, 'report.md') + '（tokens ' + meta.tokens + '）');
}

function writeReport(OUT, findings, meta, reqDoc) {
  const byRule = {}, bySev = {};
  for (const f of findings) { byRule[f.rule] = (byRule[f.rule] || 0) + 1; bySev[f.severity] = (bySev[f.severity] || 0) + 1; }
  const row = (f) => '| ' + f.id + ' | ' + f.rule + ' | ' + f.severity + ' | ' + f.category + ' | ' + f.confidence + ' | `' + f.evidence + '` | ' + f.scene.replace(/\|/g, '/') + ' | ' + f.suggestion.replace(/\|/g, '/') + ' |';
  const L = ['# 前端 AI 业务逻辑审查报告（vue-review）', '',
    '- 时间：' + meta.generatedAt + ' ｜ 模型：' + meta.model + ' ｜ 前端根：' + meta.frontendRoot + ' ｜ 文件 ' + meta.files + ' / 分组 ' + meta.groups + ' ｜ tokens ' + meta.tokens + (meta.failures.length ? ' ｜ ⚠ 失败调用 ' + meta.failures.length + ' 次' : ''),
    '- 需求文档：' + (reqDoc ? '已提供' : '未提供（L01/L02/L09 仅按代码自身证据推断）') + ' ｜ 规则源：L01-L10（内联，v2 standards 映射版）',
    '- 纪律：AI 结论 advisory，不做门禁（QD-03）；每条含 file:line 证据（QD-06）', '',
    '## 汇总', '',
    '- 按维度：' + (Object.entries(byRule).map(([k, v]) => k + '=' + v).join(' ') || '无'),
    '- 按等级：' + ['P0', 'P1', 'P2', 'P3'].map((s) => s + '=' + (bySev[s] || 0)).join(' '), ''];
  const hot = findings.filter((f) => f.severity === 'P0' || f.severity === 'P1');
  L.push('## P0/P1（人工优先复核）', '', '| ID | 维度 | 等级 | 分类 | 置信度 | 证据 | 场景 | 建议 |', '|---|---|---|---|---|---|---|---|',
    ...(hot.length ? hot.map(row) : ['（无）']), '');
  const rest = findings.filter((f) => f.severity !== 'P0' && f.severity !== 'P1');
  L.push('## P2/P3（' + rest.length + ' 条）', '', ...(rest.length ? ['| ID | 维度 | 等级 | 分类 | 置信度 | 证据 | 场景 | 建议 |', '|---|---|---|---|---|---|---|---|', ...rest.map(row)] : ['（无）']), '');
  const scen = [...new Set(findings.map((f) => f.testScenario).filter(Boolean))];
  L.push('## 建议补充的测试场景（gen-tests 输入）', '', ...(scen.length ? scen.map((s, i) => (i + 1) + '. ' + s) : ['（无）']), '',
    '## 下一步', '',
    '1. 人工复核 P0/P1（AI 可能误报，QD-06 三分类仅供初筛）；',
    '2. `node review.mjs gen-tests` 按发现生成测试 → 验证 → 人工批准后移入 ' + FRONTEND_ROOT + '/tests/unit/（红线：禁止自动写入）。');
  fs.writeFileSync(path.join(OUT, 'report.md'), L.join('\n') + '\n');
}

// ============ gen-tests 模式 ============
async function doGenTests() {
  const minConf = +(args['min-conf'] || 0.55);
  const findFile = args.findings || (() => {
    const dirs = fs.readdirSync(path.join(__dirname, 'out')).filter((d) => /^\d{4}/.test(d)).sort();
    return dirs.length ? path.join(__dirname, 'out', dirs.at(-1), 'findings.json') : null;
  })();
  if (!findFile || !fs.existsSync(findFile)) { console.error('[vue-review] 找不到 findings.json（先跑 review 或 --findings 指定）'); process.exit(1); }
  const all = JSON.parse(fs.readFileSync(findFile, 'utf8'));
  const picked = all.filter((f) => f.category !== '建议' && f.confidence >= minConf && f.testScenario);
  if (!picked.length) { console.log('[vue-review] 无满足阈值（conf>=' + minConf + ' 且有 testScenario）的 finding，共 ' + all.length + ' 条'); return; }
  const sys = fs.readFileSync(path.join(__dirname, 'prompts/vue-testgen.md'), 'utf8');
  const TS = new Date().toISOString().replace(/[-:T.]/g, '').slice(0, 14);
  const GENDIR = path.join(ROOT, FRONTEND_ROOT, 'tests/unit/generated', TS); fs.mkdirSync(GENDIR, { recursive: true });
  const meta = { mode: 'gen-tests', model: MODEL, source: findFile, picked: picked.length, calls: 0, tokens: 0, failures: [], generated: [], generatedAt: new Date().toISOString() };
  const byFile = {};
  for (const f of picked) {
    const file = f.evidence.split(':')[0];
    (byFile[file] ||= []).push(f);
  }
  for (const [file, fs_] of Object.entries(byFile)) {
    const abs = path.join(ROOT, file);
    if (!fs.existsSync(abs)) { console.warn('[vue-review] 跳过（文件不存在）：' + file); continue; }
    const base = file.replace(new RegExp('^' + FRONTEND_ROOT.replace(/\./g, '\\.') + '/'), '').replace(/\//g, '-').replace(/\.(vue|js|ts)$/, '');
    const user = ['## 待测文件 ' + file, '````', trunc(fs.readFileSync(abs, 'utf8'), 40 * 1024), '````', '', '## 审查发现（按此生成用例）'].concat(
      fs_.map((f) => '- [' + f.id + '/' + f.rule + '/' + f.severity + '] 场景：' + f.scene + '；建议：' + f.suggestion + '；测试场景：' + f.testScenario),
    ).join('\n');
    const content = await callRetry(sys, user, 0.2, meta);
    if (!content) continue;
    const unit = (content.match(/```\s*vitest\r?\n([\s\S]*?)```/) || [])[1];
    const e2e = (content.match(/```\s*playwright\r?\n([\s\S]*?)```/) || [])[1];
    if (unit) { const p = path.join(GENDIR, base + '.gen.spec.js'); fs.writeFileSync(p, unit.trimEnd() + '\n'); meta.generated.push(p); }
    if (e2e) { const p = path.join(GENDIR, base + '.e2e.js'); fs.writeFileSync(p, e2e.trimEnd() + '\n'); meta.generated.push(p); }
    console.log('[vue-review] gen ' + file + ' → ' + ([unit && 'unit', e2e && 'e2e'].filter(Boolean).join('+') || '无产物'));
  }
  fs.writeFileSync(path.join(GENDIR, 'gen-meta.json'), JSON.stringify(meta, null, 2));
  console.log('[vue-review] 产物 ' + GENDIR + '（' + meta.generated.length + ' 文件，tokens ' + meta.tokens + '）');
  console.log('[vue-review] 人工批准后移入 ' + FRONTEND_ROOT + '/tests/unit/（E2E 移 tests/），禁止自动写入正式目录');
}

args._mode = process.argv[2] || 'review';
if (args._mode === 'gen-tests') await doGenTests(); else await doReview();
