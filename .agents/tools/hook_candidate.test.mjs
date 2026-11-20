// Exercise the full proposed Hook in an isolated fixture; never install it in the repository.
import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, mkdirSync, writeFileSync, copyFileSync, readFileSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import path from 'node:path';

test('candidate Hook protocol preserves guards and rejects unauthorized Git', () => {
  const fixtureBase = path.resolve('.artifacts/agent-system/hook-tests');
  mkdirSync(fixtureBase, { recursive: true });
  const fixture = mkdtempSync(path.join(fixtureBase, 'run-'));
  mkdirSync(path.join(fixture, '.codex/hooks'), { recursive: true });
  mkdirSync(path.join(fixture, '.agents/tools'), { recursive: true });
  const candidate = path.join(fixture, '.codex/hooks/policy_guard.mjs');
  copyFileSync('docs/agents/hook-update/policy_guard.mjs', candidate);
  copyFileSync('.agents/tools/git_authorization.mjs', path.join(fixture, '.agents/tools/git_authorization.mjs'));
  function run(tool_name, tool_input, malformed) {
    const result = spawnSync(process.execPath, [candidate], {
      cwd: fixture, encoding: 'utf8', timeout: 5000, windowsHide: true,
      input: malformed ?? JSON.stringify({ cwd: fixture, session_id: 'hook-test', tool_name, tool_input }),
    });
    assert.equal(result.status, 0, result.stderr);
    return result.stdout ? JSON.parse(result.stdout).hookSpecificOutput : null;
  }
  assert.equal(run('Bash', { command: 'git status --short' }), null);
  assert.equal(run('Bash', { command: 'rg -n "git add" agents' }), null);
  for (const command of ['git add -- agents/CONTRACT.md', 'git commit -m "Agent design"', 'git push origin main', 'git merge feature', 'docker push example/image', 'Remove-Item -LiteralPath source -Recurse'])
    assert.equal(run('Bash', { command }).permissionDecision, 'deny', command);
  const synthetic = 's' + 'k-' + 'x'.repeat(20);
  assert.equal(run('Bash', { command: 'echo ' + synthetic }).permissionDecision, 'deny');
  assert.equal(run('apply_patch', { patch: '*** Update File: docs/check.md\n+ok' }), null);
  assert.equal(run('apply_patch', { patch: '*** Delete File: docs/check.md' }).permissionDecision, 'deny');
  assert.equal(run('apply_patch', { patch: '*** Update File: .codex/hooks/policy_guard.mjs' }).permissionDecision, 'deny');
  assert.equal(run('mcp__github__merge_pull_request', {}).permissionDecision, 'deny');
  for (const malformed of ['{invalid', 'null', '[]']) assert.equal(run('', {}, malformed).permissionDecision, 'deny');
  const audit = readFileSync(path.join(fixture, '.artifacts/ai-agents/audit.jsonl'), 'utf8').trim().split('\n').map(JSON.parse);
  assert.ok(audit.some((entry) => entry.decision === 'deny'));
  assert.ok(audit.every((entry) => !Object.hasOwn(entry, 'command')));
  writeFileSync(path.join(fixture, 'result.json'), JSON.stringify({ status: 'PASS', cases: 16, productionHookModified: false }, null, 2));
});
