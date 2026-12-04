// scripts/sonar-web-coverage.mjs 的行为测试（ADV-191：全仓纳入 Sonar 后新代码覆盖率需 ≥90%）
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import {
  TEST_ROOTS,
  collectSpecFiles,
  isMainModule,
  normalizeLcov,
  runWebCoverage,
} from '../../scripts/sonar-web-coverage.mjs';

function makeRoot() {
  return mkdtempSync(join(tmpdir(), 'sonar-web-coverage-'));
}

test('TEST_ROOTS 覆盖共享包、agent 子应用与仓库级 web 测试', () => {
  assert.deepEqual(TEST_ROOTS, [
    'web/packages/shared/tests',
    'web/apps/agent/tests',
    'web/tests',
  ]);
});

test('collectSpecFiles 在目录不存在时返回空数组', () => {
  const root = makeRoot();
  try {
    assert.deepEqual(collectSpecFiles(root, 'web/tests'), []);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test('collectSpecFiles 递归收集 spec 文件并忽略其他文件', () => {
  const root = makeRoot();
  try {
    const dir = join(root, 'web', 'tests');
    mkdirSync(join(dir, 'nested'), { recursive: true });
    writeFileSync(join(dir, 'a.spec.js'), '');
    writeFileSync(join(dir, 'b.js'), '');
    writeFileSync(join(dir, 'nested', 'c.spec.js'), '');

    const found = collectSpecFiles(root, 'web/tests').map((file) => file.replace(root, ''));
    assert.equal(found.length, 2);
    assert.ok(found.some((file) => file.endsWith('a.spec.js')));
    assert.ok(found.some((file) => file.endsWith('c.spec.js')));
    assert.ok(!found.some((file) => file.endsWith('b.js')));
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test('normalizeLcov 把 Windows 反斜杠转成正斜杠', () => {
  assert.equal(normalizeLcov('SF:C:\\work\\a.js\nSF:D:\\b\\c.js'), 'SF:C:/work/a.js\nSF:D:/b/c.js');
});

test('runWebCoverage 在没有测试文件时返回 1 并输出提示', () => {
  const root = makeRoot();
  const errors = [];
  try {
    const status = runWebCoverage({
      root,
      testRoots: ['web/tests'],
      logError: (message) => errors.push(message),
    });
    assert.equal(status, 1);
    assert.match(errors.join('\n'), /未找到前端/);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test('runWebCoverage 成功后写出规范化 lcov', () => {
  const root = makeRoot();
  const logs = [];
  try {
    const dir = join(root, 'web', 'tests');
    mkdirSync(dir, { recursive: true });
    writeFileSync(join(dir, 'demo.spec.js'), '');

    const runner = (command, args) => {
      assert.equal(typeof command, 'string');
      assert.ok(args.includes('--test'));
      const destination = args.find((arg) => arg.startsWith('--test-reporter-destination='));
      const raw = destination.split('=')[1];
      mkdirSync(join(root, '.artifacts', 'sonar'), { recursive: true });
      writeFileSync(raw, 'SF:C:\\work\\demo.js\n', 'utf8');
      return { status: 0 };
    };

    const status = runWebCoverage({ root, testRoots: ['web/tests'], runner, log: (m) => logs.push(m) });

    assert.equal(status, 0);
    const lcov = readFileSync(join(root, 'web', 'coverage', 'lcov.info'), 'utf8');
    assert.equal(lcov, 'SF:C:/work/demo.js\n');
    assert.match(logs.join('\n'), /lcov 已生成/);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test('runWebCoverage 在测试失败时透传退出码', () => {
  const root = makeRoot();
  const errors = [];
  try {
    const dir = join(root, 'web', 'tests');
    mkdirSync(dir, { recursive: true });
    writeFileSync(join(dir, 'demo.spec.js'), '');

    const status = runWebCoverage({
      root,
      testRoots: ['web/tests'],
      runner: () => ({ status: 2 }),
      logError: (message) => errors.push(message),
    });

    assert.equal(status, 2);
    assert.match(errors.join('\n'), /前端测试失败/);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test('isMainModule 仅在入口路径匹配时返回 true', () => {
  assert.equal(isMainModule(import.meta.url, import.meta.filename), true);
  assert.equal(isMainModule(import.meta.url, join(tmpdir(), 'other.mjs')), false);
  assert.equal(isMainModule(import.meta.url, ''), false);
});
