#!/usr/bin/env node
// ai-demo-v2 Phase 0 门禁兼容入口（ADV-157 / ADV-161 / SPEC-TASK-MANAGEMENT-14 / 15）
// 契约：stdin 读取 Codex PreToolUse 事件 JSON；拒绝时输出 permissionDecision=deny 并 exit 0；
//       `--git` 模式供 pre-commit 调用，按暂存文件校验，失败 exit 1。
// 实现：本文件不再维护第二套策略。2026-11-22 Bean 已移除 policy_guard 的 Git 授权白名单、
//       写路径白名单与删除禁令等广泛拦截，.codex/hooks.json 仅注册 phase0_guard.mjs；
//       这里保留为兼容入口，把 apply_patch/Edit/Write 与 --git 全部委托给 phase0_guard.mjs，
//       确保「Epic → Story → 执行 Task」层级拦截只有一处事实源。
// 边界：本文件不恢复已移除的广泛拦截；安全红线仍按 AGENTS.md 与 .agent/rules/ 由 Agent 自律执行。

import { spawnSync } from "node:child_process";
import { existsSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const GUARD = path.join(path.dirname(fileURLToPath(import.meta.url)), "phase0_guard.mjs");
const gitMode = process.argv.includes("--git");

function deny(reason) {
  process.stdout.write(JSON.stringify({
    hookSpecificOutput: {
      hookEventName: "PreToolUse",
      permissionDecision: "deny",
      permissionDecisionReason: reason,
    },
  }));
  process.exit(0);
}

function fail(reason) {
  if (gitMode) {
    console.error(reason);
    process.exit(1);
  }
  deny(reason);
}

if (!existsSync(GUARD)) {
  // 失败关闭：守卫缺失时不得放行任何业务写入或提交。
  fail("Phase 0 守卫缺失（.codex/hooks/phase0_guard.mjs），无法校验 Epic → Story → 执行 Task 层级，已拒绝。");
}

const result = spawnSync(process.execPath, gitMode ? [GUARD, "--git"] : [GUARD], {
  stdio: "inherit",
  windowsHide: true,
});

if (result.error) {
  fail("Phase 0 守卫调用失败：" + result.error.message);
}

process.exit(result.status ?? 1);
