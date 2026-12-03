#!/usr/bin/env node
// ai-demo-v2 Phase 0 门禁守卫（ADV-157 / SPEC-TASK-MANAGEMENT-14）
// 契约：stdin 读取 Codex PreToolUse 事件 JSON；拒绝时输出 permissionDecision=deny 并 exit 0。
// 覆盖：apply_patch / Edit / Write 对 api|common|gateway|web|ops 的写入；
//       `--git` 模式供 .git/hooks/pre-commit 调用，检查暂存文件，失败 exit 1。
// 边界：只校验“是否存在覆盖目标的 phase0 任务包”，不替代 Jira 实单核验、写域归属和独立验收。

import { appendFileSync, existsSync, mkdirSync, readdirSync, readFileSync } from "node:fs";
import { spawnSync } from "node:child_process";
import path from "node:path";

const BUSINESS = /^(?:api|common|gateway|web|ops)\//;
const ACTIVE_STATES = new Set(["READY", "RUNNING"]);
const ADV_ISSUE = /^ADV-[1-9][0-9]*$/;
const LOCAL_ISSUE = /^LOCAL-[0-9]{8}-[A-Za-z0-9-]+$/;
const VERIFIED_AT = /^[0-9]{4}-[0-9]{2}-[0-9]{2}(?:[T ][0-9:.+Z-]+)?$/;
const TOOLS = new Set(["apply_patch", "Edit", "Write"]);
const PHASE0_STEPS = "步骤：mcp-atlassian who_am_i 验权 → 在 project = ADV 执行 JQL 查重 → 建单/绑单并显式设置受托人 → 流转进行中 → 在 agents/tasks/*.json 写入 phase0（provider/issue_key/status=IN_PROGRESS/assignee/verified_at/verification；Jira 需 parent_key 与 duplicate_check；仅 Jira 不可达时用 LOCAL-YYYYMMDD-SLUG + jira_unreachable + sync_todo）。";

function findRepoRoot(start) {
  let dir = path.resolve(start || process.cwd());
  for (let i = 0; i < 12; i += 1) {
    if (existsSync(path.join(dir, ".git")) || existsSync(path.join(dir, ".codex"))) return dir;
    const parent = path.dirname(dir);
    if (parent === dir) break;
    dir = parent;
  }
  return path.resolve(start || process.cwd());
}

function readStdin() {
  return new Promise((resolve) => {
    let buf = "";
    process.stdin.setEncoding("utf8");
    process.stdin.on("data", (chunk) => { buf += chunk; });
    process.stdin.on("end", () => resolve(buf));
    process.stdin.on("error", () => resolve(buf));
  });
}

function escapeLiteral(text) {
  return text.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

// 与 .agent/tools/agent_core.py 的 matches() 保持一致：'*' 不跨目录，'**' 跨目录。
function globToRegExp(pattern) {
  const parts = pattern.split("/");
  let out = "";
  parts.forEach((part, index) => {
    const last = index === parts.length - 1;
    if (part === "**") {
      out += last ? "(?:[^/]+(?:/[^/]+)*)?" : "(?:[^/]+/)*";
      return;
    }
    out += part.split("*").map(escapeLiteral).join("[^/]*");
    if (!last) out += "/";
  });
  return new RegExp("^" + out + "$");
}

function covers(pattern, relative) {
  try {
    return globToRegExp(pattern).test(relative);
  } catch {
    return false;
  }
}

function normalize(root, target) {
  return path.relative(root, path.resolve(root, target)).split(path.sep).join("/");
}

function patchTargets(text) {
  const targets = [];
  for (const line of text.split(/\r?\n/)) {
    const file = /^\*\*\* (?:Add|Update|Delete) File: (.+)$/.exec(line.trim());
    if (file) targets.push(file[1].trim());
    const move = /^\*\*\* Move to: (.+)$/.exec(line.trim());
    if (move) targets.push(move[1].trim());
  }
  return targets;
}

function validatePhase0(phase0) {
  if (!phase0 || typeof phase0 !== "object" || Array.isArray(phase0)) return ["phase0 必须是对象"];
  const errors = [];
  const provider = phase0.provider;
  if (provider !== "jira" && provider !== "local") errors.push("provider 须为 jira 或 local");
  for (const key of ["issue_key", "assignee"]) {
    if (typeof phase0[key] !== "string" || !phase0[key].trim()) errors.push(key + " 不能为空");
  }
  if (phase0.status !== "IN_PROGRESS") errors.push("status 须为 IN_PROGRESS");
  if (typeof phase0.verified_at !== "string" || !VERIFIED_AT.test(phase0.verified_at.trim())) {
    errors.push("verified_at 须为 ISO-8601 日期或时间");
  }
  let verification = phase0.verification;
  if (!Array.isArray(verification) || !verification.length
      || !verification.every((item) => typeof item === "string" && item.trim())) {
    errors.push("verification 须为非空字符串数组");
    verification = [];
  }
  if (provider === "jira") {
    if (typeof phase0.issue_key !== "string" || !ADV_ISSUE.test(phase0.issue_key)) {
      errors.push("issue_key 须为真实 ADV-<正整数>");
    }
    if (typeof phase0.parent_key !== "string" || !ADV_ISSUE.test(phase0.parent_key)) {
      errors.push("parent_key 须为真实 ADV-<正整数>");
    }
    if (phase0.duplicate_check !== "NO_DUPLICATE" && phase0.duplicate_check !== "EXISTING_ISSUE") {
      errors.push("duplicate_check 须为 NO_DUPLICATE 或 EXISTING_ISSUE");
    }
    for (const item of ["who_am_i", "jql"]) {
      if (!verification.includes(item)) errors.push("verification 须包含 " + item);
    }
  } else if (provider === "local") {
    if (typeof phase0.issue_key !== "string" || !LOCAL_ISSUE.test(phase0.issue_key)) {
      errors.push("issue_key 须为 LOCAL-<YYYYMMDD>-<SLUG>");
    }
    if (!verification.includes("jira_unreachable")) errors.push("verification 须包含 jira_unreachable");
    if (typeof phase0.sync_todo !== "string" || !phase0.sync_todo.trim()) {
      errors.push("sync_todo 须写明 Jira 补建计划");
    }
  }
  return errors;
}

function loadPackets(root) {
  const dir = path.join(root, "agents", "tasks");
  if (!existsSync(dir)) return [];
  const packets = [];
  for (const name of readdirSync(dir).sort()) {
    if (!name.endsWith(".json")) continue;
    try {
      const data = JSON.parse(readFileSync(path.join(dir, name), "utf8").replace(/^\uFEFF/, ""));
      if (data && typeof data === "object" && !Array.isArray(data)) packets.push({ name, data });
    } catch {
      // 损坏或不可解析的任务包不能作为放行证据
    }
  }
  return packets;
}

function authorize(root, relative) {
  const covering = loadPackets(root).filter(({ data }) => Array.isArray(data.scope?.write)
    && data.scope.write.some((pattern) => typeof pattern === "string" && covers(pattern, relative)));
  const reasons = [];
  for (const { data } of covering) {
    const problems = [];
    if (!ACTIVE_STATES.has(String(data.status || "READY"))) problems.push("任务包状态须为 READY/RUNNING");
    if (data.phase0 == null) problems.push("缺少 phase0");
    else problems.push(...validatePhase0(data.phase0));
    if (!problems.length) return { ok: true, packet: data.task_id || "(unnamed)" };
    reasons.push((data.task_id || "(unnamed)") + ": " + problems.join("; "));
  }
  return { ok: false, covering: covering.length, reasons };
}

function denyReason(relative, result) {
  const head = "Phase 0 未通过：" + relative + " 属于业务写域，修改前必须先完成 Jira 建单/绑单并流转进行中。";
  if (!result.covering) return head + " 当前 agents/tasks/ 下没有覆盖该路径的 phase0 任务包。" + PHASE0_STEPS;
  return head + " 覆盖该路径的任务包未通过校验：" + result.reasons.join(" | ") + "。" + PHASE0_STEPS;
}

function audit(root, payload) {
  try {
    const dir = path.join(root, ".artifacts", "ai-agents");
    mkdirSync(dir, { recursive: true });
    appendFileSync(path.join(dir, "phase0-guard.jsonl"), JSON.stringify({
      at: new Date().toISOString(), ...payload,
    }) + "\n", "utf8");
  } catch {
    // 审计写入失败不改变放行/拒绝结论
  }
}

function emitDeny(reason) {
  process.stdout.write(JSON.stringify({
    hookSpecificOutput: {
      hookEventName: "PreToolUse",
      permissionDecision: "deny",
      permissionDecisionReason: reason,
    },
  }));
  process.exit(0);
}

if (process.argv.includes("--git")) {
  const root = findRepoRoot(process.cwd());
  const diff = spawnSync("git", ["diff", "--cached", "--name-only", "--diff-filter=ACMR", "-z"],
    { cwd: root, encoding: "utf8" });
  if (diff.error || diff.status !== 0) {
    console.error("phase0-guard: 无法读取暂存文件：" + (diff.error?.message || diff.stderr || "").trim());
    process.exit(1);
  }
  const failures = [];
  for (const relative of diff.stdout.split("\0").map((item) => item.trim()).filter(Boolean)) {
    if (!BUSINESS.test(relative)) continue;
    const result = authorize(root, relative);
    if (!result.ok) failures.push(denyReason(relative, result));
  }
  if (failures.length) {
    audit(root, { mode: "git", decision: "deny", files: failures.length });
    console.error(failures.join("\n\n"));
    process.exit(1);
  }
  process.exit(0);
}

const raw = await readStdin();
let event;
try {
  event = JSON.parse(raw || "{}");
  if (!event || typeof event !== "object" || Array.isArray(event)) throw new Error("invalid event");
} catch {
  emitDeny("Phase 0 守卫无法解析 Hook 事件 JSON，已拒绝写入；请重试或检查 hooks 配置。");
}

const tool = String(event.tool_name || "");
if (!TOOLS.has(tool)) process.exit(0);

const root = findRepoRoot(event.cwd);
const input = event.tool_input ?? {};
const text = typeof input === "string" ? input : String(input.input ?? input.patch ?? input.command ?? "");
const targets = tool === "apply_patch"
  ? patchTargets(text)
  : [String(input.file_path ?? input.path ?? input.notebook_path ?? "")].filter(Boolean);

for (const target of targets) {
  const relative = normalize(root, target);
  if (relative.startsWith("..")) {
    emitDeny("Phase 0 守卫拒绝写入仓库根目录之外的目标：" + target);
  }
  if (!BUSINESS.test(relative)) continue;
  const result = authorize(root, relative);
  if (!result.ok) {
    const reason = denyReason(relative, result);
    audit(root, { mode: "tool", tool, decision: "deny", file: relative, session: event.session_id || null });
    emitDeny(reason);
  }
}

process.exit(0);
