// ADV-157 Phase 0 守卫正负向测试：隔离 fixture，不触碰真实任务包与 Git 暂存区。
import test from "node:test";
import assert from "node:assert/strict";
import { mkdirSync, mkdtempSync, writeFileSync } from "node:fs";
import { spawnSync } from "node:child_process";
import path from "node:path";

const HOOK = path.resolve(".codex/hooks/phase0_guard.mjs");
const FIXTURES = path.resolve(".artifacts/agent-system/phase0-hook-tests");

function newFixture(label) {
  mkdirSync(FIXTURES, { recursive: true });
  const dir = mkdtempSync(path.join(FIXTURES, label + "-"));
  mkdirSync(path.join(dir, ".git"), { recursive: true });
  mkdirSync(path.join(dir, "agents/tasks"), { recursive: true });
  return dir;
}

function writePacket(dir, name, data) {
  writeFileSync(path.join(dir, "agents/tasks", name + ".json"), JSON.stringify(data, null, 2), "utf8");
}

function phase0Jira(overrides = {}) {
  return {
    provider: "jira",
    issue_key: "ADV-157",
    status: "IN_PROGRESS",
    assignee: "beanchan",
    verified_at: "2026-12-03T09:00:00+08:00",
    verification: ["who_am_i", "jql"],
    parent_key: "ADV-74",
    duplicate_check: "NO_DUPLICATE",
    ...overrides,
  };
}

function phase0Local(overrides = {}) {
  return {
    provider: "local",
    issue_key: "LOCAL-20261203-OFFLINE",
    status: "IN_PROGRESS",
    assignee: "beanchan",
    verified_at: "2026-12-03",
    verification: ["jira_unreachable"],
    sync_todo: "Jira 恢复后补建真实 ADV 并回填任务包",
    ...overrides,
  };
}

function packet(overrides = {}) {
  return {
    schema_version: 2,
    task_id: "ADV-157",
    from: "main_orchestrator",
    to: "java_developer",
    scope: { write: ["api/**"] },
    status: "RUNNING",
    phase0: phase0Jira(),
    ...overrides,
  };
}

function applyPatch(dir, patch) {
  const result = spawnSync(process.execPath, [HOOK], {
    cwd: dir,
    encoding: "utf8",
    timeout: 15000,
    windowsHide: true,
    input: JSON.stringify({ cwd: dir, session_id: "phase0-test", tool_name: "apply_patch", tool_input: patch }),
  });
  assert.equal(result.status, 0, result.stderr);
  return result.stdout ? JSON.parse(result.stdout).hookSpecificOutput : null;
}

function runEvent(dir, event) {
  const result = spawnSync(process.execPath, [HOOK], {
    cwd: dir,
    encoding: "utf8",
    timeout: 15000,
    windowsHide: true,
    input: typeof event === "string" ? event : JSON.stringify({ cwd: dir, ...event }),
  });
  assert.equal(result.status, 0, result.stderr);
  return result.stdout ? JSON.parse(result.stdout).hookSpecificOutput : null;
}

function runGitMode(dir) {
  return spawnSync(process.execPath, [HOOK, "--git"], {
    cwd: dir,
    encoding: "utf8",
    timeout: 20000,
    windowsHide: true,
  });
}

const UPDATE_API = "*** Begin Patch\n*** Update File: api/admin-api/src/main/java/Example.java\n@@\n-x\n+y\n*** End Patch";

test("业务写域缺少 phase0 任务包时拒绝 apply_patch", () => {
  const dir = newFixture("missing");
  const verdict = applyPatch(dir, UPDATE_API);
  assert.equal(verdict?.permissionDecision, "deny");
  assert.match(verdict.permissionDecisionReason, /Phase 0 未通过/);
  assert.match(verdict.permissionDecisionReason, /who_am_i/);
});

test("有效 ADV 任务包放行业务写入", () => {
  const dir = newFixture("adv");
  writePacket(dir, "ADV-157", packet());
  assert.equal(applyPatch(dir, UPDATE_API), null);
});

test("LOCAL 兜底任务包带 sync_todo 时放行", () => {
  const dir = newFixture("local");
  writePacket(dir, "LOCAL-20261203-OFFLINE", packet({ task_id: "LOCAL-20261203-OFFLINE", phase0: phase0Local() }));
  assert.equal(applyPatch(dir, UPDATE_API), null);
});

test("LOCAL 兜底缺少 sync_todo 或 jira_unreachable 时拒绝", () => {
  for (const broken of [
    phase0Local({ sync_todo: "" }),
    phase0Local({ verification: ["who_am_i"] }),
    phase0Local({ issue_key: "LOCAL-2026-OFFLINE" }),
  ]) {
    const dir = newFixture("local-bad");
    writePacket(dir, "LOCAL-20261203-OFFLINE", packet({ phase0: broken }));
    assert.equal(applyPatch(dir, UPDATE_API)?.permissionDecision, "deny", JSON.stringify(broken));
  }
});

test("纯文档 / 治理路径不误拦截", () => {
  const dir = newFixture("docs");
  assert.equal(applyPatch(dir, "*** Begin Patch\n*** Update File: docs/standards/README.md\n@@\n-x\n+y\n*** End Patch"), null);
  assert.equal(applyPatch(dir, "*** Begin Patch\n*** Add File: agents/tasks/NEW.json\n+{}\n*** End Patch"), null);
  assert.equal(applyPatch(dir, "*** Begin Patch\n*** Update File: .codex/hooks.json\n@@\n-x\n+y\n*** End Patch"), null);
});

test("伪造单号 / 非进行中 / 空受托人 / 缺验证项 / 非活跃任务包均拒绝", () => {
  const variants = [
    packet({ phase0: phase0Jira({ issue_key: "ADV-abc" }) }),
    packet({ phase0: phase0Jira({ issue_key: "ADV-0" }) }),
    packet({ phase0: phase0Jira({ status: "DONE" }) }),
    packet({ phase0: phase0Jira({ assignee: "   " }) }),
    packet({ phase0: phase0Jira({ verification: ["who_am_i"] }) }),
    packet({ phase0: phase0Jira({ parent_key: "" }) }),
    packet({ phase0: phase0Jira({ duplicate_check: "SKIPPED" }) }),
    packet({ phase0: phase0Jira({ verified_at: "昨天" }) }),
    packet({ phase0: null }),
    packet({ status: "PASS" }),
  ];
  for (const broken of variants) {
    const dir = newFixture("bad");
    writePacket(dir, "ADV-157", broken);
    assert.equal(applyPatch(dir, UPDATE_API)?.permissionDecision, "deny", JSON.stringify(broken.phase0));
  }
});

test("任务包存在但未覆盖目标路径时拒绝", () => {
  const dir = newFixture("uncovered");
  writePacket(dir, "ADV-157", packet({ scope: { write: ["api/kb-service/**"] } }));
  const verdict = applyPatch(dir, UPDATE_API);
  assert.equal(verdict?.permissionDecision, "deny");
  assert.match(verdict.permissionDecisionReason, /没有覆盖该路径/);
});

test("Edit / Write 的 file_path 与跨仓库路径同样受控", () => {
  const dir = newFixture("tools");
  const denied = runEvent(dir, { tool_name: "Edit", tool_input: { file_path: "web/apps/kb/src/App.vue" } });
  assert.equal(denied?.permissionDecision, "deny");
  const writeDenied = runEvent(dir, { tool_name: "Write", tool_input: { path: "ops/docker-compose.yml" } });
  assert.equal(writeDenied?.permissionDecision, "deny");
  assert.equal(runEvent(dir, { tool_name: "Write", tool_input: { path: "docs/notes/plan.md" } }), null);
  assert.equal(runEvent(dir, { tool_name: "Edit", tool_input: { file_path: "../outside/api/Evil.java" } })?.permissionDecision, "deny");
});

test("无效 Hook 事件 JSON 失败关闭", () => {
  const dir = newFixture("malformed");
  for (const raw of ["{invalid", "null", "[]"]) {
    assert.equal(runEvent(dir, raw)?.permissionDecision, "deny", raw);
  }
});

test("--git 模式按暂存文件拦截或放行", () => {
  const blocked = newFixture("git-blocked");
  assert.equal(spawnSync("git", ["init", "-q"], { cwd: blocked }).status, 0);
  mkdirSync(path.join(blocked, "api"), { recursive: true });
  writeFileSync(path.join(blocked, "api", "Sample.java"), "class Sample {}\n", "utf8");
  assert.equal(spawnSync("git", ["add", "--", "api/Sample.java"], { cwd: blocked }).status, 0);
  const denied = runGitMode(blocked);
  assert.equal(denied.status, 1);
  assert.match(denied.stderr, /Phase 0 未通过/);

  const allowed = newFixture("git-allowed");
  assert.equal(spawnSync("git", ["init", "-q"], { cwd: allowed }).status, 0);
  writePacket(allowed, "ADV-157", packet());
  mkdirSync(path.join(allowed, "api"), { recursive: true });
  writeFileSync(path.join(allowed, "api", "Sample.java"), "class Sample {}\n", "utf8");
  assert.equal(spawnSync("git", ["add", "--", "api/Sample.java"], { cwd: allowed }).status, 0);
  assert.equal(runGitMode(allowed).status, 0);

  const docsOnly = newFixture("git-docs");
  assert.equal(spawnSync("git", ["init", "-q"], { cwd: docsOnly }).status, 0);
  mkdirSync(path.join(docsOnly, "docs"), { recursive: true });
  writeFileSync(path.join(docsOnly, "docs", "note.md"), "# note\n", "utf8");
  assert.equal(spawnSync("git", ["add", "--", "docs/note.md"], { cwd: docsOnly }).status, 0);
  assert.equal(runGitMode(docsOnly).status, 0);
});
