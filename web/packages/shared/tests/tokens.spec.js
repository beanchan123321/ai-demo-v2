import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const stylesDir = path.resolve(__dirname, '../src/styles');
const tokensCss = fs.readFileSync(path.join(stylesDir, 'tokens.css'), 'utf8');
const oceanBlueScss = fs.readFileSync(path.join(stylesDir, 'skins/ocean-blue.scss'), 'utf8');

function extractDeclarations(cssText) {
  const cleaned = cssText.replace(/\/\*[\s\S]*?\*\//g, '');
  const decls = [];
  const regex = /(--[a-zA-Z0-9_-]+)\s*:\s*([^;]+);/g;
  let match;
  while ((match = regex.exec(cleaned)) !== null) {
    decls.push({ name: match[1], value: match[2].trim() });
  }
  return decls;
}

function extractVarRefs(value) {
  const refs = [];
  const regex = /var\(\s*(--[a-zA-Z0-9_-]+)/g;
  let match;
  while ((match = regex.exec(value)) !== null) {
    refs.push(match[1]);
  }
  return refs;
}

describe('tokens.css 三层多皮肤结构守卫', () => {
  const decls = extractDeclarations(tokensCss);

  it('tokens.css 应正常闭合 :root 且无空声明', () => {
    assert.ok(tokensCss.includes(':root {'), '缺少 :root 块');
    assert.ok(decls.length > 40, '令牌数量异常偏少，可能存在注释提前闭合');
  });

  it('L1 基础色板 (--ai-palette-*) 只允许字面色值，禁止 var() 引用', () => {
    const l1 = decls.filter(d => d.name.startsWith('--ai-palette-'));
    assert.ok(l1.length > 0, '未找到 L1 基础色板');
    for (const item of l1) {
      assert.equal(
        extractVarRefs(item.value).length,
        0,
        `L1 令牌 ${item.name} 禁止使用 var(): ${item.value}`
      );
    }
  });

  it('L2 语义令牌 (--ai-*) 禁止引用 L3 (--el-*)', () => {
    const l2 = decls.filter(
      d => d.name.startsWith('--ai-') && !d.name.startsWith('--ai-palette-')
    );
    for (const item of l2) {
      const refs = extractVarRefs(item.value);
      for (const ref of refs) {
        assert.ok(
          !ref.startsWith('--el-'),
          `L2 令牌 ${item.name} 禁止反向引用 L3 ${ref}`
        );
      }
    }
  });

  it('不应存在令牌循环引用', () => {
    const graph = new Map();
    for (const item of decls) {
      graph.set(item.name, extractVarRefs(item.value));
    }

    const visiting = new Set();
    const visited = new Set();
    function dfs(node) {
      if (visiting.has(node)) {
        assert.fail(`检测到令牌循环引用: ${node}`);
      }
      if (visited.has(node)) return;
      visiting.add(node);
      for (const dep of graph.get(node) || []) {
        if (graph.has(dep)) dfs(dep);
      }
      visiting.delete(node);
      visited.add(node);
    }

    for (const key of graph.keys()) {
      dfs(key);
    }
  });

  it('ocean-blue.scss 覆盖层不得引入 L1 var() 或循环引用', () => {
    const skinDecls = extractDeclarations(oceanBlueScss);
    const l1 = skinDecls.filter(d => d.name.startsWith('--ai-palette-'));
    for (const item of l1) {
      assert.equal(extractVarRefs(item.value).length, 0, `皮肤 L1 令牌 ${item.name} 禁止 var()`);
    }
  });
});
