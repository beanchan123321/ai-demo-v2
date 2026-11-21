#!/usr/bin/env node
// 记录策略变更的用户授权（ADV-25-P1 变更流程）：真实原话 + 范围 + 候选哈希 + 有效期。
// 用法：node .agents/tools/record_policy_authorization.mjs --quote "原话1" --quote "原话2" [--expires 2026-11-22T00:00:00]
// scope 固定 hook-write；target 固定 .codex/hooks/policy_guard.mjs；candidate_sha256 取自 ADV-25 候选包。
import { writeFileSync, mkdirSync, existsSync, readFileSync } from "node:fs";
import { createHash } from "node:crypto";
import path from "node:path";

const args = process.argv.slice(2);
const quotes = [];
let expires = null;
for (let i = 0; i < args.length; i += 1) {
  if (args[i] === "--quote" && args[i + 1]) { quotes.push(args[i + 1]); i += 1; }
  if (args[i] === "--expires" && args[i + 1]) { expires = args[i + 1]; i += 1; }
}
if (!quotes.some((q) => q.trim())) {
  console.error("缺少 --quote 用户原话；拒绝记录空授权。");
  process.exit(2);
}
const root = process.cwd();
const candidate = path.join(root, "docs/agents/adv-25/hook-update-v3/policy_guard.mjs");
const candidateSha = createHash("sha256").update(readFileSync(candidate)).digest("hex");
const record = {
  status: "APPROVED",
  approved_by: "Bean",
  source_quotes: quotes,
  scope: ["hook-write"],
  target: ".codex/hooks/policy_guard.mjs",
  candidate_sha256: candidateSha,
  expires_at: expires,
  recorded_at: new Date().toISOString()
};
const dir = path.join(root, ".artifacts/agent-system");
mkdirSync(dir, { recursive: true });
const out = path.join(dir, "policy-authorization.json");
writeFileSync(out, JSON.stringify(record, null, 2) + "\n", "utf8");
console.log("授权记录已写入 " + out + "（candidate_sha256=" + candidateSha.slice(0, 12) + "…）");
