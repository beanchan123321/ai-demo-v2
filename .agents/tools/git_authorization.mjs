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

// 分段：仅在引号外按 && 或 ; 拆分；管道、重定向与单 & 一律拒绝。
function splitChainedCommands(command) {
  const segments = [];
  let current = '', quote = '', operatorSeen = false;
  const flush = () => {
    if (current.trim()) { segments.push(current); current = ''; return; }
    if (operatorSeen || segments.length) throw new Error('Git 命令串联中包含空段。');
  };
  for (let index = 0; index < command.length; index += 1) {
    const char = command[index];
    if (quote) {
      if (char === quote) quote = '';
      current += char;
      continue;
    }
    if (char === '"' || char === "'") { quote = char; current += char; continue; }
    if (char === '|' || char === '<' || char === '>') throw new Error('Git 命令不允许管道或重定向；只支持 && 或 ; 串联直接 Git 命令。');
    if (char === '&') {
      if (command[index + 1] !== '&') throw new Error('单 & 不是受支持的 Git 命令分隔符，请使用 && 或 ;。');
      flush();
      operatorSeen = true;
      index += 1;
      continue;
    }
    if (char === ';') { flush(); operatorSeen = true; continue; }
    current += char;
  }
  flush();
  return segments;
}

function assessSegment(command, context, dependencies, chained) {
  // Interpret direct literal Git only; arbitrary script execution is outside this parser.
  if (!/^\s*git(?:\.exe)?(?:\s|$)/i.test(command)) {
    if (chained) return reject('串联的每一段都必须是直接 Git 命令。');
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
  const read = dependencies.read || readFileSync;
  const now = dependencies.now ?? Date.now();
  if (READ_ONLY.has(operation)) {
    if (argv.some((arg) => /^--output(?:=|$)/.test(arg))) return reject('只读 Git 命令不允许 --output 写文件。');
    return { deny: false };
  }
  if (operation === 'push') {
    // 受控 push：仅支持 git push [<remote> <branch>]，且授权记录 operations 含 push；
    // force/delete/mirror/tags/all 等危险形态一律拒绝。
    if (argv.some((arg) => /^(-|--)/.test(arg) && arg !== '--')) {
      return reject('push 授权只支持 git push [<remote> <branch>]，不接受任何选项。');
    }
    const rest = argv.slice(1);
    if (rest.length > 2) return reject('push 参数过多；只支持 git push [<remote> <branch>]。');
    if (rest.length === 1) return reject('push 必须同时给出 remote 与 branch，或都不给（默认 upstream）。');
    let approval;
    try { approval = JSON.parse(read(path.join(context.root, AUTHORIZATION_FILE), 'utf8')); }
    catch { return reject('缺少有效用户 Git 授权记录；先记录用户原话与本次 push 范围。'); }
    if (!approval || typeof approval !== 'object' || Array.isArray(approval)
      || approval.status !== 'APPROVED' || approval.approved_by !== 'Bean'
      || !Array.isArray(approval.source_quotes) || !approval.source_quotes.some((q) => typeof q === 'string' && q.trim())
      || !Array.isArray(approval.operations) || !approval.operations.includes('push'))
      return reject('push 授权记录无效。');
    if (approval.repository && canonicalRoot(approval.repository) !== canonicalRoot(context.root)) return reject('授权仓库不匹配。');
    if (approval.session_id && context.session && approval.session_id !== context.session) return reject('授权会话不匹配。');
    if (approval.expires_at && Date.parse(approval.expires_at) <= now) return reject('push 授权已过期。');
    const [remote, branch] = rest;
    const expectRemote = approval.remote_name || 'origin';
    const expectBranch = approval.branch || 'main';
    if (remote && remote !== expectRemote) return reject('push remote 与授权记录不符。');
    if (branch && branch !== expectBranch) return reject('push branch 与授权记录不符。');
    return { deny: false, authorization_id: approval.id, git_operations: ['push'] };
  }
  if (!['add', 'commit'].includes(operation)) return reject('本策略仅支持明确授权的本地 add/commit 与受控 push；其他 Git 写操作没有放行。');
  let approval;
  try { approval = JSON.parse(read(path.join(context.root, AUTHORIZATION_FILE), 'utf8')); }
  catch { return reject('缺少有效用户 Git 授权记录；先记录用户原话与本次提交文件范围。'); }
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
  if (!files.length) return reject('Git 操作必须列出至少一个明确文件路径。');
  const approved = new Set(approval.files.map((item) => typeof item === 'string' ? item : item.path));
  for (const name of files) {
    if (!fileName(name) || !approved.has(name)) return reject('Git 操作包含未授权或不安全的文件路径。');
  }
  return { deny: false, authorization_id: approval.id, git_operations: [operation] };
}

export function assessGitCommand(command, context, dependencies = {}) {
  if (!/^\s*git(?:\.exe)?(?:\s|$)/i.test(command)) {
    if (/(?:^|[;|&\r\n])\s*git(?:\.exe)?(?:\s|$)/i.test(command)
      || /\b(?:cmd|powershell|pwsh|bash|sh)\b[^\r\n]*\bgit\s+(?:add|commit|push|merge)\b/i.test(command))
      return reject('请用单独的直接 Git 命令，以便校验本次用户授权。');
    return { deny: false };
  }
  let segments;
  try { segments = splitChainedCommands(command); }
  catch (error) { return reject(error.message); }
  const passed = [];
  for (const segment of segments) {
    const verdict = assessSegment(segment, context, dependencies, segments.length > 1);
    if (verdict.deny) return verdict;
    passed.push(verdict);
  }
  return {
    deny: false,
    authorization_id: passed.find((v) => v.authorization_id)?.authorization_id,
    git_operations: passed.flatMap((v) => v.git_operations || []),
  };
}
