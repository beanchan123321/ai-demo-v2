// ADV-157/ADV-161 Phase 0 守卫正负向测试：隔离 fixture，不触碰真实任务包与 Git 暂存区。
import test from "node:test";
import assert from "node:assert/strict";
import { mkdirSync, mkdtempSync, writeFileSync } from "node:fs";
import { spawnSync } from "node:child_process";
import path from "node:path";

const HOOK = path.resolve(".codex/hooks/phase0_guard.mjs");
const FIXTURES = path.resolve(".artifacts/agent-system/phase0-hook-tests");
const ACTIVE = "agents/tasks/.active-task.json";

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

function writeActive(dir, data) {
  writeFileSync(path.join(dir, ACTIVE), JSON.stringify(data, null, 2), "utf8");
}

function phase0Jira(overrides = {}) {
  return {
    provider: "jira",
    epic_key: "ADV-74",
    story_key: "ADV-160",
    task_key: "ADV-161",
    status: "IN_PROGRESS",
    assignee: "beanchan",
    verified_at: "2026-12-03T09:00:00+08:00",
    verification: ["who_am_i", "jql"],
    duplicate_check: "NO_DUPLICATE",
    ...overrides,
  };
}

function phase0Local(overrides = {}) {
  return {
    provider: "local",
    epic_key: "LOCAL-20261203-OFFLINE",
    story_key: null,
    task_key: "LOCAL-20261203-OFFLINE-TASK",
    status: "IN_PROGRESS",
    assignee: "beanchan",
    verified_at: "2026-12-03",
    verification: ["jira_unreachable"],
    sync_todo: "Jira 恢复后补建真实 ADV 并回填任务包",
    ...overrides,
  };
}

function activeFor(phase0, overrides = {}) {
  return {
    epic_key: phase0.epic_key,
    story_key: phase0.story_key ?? null,
    task_key: phase0.task_key,
    status: "In Progress",
    ...overrides,
  };
}

function packet(overrides = {}) {
  return {
    schema_version: 2,
    task_id: "ADV-161",
    from: "main_orchestrator",
    to: "java_developer",
    scope: { write: ["api/**"] },
    status: "RUNNING",
    phase0: phase0Jira(),
    ...overrides,
  };
}

// 写入任务包，并默认把 active 指针指向同一层级；用 active 参数覆盖异常场景。
function authorize(dir, data, active) {
  writePacket(dir, data.task_id || "ADV-161", data);
  if (active !== undefined) writeActive(dir, active);
  else writeActive(dir, activeFor(data.phase0));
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

test("Epic + Story + 执行 Task 三级合法且 active 一致时放行", () => {
  const dir = newFixture("adv");
  authorize(dir, packet());
  assert.equal(applyPatch(dir, UPDATE_API), null);
});

test("纯技术单写域任务（Epic + Task，无 Story）放行", () => {
  const dir = newFixture("technical");
  authorize(dir, packet({ phase0: phase0Jira({ story_key: null, task_key: "ADV-161" }) }));
  assert.equal(applyPatch(dir, UPDATE_API), null);
});

test("LOCAL 兜底层级带 sync_todo 时放行", () => {
  const dir = newFixture("local");
  const phase0 = phase0Local();
  authorize(dir, packet({ task_id: "LOCAL-20261203-OFFLINE-TASK", phase0 }));
  assert.equal(applyPatch(dir, UPDATE_API), null);
});

test("LOCAL 兜底缺少 sync_todo / jira_unreachable / 合法层级时拒绝", () => {
  for (const broken of [
    phase0Local({ sync_todo: "" }),
    phase0Local({ verification: ["who_am_i"] }),
    phase0Local({ epic_key: "LOCAL-2026-OFFLINE" }),
    phase0Local({ task_key: "LOCAL-2026-OFFLINE" }),
  ]) {
    const dir = newFixture("local-bad");
    authorize(dir, packet({ phase0: broken }));
    assert.equal(applyPatch(dir, UPDATE_API)?.permissionDecision, "deny", JSON.stringify(broken));
  }
});

test("仅填旧 issue_key 或缺少 epic_key/task_key 时拒绝", () => {
  const legacyOnly = {
    provider: "jira",
    issue_key: "ADV-161",
    status: "IN_PROGRESS",
    assignee: "beanchan",
    verified_at: "2026-12-03",
    verification: ["who_am_i", "jql"],
    duplicate_check: "NO_DUPLICATE",
  };
  for (const broken of [
    legacyOnly,
    phase0Jira({ epic_key: undefined }),
    phase0Jira({ task_key: undefined }),
    phase0Jira({ issue_key: "ADV-160" }),
  ]) {
    const dir = newFixture("no-hierarchy");
    writePacket(dir, "ADV-161", packet({ phase0: broken }));
    writeActive(dir, { epic_key: "ADV-74", story_key: "ADV-160", task_key: "ADV-161", status: "In Progress" });
    const verdict = applyPatch(dir, UPDATE_API);
    assert.equal(verdict?.permissionDecision, "deny", JSON.stringify(broken));
    assert.match(verdict.permissionDecisionReason, /epic_key/);
  }
});

test("孤立 Story（task_key 等于 story_key 或 epic_key）时拒绝", () => {
  for (const broken of [
    phase0Jira({ task_key: "ADV-160" }),
    phase0Jira({ task_key: "ADV-74" }),
    phase0Jira({ story_key: "ADV-74" }),
  ]) {
    const dir = newFixture("isolated-story");
    writePacket(dir, "ADV-161", packet({ phase0: broken }));
    writeActive(dir, { epic_key: broken.epic_key, story_key: broken.story_key ?? null, task_key: broken.task_key, status: "In Progress" });
    const verdict = applyPatch(dir, UPDATE_API);
    assert.equal(verdict?.permissionDecision, "deny", JSON.stringify(broken));
    assert.match(verdict.permissionDecisionReason, /未拆分创建执行 task_key|task_key 不能等于/);
  }
});

test("active 指针缺失、状态错误或层级不一致时拒绝", () => {
  const phase0 = phase0Jira();
  const variants = [
    undefined,
    { ...activeFor(phase0), status: "Done" },
    { ...activeFor(phase0), task_key: "ADV-162" },
    { ...activeFor(phase0), epic_key: "ADV-75" },
    { ...activeFor(phase0), story_key: "ADV-162" },
    { ...activeFor(phase0), task_key: phase0.story_key },
  ];
  for (const active of variants) {
    const dir = newFixture("active");
    writePacket(dir, "ADV-161", packet());
    if (active !== undefined) writeActive(dir, active);
    assert.equal(applyPatch(dir, UPDATE_API)?.permissionDecision, "deny", JSON.stringify(active));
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
    packet({ phase0: phase0Jira({ task_key: "ADV-abc" }) }),
    packet({ phase0: phase0Jira({ epic_key: "ADV-0" }) }),
    packet({ phase0: phase0Jira({ status: "DONE" }) }),
    packet({ phase0: phase0Jira({ assignee: "   " }) }),
    packet({ phase0: phase0Jira({ verification: ["who_am_i"] }) }),
    packet({ phase0: phase0Jira({ duplicate_check: "SKIPPED" }) }),
    packet({ phase0: phase0Jira({ verified_at: "昨天" }) }),
    packet({ phase0: null }),
    packet({ status: "PASS" }),
  ];
  for (const broken of variants) {
    const dir = newFixture("bad");
    authorize(dir, broken, { epic_key: "ADV-74", story_key: "ADV-160", task_key: "ADV-161", status: "In Progress" });
    assert.equal(applyPatch(dir, UPDATE_API)?.permissionDecision, "deny", JSON.stringify(broken.phase0));
  }
});

test("任务包存在但未覆盖目标路径时拒绝", () => {
  const dir = newFixture("uncovered");
  authorize(dir, packet({ scope: { write: ["api/kb-service/**"] } }));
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
  authorize(allowed, packet());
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
