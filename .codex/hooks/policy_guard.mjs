#!/usr/bin/env node
// ai-demo-v2 统一安全策略守卫（PreToolUse）
// 契约：stdin 读取 Codex hook 事件 JSON；拒绝时输出 permissionDecision=deny 并 exit 0。
// 覆盖：Bash(exec_command) / apply_patch / MCP 工具。
// 边界：这是护栏不是全边界；角色级文件域仍由 Agent 指令 + 审查 + 审计共同约束（见 .agents/ENFORCEMENT.md）。

import { appendFileSync, mkdirSync, existsSync } from "node:fs";
import path from "node:path";
import { assessGitCommand } from "../../.agents/tools/git_authorization.mjs";

const REPO_HINT = ".codex";

function findRepoRoot(start) {
  let dir = path.resolve(start || process.cwd());
  for (let i = 0; i < 12; i += 1) {
    if (existsSync(path.join(dir, ".git")) || existsSync(path.join(dir, REPO_HINT))) return dir;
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

const GH_WRITE = /\bgh\s+(?:pr\s+(?:merge|create|close|edit)|release\s+(?:create|delete|edit)|api\s+(?:-X|--method)\s+(?:POST|PUT|PATCH|DELETE)|workflow\s+(?:run|enable|disable))/i;
const DEPLOY = /\b(docker\s+push|docker\s+login|npm\s+publish|pnpm\s+publish|yarn\s+npm\s+publish|mvn\s+deploy|gradle\s+publish|helm\s+(?:upgrade|install|uninstall|rollback)|kubectl\s+(?:apply|delete|rollout|scale|patch|edit|cordon|drain)|kustomize\s+build\s.*\|\s*kubectl|terraform\s+(?:apply|destroy)|gcloud\s+(?:deploy|run\s+deploy)|aws\s+(?:s3\s+rm|ecr|cloudformation)|scp\s|rsync\s+.*:)/i;
const DESTRUCTIVE = /\b(rm\s+-[rRf]+|rmdir\s+\/s|Remove-Item\s+.*-Recurse|rd\s+\/s|del\s+\/[sfq]|shutdown|Stop-Computer|Restart-Computer|Format-Volume|Clear-Disk|mkfs\.|dd\s+if=)/i;
const SECRETS = [
  { name: "OpenAI/通用 sk- 密钥", re: /sk-[A-Za-z0-9_-]{16,}/ },
  { name: "AWS Access Key", re: /AKIA[0-9A-Z]{16}/ },
  { name: "GitHub Token", re: /(ghp_|gho_|ghu_|ghs_|github_pat_)[A-Za-z0-9_]{10,}/ },
  { name: "Slack Token", re: /xox[baprs]-[A-Za-z0-9-]{10,}/ },
  { name: "私钥块", re: /-----BEGIN\s+(?:RSA|OPENSSH|EC|DSA|PGP)\s+PRIVATE KEY-----/ },
  { name: "硬编码口令", re: /(?:password|passwd|pwd|secret|token)\s*[=:]\s*["'][^"']{6,}["']/i }
];

// 允许写入的仓库路径（相对仓库根）；其余一律拒绝。
const WRITE_ALLOW = [
  // 2026-11-21 ADV-13 微服务化：v1 对齐迁移后的多模块写域（common + api 三服务 + gateway 一网关）
  "common/", "api/", "gateway/",
  // 2026-11-21 ADV-25：跨 AI 工具共享项目经验 memory 体系
  "memory/",
  "src/", "THEORY.MD",".gitignore",
".codex/agents/","frontend/", "docs/", "agents/", ".agents/", "skills/", "references/",
  "quality/", "ops/", "scripts/", ".github/", "security/",
  "AGENTS.md", "README.md", "pom.xml", "package.json", ".stylelintrc.json",
  "eslint.config.js", "sonar-project.properties", ".gitleaks.toml", ".semgrep.yml"
];
// 即使命中白名单也必须人工改的高危文件（策略自保护）。
const HUMAN_ONLY = [".codex/hooks/", ".codex/hooks.json", ".env", ".env."];

const MCP_DENY = [
  "merge_pull_request", "push_files", "create_or_update_file", "create_pull_request",
  "create_release", "delete_repository", "update_branch_protection", "workflow_dispatch",
  "delete-page", "delete-block", "createDeployment", "deleteJiraIssue"
];

function normalizeRel(root, target) {
  const abs = path.resolve(root, target);
  const rel = path.relative(root, abs).split(path.sep).join("/");
  return rel;
}

function writeAllowed(rel) {
  if (rel.startsWith("..")) return false;
  if (HUMAN_ONLY.some((p) => rel === p || rel.startsWith(p))) return false;
  if (rel.startsWith(".codex/hooks")) return false;
  return WRITE_ALLOW.some((p) => (p.endsWith("/") ? rel.startsWith(p) : rel === p));
}

function verdictForBash(command, root, event) {
  const hit = SECRETS.find((s) => s.re.test(command));
  if (hit) return { deny: true, reason: `命令中包含疑似${hit.name}，禁止把凭据带入会话或写进文件。` };
  if (GH_WRITE.test(command)) return { deny: true, reason: "GitHub 写操作需另行明确授权；本地提交批准不包含远端写入。" };
  if (DEPLOY.test(command)) return { deny: true, reason: "发布类命令（镜像推送/部署/云资源变更）被禁止；生产发布必须由人工走发布流程。" };
  if (DESTRUCTIVE.test(command)) return { deny: true, reason: "破坏性删除/格式化/关机命令被禁止；如需清理产物请只删除 .artifacts/ 下明确文件。" };
  return assessGitCommand(command, { root, cwd: event.cwd, session: event.session_id || process.env.CODEX_THREAD_ID });
}

function verdictForPatch(patchText, root) {
  const lines = patchText.split(/\r?\n/);
  const targets = [];
  const deletions = [];
  for (const line of lines) {
    const m = /^\*\*\* (Add|Update|Delete) File: (.+)$/.exec(line.trim());
    if (m) {
      targets.push(m[2].trim());
      if (m[1] === "Delete") deletions.push(m[2].trim());
    }
    const mv = /^\*\*\* Move to: (.+)$/.exec(line.trim());
    if (mv) targets.push(mv[1].trim());
  }
  const hit = SECRETS.find((s) => s.re.test(patchText));
  if (hit) return { deny: true, reason: `补丁中包含疑似${hit.name}，禁止提交密钥、密码与 Token。` };
  if (deletions.length) return { deny: true, reason: `禁止自动删除文件（${deletions.join(", ")}）；删除需人工确认并在 PR 中说明原因。` };
  if (!targets.length) return { deny: false };
  const outside = targets.filter((t) => !writeAllowed(normalizeRel(root, t)));
  if (outside.length) return { deny: true, reason: `越界写入：${outside.join(", ")} 不在允许的仓库路径白名单内（规则见 Notion 7.4 强制实施与安全边界）。` };
  return { deny: false };
}

function verdictForMcp(toolName) {
  const lower = toolName.toLowerCase();
  const hit = MCP_DENY.find((d) => lower.includes(d.toLowerCase()));
  if (hit) return { deny: true, reason: `MCP 工具 ${toolName} 命中禁止清单（${hit}）；对外写操作由人工执行。` };
  return { deny: false };
}

function audit(root, event, verdict) {
  try {
    const dir = path.join(root, ".artifacts", "ai-agents");
    mkdirSync(dir, { recursive: true });
    appendFileSync(
      path.join(dir, "audit.jsonl"),
      `${JSON.stringify({ at: new Date().toISOString(), tool: event.tool_name, decision: verdict.deny ? "deny" : "allow", reason: verdict.reason || null, authorization_id: verdict.authorization_id || null, git_operations: verdict.git_operations || [], session: event.session_id || process.env.CODEX_THREAD_ID, cwd: event.cwd })}\n`,
      "utf8"
    );
  } catch {
    // 审计失败不阻断，但会体现在 .agents/ENFORCEMENT.md 的已知边界中
  }
}

const raw = await readStdin();
let event;
try {
  event = JSON.parse(raw || "{}");
  if (!event || typeof event !== "object" || Array.isArray(event)) throw new Error("Invalid hook event");
} catch {
  process.stdout.write(JSON.stringify({hookSpecificOutput: {hookEventName: "PreToolUse", permissionDecision: "deny", permissionDecisionReason: "Hook事件JSON无效，无法校验授权。"}}));
  process.exit(0);
}

const root = findRepoRoot(event.cwd);
const tool = String(event.tool_name || "");
const input = event.tool_input || {};
let verdict = { deny: false };

if (tool === "Bash") {
  const command = typeof input === "string" ? input : String(input.command || "");
  verdict = verdictForBash(command, root, event);
} else if (tool === "apply_patch" || tool === "Edit" || tool === "Write") {
  const patchText = typeof input === "string" ? input : String(input.command || input.patch || "");
  verdict = verdictForPatch(patchText, root);
} else if (tool.startsWith("mcp__")) {
  verdict = verdictForMcp(tool);
}

audit(root, { ...event, tool_name: tool }, verdict);

if (verdict.deny) {
  process.stdout.write(JSON.stringify({
    hookSpecificOutput: {
      hookEventName: "PreToolUse",
      permissionDecision: "deny",
      permissionDecisionReason: verdict.reason
    }
  }));
}

process.exit(0);

