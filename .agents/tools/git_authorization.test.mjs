import test from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import path from 'node:path';
import { readFileSync } from 'node:fs';
import { assessGitCommand, AUTHORIZATION_FILE, contentHash } from './git_authorization.mjs';

const root = path.resolve('.');
const session = 'hook-authorization-test';
const now = Date.parse('2026-11-20T14:00:00Z');
const source = '# Agent execution contract\n';
const baseHead = '8df463345645976926a312c34ee3e4d90cb46573';
const file = 'agents/CONTRACT.md';
const fresh = () => ({
  schema_version: 1, id: 'test-local-commit', status: 'APPROVED', approved_by: 'Bean',
  source_quotes: ['git提交也你来完成', '修改Hook，如果用户明确同意，就直接提交'],
  repository: root, session_id: session, base_head: baseHead, operations: ['add', 'commit'],
  recorded_at: '2026-11-20T13:59:00Z', expires_at: '2026-11-20T14:59:00Z',
  files: [{ path: file, sha256: contentHash(Buffer.from(source)) }],
});

function assess(command, { approval = fresh(), readError = false, head = baseHead,
  staged = [file], removed = '', working = source, index = source, context = {}, gitError = false } = {}) {
  return assessGitCommand(command, { root, cwd: root, session, ...context }, {
    now,
    read(filename) {
      if (filename === path.join(root, AUTHORIZATION_FILE)) {
        if (readError) throw new Error('missing approval');
        return JSON.stringify(approval);
      }
      if (filename !== path.join(root, file)) throw new Error('unexpected file read');
      return Buffer.from(working);
    },
    git(args) {
      if (gitError) throw new Error('unavailable git');
      if (args[0] === 'rev-parse') return args[1] === 'HEAD' ? head : root;
      if (args[0] === 'ls-files') {
        const bytes = Buffer.from(index);
        const oid = createHash('sha1').update('blob ' + bytes.length + String.fromCharCode(0)).update(bytes).digest('hex');
        return '100644 ' + oid + ' 0\t' + file + '\0';
      }
      return args.includes('--diff-filter=DR') ? removed : staged.join('\0');
    },
  });
}

test('explicit current approval permits exact add and commit', () => {
  for (const command of ['git add -- agents/CONTRACT.md', 'git commit -m "Refactor Agent execution contract"']) {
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
  ['different session', { session_id: 'other-session' }],
  ['expired approval', { expires_at: '2026-11-20T13:59:01Z' }],
  ['future approval', { recorded_at: '2026-11-20T14:01:00Z' }],
  ['overlong approval', { expires_at: '2026-11-22T14:00:00Z' }],
  ['unapproved status', { status: 'REVIEW' }],
  ['missing user quote', { source_quotes: [] }],
  ['unapproved operation', { operations: ['add'] }],
  ['wrong user', { approved_by: 'someone-else' }],
  ['invalid file digest', { files: [{ path: file, sha256: 'invalid' }] }],
  ['path traversal', { files: [{ path: '../other', sha256: contentHash(Buffer.from(source)) }] }],
]) {
  test(name + ' is denied', () => assert.equal(assess('git commit -m "Agent design"', { approval: { ...fresh(), ...change } }).deny, true));
}

test('missing session, another working directory or changed HEAD is denied', () => {
  assert.equal(assess('git commit -m "Agent design"', { context: { session: '' } }).deny, true);
  assert.equal(assess('git commit -m "Agent design"', { context: { cwd: path.join(root, 'agents') } }).deny, true);
  assert.equal(assess('git commit -m "Agent design"', { head: 'different-head' }).deny, true);
});

test('unapproved files, altered content, index drift, removals and empty index are denied', () => {
  assert.equal(assess('git add -- src/main/App.java').deny, true);
  for (const options of [{ working: 'changed' }, { index: 'changed' }, { staged: [file, 'other.txt'] }, { removed: file }, { staged: [] }, { gitError: true }])
    assert.equal(assess('git commit -m "Agent design"', options).deny, true);
});

test('CRLF normalization matches Git text normalization', () => {
  assert.equal(contentHash(Buffer.from('a\r\nb\r\n')), contentHash(Buffer.from('a\nb\n')));
  assert.equal(assess('git commit -m "Agent design"', { working: source.replace(/\n/g, '\r\n') }).deny, false);
});

test('exact commit paths preserve unrelated staged user files', () => {
  const verdict = assess('git commit -m "Agent design" -- agents/CONTRACT.md', { staged: [file, '.idea/vcs.xml'] });
  assert.equal(verdict.deny, false);
  assert.equal(assess('git commit -m "Agent design"', { staged: [file, '.idea/vcs.xml'] }).deny, true);
  assert.equal(assess('git commit -m "Agent design" -- agents/CONTRACT.md', { staged: ['.idea/vcs.xml'] }).deny, true);
  assert.equal(assess('git commit -m "Agent design" -- agents/', { staged: [file] }).deny, true);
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

test('proposal imports authorization, preserves other guards, and does not claim installation', () => {
  const candidate = readFileSync(path.join(root, 'docs/agents/hook-update/policy_guard.mjs'), 'utf8');
  assert.match(candidate, /return assessGitCommand/);
  assert.match(candidate, /if \(GH_WRITE\.test\(command\)\)/);
  for (const marker of ['if (DEPLOY.test(command))', 'if (DESTRUCTIVE.test(command))', 'const HUMAN_ONLY', 'const SECRETS', 'const MCP_DENY'])
    assert.ok(candidate.includes(marker), marker);
});
