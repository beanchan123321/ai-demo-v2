#!/usr/bin/env node
// 前端覆盖率入口：用 Node 内置 test runner 产出 lcov，供 Sonar 导入。
// 用法：node scripts/sonar-web-coverage.mjs
import { existsSync, mkdirSync, readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { dirname, join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

// 默认测试根目录：前端共享包、子应用与仓库级 web 测试
export const TEST_ROOTS = [
  'web/packages/shared/tests',
  'web/apps/agent/tests',
  'web/tests',
];

// 递归收集 *.spec.js；目录不存在时返回空数组（前端工作区允许缺省测试目录）
export function collectSpecFiles(rootDir, dir) {
  const absolute = resolve(rootDir, dir);
  if (!existsSync(absolute)) {
    return [];
  }
  const result = [];
  for (const entry of readdirSync(absolute)) {
    const full = join(absolute, entry);
    const isDirectory = statSync(full).isDirectory();
    if (isDirectory) {
      result.push(...collectSpecFiles(rootDir, relative(rootDir, full)));
    }
    if (!isDirectory && entry.endsWith('.spec.js')) {
      result.push(full);
    }
  }
  return result;
}

// Sonar 在 Windows 上更稳妥地识别正斜杠路径
export function normalizeLcov(text) {
  return text.replaceAll('\\', '/');
}

// 直接写标准流：扫描器在 CI 里运行，避免被 S106（禁止 console）判定为问题
const writeStdout = message => process.stdout.write(`${message}\n`);
const writeStderr = message => process.stderr.write(`${message}\n`);

// 运行前端测试并落 lcov；runner/log 可注入，便于单测覆盖失败与成功分支
export function runWebCoverage({
  root,
  testRoots = TEST_ROOTS,
  runner = spawnSync,
  log = writeStdout,
  logError = writeStderr,
}) {
  const testFiles = testRoots.flatMap(dir => collectSpecFiles(root, dir));
  if (testFiles.length === 0) {
    logError('未找到前端 *.spec.js 测试文件，跳过 lcov 生成');
    return 1;
  }

  const outputFile = join(root, 'web', 'coverage', 'lcov.info');
  const rawLcov = join(root, '.artifacts', 'sonar', 'web-lcov.raw.info');
  mkdirSync(dirname(outputFile), { recursive: true });
  mkdirSync(dirname(rawLcov), { recursive: true });

  log(`前端覆盖率：${testFiles.length} 个测试文件 -> ${relative(root, outputFile)}`);
  const run = runner(
    process.execPath,
    [
      '--test',
      '--experimental-test-coverage',
      '--test-reporter=lcov',
      `--test-reporter-destination=${rawLcov}`,
      ...testFiles,
    ],
    { cwd: root, stdio: 'inherit' },
  );
  if (run.status !== 0) {
    logError(`前端测试失败（退出码 ${run.status}）`);
    return run.status ?? 1;
  }

  writeFileSync(outputFile, normalizeLcov(readFileSync(rawLcov, 'utf8')), 'utf8');
  log(`lcov 已生成：${relative(root, outputFile)}`);
  return 0;
}

// 仅在被直接执行时运行，便于测试导入
export function isMainModule(moduleUrl = import.meta.url, entry = process.argv[1]) {
  return Boolean(entry) && resolve(entry) === fileURLToPath(moduleUrl);
}

if (isMainModule()) {
  const projectRoot = resolve(dirname(fileURLToPath(import.meta.url)), '..');
  process.exit(runWebCoverage({ root: projectRoot }));
}
