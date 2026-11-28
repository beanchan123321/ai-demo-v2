import test from 'node:test';
import assert from 'node:assert/strict';
import path from 'node:path';
import { readFileSync } from 'node:fs';
import { assessGitCommand, AUTHORIZATION_FILE } from './git_authorization.mjs';

const root = path.resolve('.');
const now = Date.parse('2026-11-20T14:00:00Z');
const file = 'agents/CONTRACT.md';
const fresh = () => ({
  schema_version: 1, id: 'test-local-commit', status: 'APPROVED', approved_by: 'Bean',
  source_quotes: ['git提交也你来完成'],
  repository: root, operations: ['add', 'commit'],
  expires_at: '2026-11-20T14:59:00Z',
  files: [file],
});

function assess(command, { approval = fresh(), readError = false, context = {} } = {}) {
  return assessGitCommand(command, { root, cwd: root, ...context }, {
    now,
    read(filename) {
      if (filename === path.join(root, AUTHORIZATION_FILE)) {
        if (readError) throw new Error('missing approval');
        return JSON.stringify(approval);
      }
      throw new Error('unexpected file read');
    },
  });
}

test('current approval permits exact add and commit', () => {
  for (const command of ['git add -- agents/CONTRACT.md', 'git commit -m "Refactor Agent execution contract" -- agents/CONTRACT.md']) {
    const verdict = assess(command);
    assert.equal(verdict.deny, false);
    assert.equal(verdict.authorization_id, 'test-local-commit');
  }
});

test('read-only Git and prose containing a command need no write authorization', () => {
  assert.equal(assess('git status --short', { readError: true }).deny, false);
  assert.equal(assess('rg -n "git add" agents', { readError: true }).deny, false);
});

test('missing or malformed authorization is denied', () => {
  assert.equal(assess('git add -- agents/CONTRACT.md', { readError: true }).deny, true);
  for (const approval of [null, [], {}, { ...fresh(), files: null }]) {
    assert.doesNotThrow(() => assess('git add -- agents/CONTRACT.md', { approval }));
    assert.equal(assess('git add -- agents/CONTRACT.md', { approval }).deny, true);
  }
});

for (const [name, change] of [
  ['different repository', { repository: path.resolve('../other-project') }],
  ['expired approval', { expires_at: '2026-11-20T13:59:01Z' }],
  ['unapproved status', { status: 'REVIEW' }],
  ['missing user quote', { source_quotes: [] }],
  ['unapproved operation', { operations: ['add'] }],
  ['wrong user', { approved_by: 'someone-else' }],
  ['path traversal', { files: ['../other'] }],
]) {
  test(name + ' is denied', () => assert.equal(assess('git commit -m "Agent design" -- agents/CONTRACT.md', { approval: { ...fresh(), ...change } }).deny, true));
}

test('session check applies only when the approval records a session', () => {
  const withSession = { ...fresh(), session_id: 'session-a' };
  assert.equal(assess('git commit -m "Agent design" -- agents/CONTRACT.md', { approval: withSession, context: { session: 'session-b' } }).deny, true);
  assert.equal(assess('git commit -m "Agent design" -- agents/CONTRACT.md', { approval: withSession, context: { session: 'session-a' } }).deny, false);
  assert.equal(assess('git commit -m "Agent design" -- agents/CONTRACT.md', { approval: fresh(), context: { session: 'any-session' } }).deny, false);
});

test('commit without explicit paths or with unrelated paths is denied', () => {
  assert.equal(assess('git commit -m "Agent design"').deny, true);
  assert.equal(assess('git commit -m "Agent design" -- agents/CONTRACT.md other.txt').deny, true);
  assert.equal(assess('git add -- src/main/App.java').deny, true);
});

test('broad add, destructive, remote and alternate commit modes remain denied', () => {
  for (const command of [
    'git add .', 'git add -A', 'git add -- agents/', 'git add -- agents/*.md',
    'git commit -am "design"', 'git commit --amend -m "design"', 'git commit --no-verify -m "design"',
    'git push origin main', 'git merge feature', 'git reset --hard', 'git clean -fd', 'git branch -D main',
    'git -c alias.save=commit save', 'git --git-dir=../other/.git commit -m "design"',
    'git add -- agents/CONTRACT.md; git push', 'git commit -m "design" && git push',
    'pwsh -Command "git push"', 'git commit -m $message', 'git commit -m "unclosed',
    'git diff --output=result.patch',
  ]) assert.equal(assess(command).deny, true, command);
});

test('chained pure git commands are validated segment by segment', () => {
  const chained = assess('git add -- agents/CONTRACT.md && git commit -m "Agent design" -- agents/CONTRACT.md');
  assert.equal(chained.deny, false);
  assert.deepEqual(chained.git_operations, ['add', 'commit']);
  assert.equal(assess('git add -- agents/CONTRACT.md; git commit -m "Agent design" -- agents/CONTRACT.md').deny, false);
  assert.equal(assess('git add -- agents/CONTRACT.md && git commit -m "Agent design" -- agents/CONTRACT.md other.txt').deny, true);
  assert.equal(assess('git add -- agents/CONTRACT.md && rg -n x agents').deny, true);
});

test('pipes, redirection, single ampersand and empty path lists remain denied', () => {
  for (const command of [
    'git add -- agents/CONTRACT.md | git commit -m "x" -- agents/CONTRACT.md',
    'git add -- agents/CONTRACT.md > log.txt',
    'git add -- agents/CONTRACT.md & git commit -m "x" -- agents/CONTRACT.md',
    'git commit -m "Agent design" --',
  ]) assert.equal(assess(command).deny, true, command);
});

test('installed hook imports the shared authorization module', () => {
  const guard = readFileSync(path.join(root, '.codex/hooks/policy_guard.mjs'), 'utf8');
  assert.match(guard, /return assessGitCommand/);
});

const pushApproval = () => ({
  schema_version: 1, id: 'test-push', status: 'APPROVED', approved_by: 'Bean',
  source_quotes: ['剩余的事你也做吧'], repository: root,
  expires_at: '2026-11-20T14:59:00Z', operations: ['push'],
  remote_name: 'origin', branch: 'main',
});

test('authorized push to recorded remote and branch is allowed', () => {
  for (const command of ['git push origin main', 'git push']) {
    const verdict = assess(command, { approval: pushApproval() });
    assert.equal(verdict.deny, false, command);
    assert.equal(verdict.authorization_id, 'test-push');
  }
});

test('unauthorized push variants are denied', () => {
  for (const [name, change] of [
    ['missing push operation', { operations: ['add'] }],
    ['expired push approval', { expires_at: '2026-11-20T13:59:01Z' }],
    ['wrong remote', { remote_name: 'upstream' }],
    ['wrong branch', { branch: 'dev' }],
  ]) {
    assert.equal(assess('git push origin main', { approval: { ...pushApproval(), ...change } }).deny, true, name);
  }
  assert.equal(assess('git push origin dev', { approval: pushApproval() }).deny, true, 'branch mismatch at runtime');
  assert.equal(assess('git push origin main --force', { approval: pushApproval() }).deny, true, 'option flag');
  assert.equal(assess('git push --force origin main', { approval: pushApproval() }).deny, true, 'force first');
  assert.equal(assess('git push origin main:refs/heads/other', { approval: pushApproval() }).deny, true, 'refspec');
  assert.equal(assess('git push origin', { approval: pushApproval() }).deny, true, 'remote only');
  assert.equal(assess('git push origin main extra', { approval: pushApproval() }).deny, true, 'extra args');
});
