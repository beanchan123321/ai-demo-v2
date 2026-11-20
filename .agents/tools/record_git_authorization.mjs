// Called only after the human has explicitly authorized the corresponding local commit.
import { readFileSync, writeFileSync, mkdirSync, statSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import path from 'node:path';
import { AUTHORIZATION_FILE, contentHash } from './git_authorization.mjs';

function main() {
  const args = process.argv.slice(2);
  const quotes = [];
  let fileList;
  for (let i = 0; i < args.length; i += 2) {
    if (args[i] === '--quote' && args[i + 1]?.trim()) quotes.push(args[i + 1]);
    else if (args[i] === '--files-from' && args[i + 1]) fileList = args[i + 1];
    else throw new Error('Usage: node .agents/tools/record_git_authorization.mjs --quote <actual user instruction> --files-from <JSON array of exact file paths>');
  }
  if (!quotes.length || !fileList || !process.env.CODEX_THREAD_ID) throw new Error('需要真实用户原话、精确文件清单及当前 CODEX_THREAD_ID。');
  const root = execFileSync('git', ['rev-parse', '--show-toplevel'], { encoding: 'utf8', windowsHide: true }).trim();
  if (path.resolve(root).toLowerCase() !== path.resolve('.').toLowerCase()) throw new Error('请在仓库根目录记录授权。');
  const input = JSON.parse(readFileSync(fileList, 'utf8'));
  if (!Array.isArray(input) || !input.length || new Set(input).size !== input.length) throw new Error('文件清单必须是非空且不重复的 JSON 字符串数组。');
  const files = input.map((name) => {
    if (typeof name !== 'string' || !name || name.startsWith('-') || path.isAbsolute(name)
      || name.includes(':') || name.includes('\\') || name.includes(String.fromCharCode(0)) || /[\r\n*?[\]]/.test(name)
      || name.split('/').some((part) => !part || part === '.' || part === '..')
      || name.toLowerCase().startsWith('.git/') || !statSync(path.join(root, name)).isFile()) throw new Error('文件路径无效：' + name);
    return { path: name, sha256: contentHash(readFileSync(path.join(root, name))) };
  });
  const now = new Date();
  const record = {
    schema_version: 1, id: 'user-local-commit-' + now.getTime(), status: 'APPROVED', approved_by: 'Bean',
    source_quotes: quotes, repository: root, session_id: process.env.CODEX_THREAD_ID,
    base_head: execFileSync('git', ['rev-parse', 'HEAD'], { cwd: root, encoding: 'utf8', windowsHide: true }).trim(),
    recorded_at: now.toISOString(), expires_at: new Date(now.getTime() + 3600000).toISOString(),
    operations: ['add', 'commit'], files,
    limitation: '本地记录来自 Agent 对真实用户指令的转录；不是用户身份签名或自然语言审批识别。不得从审批规划推定 Git 授权。',
  };
  const target = path.join(root, AUTHORIZATION_FILE);
  mkdirSync(path.dirname(target), { recursive: true });
  writeFileSync(target, JSON.stringify(record, null, 2) + '\n', 'utf8');
  console.log(JSON.stringify({ authorization_id: record.id, operations: record.operations, files: files.length, expires_at: record.expires_at, record: AUTHORIZATION_FILE }));
}
try { main(); } catch (error) { console.error(error.message); process.exitCode = 1; }
