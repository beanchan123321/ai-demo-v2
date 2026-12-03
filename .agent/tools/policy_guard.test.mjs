// ADV-161：policy_guard.mjs 兼容入口测试——确认它把层级校验委托给 phase0_guard.mjs，
// 既不重复实现策略，也不恢复 Bean 2026-11-22 已移除的广泛拦截。
import test from "node:test";
import assert from "node:assert/strict";
import { mkdirSync, mkdtempSync, writeFileSync } from "node:fs";
import { spawnSync } from "node:child_process";
import path from "node:path";

const HOOK = path.resolve(".codex/hooks/policy_guard.mjs");
const GUARD = path.resolve(".codex/hooks/phase0_guard.mjs");
const FIXTURES = path.resolve(".artifacts/agent-system/policy-guard-tests");
const ACTIVE = "agents/tasks/.active-task.json";
const UPDATE_API = "*** Begin Patch\n*** Update File: api/admin-api/src/main/java/Example.java\n@@\n-x\n+y\n*** End Patch";

function newFixture(label) {
  mkdirSync(FIXTURES, { recursive: true });
  const dir = mkdtempSync(path.join(FIXTURES, label + "-"));
  mkdirSync(path.join(dir, ".git"), { recursive: true });
  mkdirSync(path.join(dir, "agents/tasks"), { recursive: true });
  return dir;
}

function writeJson(dir, relative, data) {
  writeFileSync(path.join(dir, relative), JSON.stringify(data, null, 2), "utf8");
}

function phase0(overrides = {}) {
  return {
    provider: "jira",
    epic_key: "ADV-74",
    story_key: "ADV-160",
    task_key: "ADV-161",
    status: "IN_PROGRESS",
    assignee: "beanchan",
    verified_at: "2026-12-03",
    verification: ["who_am_i", "jql"],
    duplicate_check: "NO_DUPLICATE",
    ...overrides,
  };
}

function seed(dir, data, active) {
  writeJson(dir, "agents/tasks/ADV-161.json", data);
  writeJson(dir, ACTIVE, active ?? {
    epic_key: data.phase0.epic_key,
    story_key: data.phase0.story_key ?? null,
    task_key: data.phase0.task_key,
    status: "In Progress",
  });
}

function packet(overrides = {}) {
  return {
    schema_version: 2,
    task_id: "ADV-161",
    from: "main_orchestrator",
    to: "java_developer",
    scope: { write: ["api/**"] },
    status: "RUNNING",
    phase0: phase0(),
    ...overrides,
  };
}

function applyPatch(dir) {
  const result = spawnSync(process.execPath, [HOOK], {
    cwd: dir,
    encoding: "utf8",
    timeout: 20000,
    windowsHide: true,
    input: JSON.stringify({ cwd: dir, tool_name: "apply_patch", tool_input: UPDATE_API }),
  });
  assert.equal(result.status, 0, result.stderr);
  return result.stdout ? JSON.parse(result.stdout).hookSpecificOutput : null;
}

test("兼容入口与主守卫同源（委托而非复制策略）", () => {
  const body = spawnSync(process.execPath, ["-e",
    "process.stdout.write(require('node:fs').readFileSync(process.argv[1],'utf8'))", HOOK],
  { encoding: "utf8" }).stdout;
  assert.match(body, /phase0_guard\.mjs/);
  assert.doesNotMatch(body, /git_authorization\.mjs/);
  assert.doesNotMatch(body, /WRITE_ALLOW/);
  assert.ok(spawnSync(process.execPath, ["--check", GUARD], { encoding: "utf8" }).status === 0);
});

test("孤立 Story（task_key 等于 story_key）经兼容入口仍拒绝", () => {
  const dir = newFixture("isolated");
  seed(dir, packet({ phase0: phase0({ task_key: "ADV-160" }) }));
  const verdict = applyPatch(dir);
  assert.equal(verdict?.permissionDecision, "deny");
  assert.match(verdict.permissionDecisionReason, /task_key 不能等于 story_key/);
});

test("缺 epic_key 的旧式任务包经兼容入口拒绝", () => {
  const dir = newFixture("no-epic");
  const legacy = {
    provider: "jira",
    issue_key: "ADV-161",
    status: "IN_PROGRESS",
    assignee: "beanchan",
    verified_at: "2026-12-03",
    verification: ["who_am_i", "jql"],
    duplicate_check: "NO_DUPLICATE",
  };
  writeJson(dir, "agents/tasks/ADV-161.json", packet({ phase0: legacy }));
  writeJson(dir, ACTIVE, { epic_key: "ADV-74", story_key: null, task_key: "ADV-161", status: "In Progress" });
  const verdict = applyPatch(dir);
  assert.equal(verdict?.permissionDecision, "deny");
  assert.match(verdict.permissionDecisionReason, /epic_key/);
});

test("Epic + Story + 执行 Task 三级合法时放行", () => {
  const dir = newFixture("valid");
  seed(dir, packet());
  assert.equal(applyPatch(dir), null);
});

test("纯技术 Epic + Task（story_key 为空）时放行", () => {
  const dir = newFixture("technical");
  seed(dir, packet({ phase0: phase0({ story_key: null }) }));
  assert.equal(applyPatch(dir), null);
});

test("--git 模式透传失败码与拒绝原因", () => {
  const dir = newFixture("git");
  assert.equal(spawnSync("git", ["init", "-q"], { cwd: dir }).status, 0);
  mkdirSync(path.join(dir, "api"), { recursive: true });
  writeFileSync(path.join(dir, "api", "Sample.java"), "class Sample {}\n", "utf8");
  assert.equal(spawnSync("git", ["add", "--", "api/Sample.java"], { cwd: dir }).status, 0);
  const denied = spawnSync(process.execPath, [HOOK, "--git"], { cwd: dir, encoding: "utf8", timeout: 20000 });
  assert.equal(denied.status, 1);
  assert.match(denied.stderr, /Phase 0 未通过/);

  seed(dir, packet());
  const allowed = spawnSync(process.execPath, [HOOK, "--git"], { cwd: dir, encoding: "utf8", timeout: 20000 });
  assert.equal(allowed.status, 0, allowed.stderr);
});
