#!/usr/bin/env node
// 前端覆盖率入口：用 Node 内置 test runner 产出 lcov，供 Sonar 导入。
// 用法：node scripts/sonar-web-coverage.mjs
import { existsSync, mkdirSync, readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { dirname, join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const testRoots = [
  'web/packages/shared/tests',
  'web/apps/agent/tests',
];
const outputFile = join(root, 'web', 'coverage', 'lcov.info');

function collectSpecFiles(dir) {
  const absolute = resolve(root, dir);
  if (!existsSync(absolute)) return [];
  const result = [];
  for (const entry of readdirSync(absolute)) {
    const full = join(absolute, entry);
    if (statSync(full).isDirectory()) {
      result.push(...collectSpecFiles(relative(root, full)));
    } else if (entry.endsWith('.spec.js')) {
      result.push(full);
    }
  }
  return result;
}

const testFiles = testRoots.flatMap(collectSpecFiles);
if (testFiles.length === 0) {
  console.error('未找到前端 *.spec.js 测试文件，跳过 lcov 生成');
  process.exit(1);
}

mkdirSync(dirname(outputFile), { recursive: true });
const rawLcov = join(root, '.artifacts', 'sonar', 'web-lcov.raw.info');
mkdirSync(dirname(rawLcov), { recursive: true });

console.log(`前端覆盖率：${testFiles.length} 个测试文件 -> ${relative(root, outputFile)}`);
const run = spawnSync(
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
  console.error(`前端测试失败（退出码 ${run.status}）`);
  process.exit(run.status ?? 1);
}

// Sonar 在 Windows 上更稳妥地识别正斜杠路径
const normalized = readFileSync(rawLcov, 'utf8').replace(/\\/g, '/');
writeFileSync(outputFile, normalized, 'utf8');
console.log(`lcov 已生成：${relative(root, outputFile)}`);
