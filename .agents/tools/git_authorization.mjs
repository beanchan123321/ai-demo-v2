// Local, traceable user authorization. This guardrail does not authenticate chat messages.
import { readFileSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import path from 'node:path';

export const AUTHORIZATION_FILE = '.artifacts/agent-system/git-authorization.json';
const READ_ONLY = new Set(['--version', '--help', 'status', 'diff', 'log', 'show', 'blame', 'rev-parse', 'ls-files', 'ls-tree', 'rev-list', 'cat-file', 'check-ignore', 'check-attr']);
const reject = (reason) => ({ deny: true, reason });
const canonicalRoot = (value) => path.resolve(value).replace(/\\/g, '/').replace(/\/$/, '').toLowerCase();
// Git on Windows can normalize CRLF on staging; hash canonical UTF-8 text.
export const contentHash = (data) => createHash('sha256').update(Buffer.from(data.toString('utf8').replace(/\r\n/g, '\n'))).digest('hex');

function words(command) {
  const result = [];
  let value = '', quote = '', active = false;
  for (const char of command) {
    if (quote) {
      if (char === quote) quote = '';
      else value += char;
      active = true;
    } else if (char === '"' || char === "'") { quote = char; active = true; }
    else if (/\s/.test(char)) { if (active) { result.push(value); value = ''; active = false; } }
    else if (';|&<>'.includes(char)) throw new Error('Git 写命令必须单独执行，不能串联、重定向或嵌入脚本。');
    else { value += char; active = true; }
  }
  if (quote) throw new Error('Git 命令引号未闭合。');
  if (active) result.push(value);
  return result;
}

function fileName(value) {
  return typeof value === 'string' && value.length > 0 && !value.startsWith('-') && !path.isAbsolute(value)
    && !value.includes('\\') && !value.includes(':') && !value.includes(String.fromCharCode(0)) && !/[\r\n*?[\]]/.test(value)
    && value.split('/').every((part) => part && part !== '.' && part !== '..') && !value.toLowerCase().startsWith('.git/');
}

export function assessGitCommand(command, context, dependencies = {}) {
  // Interpret direct literal Git only; arbitrary script execution is outside this parser.
  if (!/^\s*git(?:\.exe)?(?:\s|$)/i.test(command)) {
    if (/(?:^|[;|&\r\n])\s*git(?:\.exe)?(?:\s|$)/i.test(command)
      || /\b(?:cmd|powershell|pwsh|bash|sh)\b[^\r\n]*\bgit\s+(?:add|commit|push|merge)\b/i.test(command))
      return reject('请用单独的直接 Git 命令，以便校验本次用户授权。');
    return { deny: false };
  }
  let argv;
  try {
    if (/[\r\n$\x60]/.test(command)) return reject('Git 命令不能包含变量、命令替换或多行脚本。');
    argv = words(command).slice(1);
  } catch (error) { return reject(error.message); }
  let cwd = context.cwd || context.root;
  if (argv[0] === '-C') {
    if (!argv[1]) return reject('Git -C 缺少目录。');
    cwd = path.resolve(cwd, argv[1]);
    argv = argv.slice(2);
  }
  if (canonicalRoot(cwd) !== canonicalRoot(context.root)) return reject('授权只适用于仓库根目录，请从根目录直接执行 Git。');
  const operation = argv[0];
  if (READ_ONLY.has(operation)) {
    if (argv.some((arg) => /^--output(?:=|$)/.test(arg))) return reject('只读 Git 命令不允许 --output 写文件。');
    return { deny: false };
  }
  if (!['add', 'commit'].includes(operation)) return reject('本策略仅支持明确授权的本地 add/commit；其他 Git 写操作没有放行。');
  const git = dependencies.git || ((args) => execFileSync('git', args, { cwd: context.root, encoding: 'utf8', timeout: 5000, windowsHide: true, maxBuffer: 8 * 1024 * 1024 }));
  const read = dependencies.read || readFileSync;
  let approval;
  try { approval = JSON.parse(read(path.join(context.root, AUTHORIZATION_FILE), 'utf8')); }
  catch { return reject('缺少有效用户 Git 授权记录；先记录用户原话与本次提交文件范围。'); }
  const now = dependencies.now ?? Date.now();
  if (!approval || typeof approval !== 'object' || Array.isArray(approval)
    || approval.schema_version !== 1 || approval.status !== 'APPROVED' || !approval.id
    || approval.approved_by !== 'Bean' || !Array.isArray(approval.source_quotes) || !approval.source_quotes.some((q) => typeof q === 'string' && q.trim())
    || typeof approval.repository !== 'string' || canonicalRoot(approval.repository) !== canonicalRoot(context.root)
    || !context.session || approval.session_id !== context.session
    || !Number.isFinite(Date.parse(approval.recorded_at)) || !Number.isFinite(Date.parse(approval.expires_at))
    || Date.parse(approval.recorded_at) > now || Date.parse(approval.expires_at) <= now
    || Date.parse(approval.expires_at) - Date.parse(approval.recorded_at) > 86400000
    || !Array.isArray(approval.operations) || !approval.operations.includes(operation)
    || !Array.isArray(approval.files) || !approval.files.length)
    return reject('Git 授权的状态、用户、仓库、会话、有效期或操作范围不匹配。');
  const approved = new Map();
  for (const item of approval.files) {
    if (!item || !fileName(item.path) || !/^[a-f0-9]{64}$/.test(item.sha256 || '') || approved.has(item.path))
      return reject('Git 授权文件清单或内容摘要无效。');
    approved.set(item.path, item.sha256);
  }
  try {
    if (canonicalRoot(git(['rev-parse', '--show-toplevel']).trim()) !== canonicalRoot(context.root)
      || git(['rev-parse', 'HEAD']).trim() !== approval.base_head)
      return reject('仓库或 HEAD 已变化，本次提交授权不能重复使用。');
    let files;
    let stagedEntries;
    if (operation === 'add') {
      if (argv[1] !== '--' || argv.length < 3) return reject('授权暂存必须使用 git add -- 后跟明确的文件路径；不接受目录、通配符或 -A。');
      files = argv.slice(2);
    } else {
      if (argv.length < 3 || !['-m', '--message'].includes(argv[1]) || !argv[2].trim()
        || (argv.length > 3 && (argv[3] !== '--' || argv.length < 5)))
        return reject('授权提交只允许 git commit -m 及明确提交说明；不允许 -a、amend 或跳过检查。');
      // An exact pathspec preserves unrelated user staging. Require each selected file staged first.
      const staged = git(['diff', '--cached', '--name-only', '-z']).split('\0').filter(Boolean);
      files = argv.length > 3 ? argv.slice(4) : staged;
      if (!files.length || files.some((name) => !staged.includes(name))) return reject('提交清单为空或包含未暂存文件，先暂存明确批准的文件。');
      const removed = git(['diff', '--cached', '--name-only', '--diff-filter=DR', '-z']).split('\0').filter(Boolean);
      if (removed.some((name) => files.includes(name))) return reject('提交清单包含删除或重命名，需要单独授权处理。');
      stagedEntries = new Map(git(['ls-files', '--stage', '-z']).split('\0').filter(Boolean).map((entry) => {
        const match = /^(\d+) ([a-f0-9]+) (\d)\t(.+)$/.exec(entry);
        return match ? [match[4], { mode: match[1], oid: match[2], stage: match[3] }] : ['', null];
      }));
    }
    for (const name of files) {
      if (!fileName(name) || !approved.has(name)) return reject('Git 操作包含未授权的文件：' + name);
      const content = Buffer.from(read(path.join(context.root, name)).toString('utf8').replace(/\r\n/g, '\n'));
      if (contentHash(content) !== approved.get(name)) return reject('文件内容已变化，需要先核实提交范围：' + name);
      if (operation === 'commit') {
        const entry = stagedEntries.get(name);
        if (!entry || entry.stage !== '0' || !['100644', '100755'].includes(entry.mode)) return reject('索引文件模式或合并状态无效：' + name);
        const algorithm = entry.oid.length === 64 ? 'sha256' : 'sha1';
        const oid = createHash(algorithm).update('blob ' + content.length + String.fromCharCode(0)).update(content).digest('hex');
        if (oid !== entry.oid) return reject('暂存内容与已授权内容不一致：' + name);
      }
    }
    return { deny: false, authorization_id: approval.id, git_operations: [operation] };
  } catch (error) { return reject('Git 授权校验失败：' + error.message); }
}
