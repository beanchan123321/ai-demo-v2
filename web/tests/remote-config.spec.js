import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';
import { collectPageEntries, remoteConfig } from '../build/remote-config.js';

// 子应用统一 Vite/MF 配置的行为契约：pageEntries 映射、base 前缀、共享依赖单例。
function createAppFixture(pages) {
  const dir = mkdtempSync(join(tmpdir(), 'remote-config-'));
  mkdirSync(join(dir, 'src', 'pages'), { recursive: true });
  for (const page of pages) {
    writeFileSync(join(dir, 'src', 'pages', page), '<template><div /></template>\n');
  }
  return dir;
}

test('remoteConfig 按 appDir 生成页面入口、前缀与共享依赖', () => {
  const appDir = createAppFixture(['UserList.vue', 'RoleList.vue', 'notes.txt']);
  try {
    const config = remoteConfig({
      appCode: 'demo',
      port: 3011,
      appDir: pathToFileURL(`${appDir}\\`)
    })({ mode: 'production' });

    assert.equal(config.base, '/micro/demo/');
    assert.equal(config.server.port, 3011);
    assert.equal(config.server.strictPort, true);
    assert.equal(config.build.cssMinify, 'esbuild');
    assert.equal(config.plugins.length, 2);

    assert.equal(typeof config.define.__BUILD_TIME__, 'string');
    assert.match(config.resolve.alias['@'], /[\\/]src$/);
    assert.match(config.resolve.alias['@shared'], /packages[\\/]shared[\\/]src$/);
    assert.equal(typeof config.server.proxy['/api'].target, 'string');
    assert.ok(config.server.proxy['/api'].target.length > 0);

    assert.deepEqual(collectPageEntries(`${appDir}\\src\\pages`).sort(), [
      ['./RoleList', './src/pages/RoleList.vue'],
      ['./UserList', './src/pages/UserList.vue']
    ].sort());
  }
  finally {
    rmSync(appDir, { recursive: true, force: true });
  }
});

test('collectPageEntries 忽略非 .vue 文件并在目录缺失时返回空数组', () => {
  assert.deepEqual(collectPageEntries(`${tmpdir()}\\not-exists-${Date.now()}`), []);

  const dir = createAppFixture(['Only.vue', 'readme.md']);
  try {
    assert.deepEqual(collectPageEntries(join(dir, 'src', 'pages')), [
      ['./Only', './src/pages/Only.vue']
    ]);
  }
  finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test('remoteConfig 在页面目录缺失时只暴露 routes', () => {
  const emptyDir = mkdtempSync(join(tmpdir(), 'remote-config-empty-'));
  try {
    const config = remoteConfig({
      appCode: 'empty',
      port: 3012,
      appDir: pathToFileURL(`${emptyDir}\\`).href
    })({ mode: 'development' });

    assert.equal(config.base, '/micro/empty/');
    assert.equal(config.server.port, 3012);
    assert.equal(config.plugins.length, 2);
  }
  finally {
    rmSync(emptyDir, { recursive: true, force: true });
  }
});

test('remoteConfig 未传 appDir 时回落到模块自身目录', () => {
  const config = remoteConfig({ appCode: 'fallback', port: 3013 })({ mode: 'development' });

  assert.equal(config.base, '/micro/fallback/');
  assert.equal(config.server.port, 3013);
  assert.equal(config.plugins.length, 2);
});

test('remoteConfig 接受 URL 实例作为 appDir', () => {
  const appDir = createAppFixture(['Detail.vue']);
  try {
    const config = remoteConfig({
      appCode: 'urlobj',
      port: 3014,
      appDir: new URL('./', pathToFileURL(`${appDir}\\`))
    })({ mode: 'production' });

    assert.equal(config.base, '/micro/urlobj/');
    assert.equal(config.plugins.length, 2);
  }
  finally {
    rmSync(appDir, { recursive: true, force: true });
  }
});
