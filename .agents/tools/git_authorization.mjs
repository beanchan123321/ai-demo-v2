// Local, traceable user authorization. This guardrail does not authenticate chat messages.
import { readFileSync } from 'node:fs';
import path from 'node:path';

export const AUTHORIZATION_FILE = '.artifacts/agent-system/git-authorization.json';
const READ_ONLY = new Set(['--version', '--help', 'status', 'diff', 'log', 'show', 'blame', 'rev-parse', 'ls-files', 'ls-tree', 'rev-list', 'cat-file', 'check-ignore', 'check-attr']);
const reject = (reason) => ({ deny: true, reason });
const canonicalRoot = (value) => path.resolve(value).replace(/\\/g, '/').replace(/\/$/, '').toLowerCase();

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
  const read = dependencies.read || readFileSync;
  let approval;
  try { approval = JSON.parse(read(path.join(context.root, AUTHORIZATION_FILE), 'utf8')); }
  catch { return reject('缺少有效用户 Git 授权记录；先记录用户原话与本次提交文件范围。'); }
  const now = dependencies.now ?? Date.now();
  if (!approval || typeof approval !== 'object' || Array.isArray(approval)
    || approval.status !== 'APPROVED' || approval.approved_by !== 'Bean'
    || !Array.isArray(approval.source_quotes) || !approval.source_quotes.some((q) => typeof q === 'string' && q.trim())
    || !Array.isArray(approval.operations) || !approval.operations.includes(operation)
    || !Array.isArray(approval.files) || !approval.files.length)
    return reject('本地提交授权记录无效。');
  if (approval.repository && canonicalRoot(approval.repository) !== canonicalRoot(context.root)) return reject('授权仓库不匹配。');
  if (approval.session_id && context.session && approval.session_id !== context.session) return reject('授权会话不匹配。');
  if (approval.expires_at && Date.parse(approval.expires_at) <= now) return reject('本地提交授权已过期。');
  let files;
  if (operation === 'add') {
      if (argv[1] !== '--' || argv.length < 3) return reject('git add 必须列出明确文件路径。');
      files = argv.slice(2);
  } else {
    if (argv.length < 4 || !['-m', '--message'].includes(argv[1]) || !argv[2].trim())
      return reject('git commit 必须带提交说明和明确文件路径。');
    if (argv[3] !== '--') return reject('git commit 必须用 -- 分隔提交说明和明确文件路径。');
    files = argv.slice(4);
  }
  const approved = new Set(approval.files.map((item) => typeof item === 'string' ? item : item.path));
  for (const name of files) {
    if (!fileName(name) || !approved.has(name)) return reject('Git 操作包含未授权或不安全的文件路径。');
  }
  return { deny: false, authorization_id: approval.id, git_operations: [operation] };
}
