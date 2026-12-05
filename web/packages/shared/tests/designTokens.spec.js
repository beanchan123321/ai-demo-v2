import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { BI_CANVAS_THEMES } from '../src/components/dashboard/biCanvasTheme.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const sharedSrc = path.resolve(__dirname, '../src');
const tokensCss = fs.readFileSync(path.join(sharedSrc, 'styles/tokens.css'), 'utf8');

function tokenValue(name) {
  const regex = new RegExp(`${name}\\s*:\\s*([^;]+);`);
  const match = tokensCss.replace(/\/\*[\s\S]*?\*\//g, '').match(regex);
  return match ? match[1].trim() : null;
}

/** 令牌值可能是 var(--l1) 引用，逐层解析到字面色值。 */
function resolveToken(name, depth = 0) {
  if (depth > 5) return null;
  const value = tokenValue(name);
  if (!value) return null;
  const ref = value.match(/^var\(\s*(--[a-zA-Z0-9_-]+)\s*\)$/);
  return ref ? resolveToken(ref[1], depth + 1) : value;
}

/** 把 #rrggbb / rgb(r g b / a) / rgba(r, g, b, a) 归一成可比较的通道值。 */
function normalizeColor(value) {
  const text = String(value).trim().toLowerCase();
  const hex = text.match(/^#([0-9a-f]{3}|[0-9a-f]{6})$/);
  if (hex) {
    const raw = hex[1].length === 3 ? [...hex[1]].map(c => c + c).join('') : hex[1];
    return {
      r: parseInt(raw.slice(0, 2), 16),
      g: parseInt(raw.slice(2, 4), 16),
      b: parseInt(raw.slice(4, 6), 16),
      a: 1
    };
  }
  const rgb = text.match(/^rgba?\(([^)]+)\)$/);
  if (rgb) {
    const parts = rgb[1]
      .replace(/\//g, ' ')
      .split(/[\s,]+/)
      .filter(Boolean);
    const alpha = parts[3] === undefined ? 1 : parts[3].endsWith('%') ? parseFloat(parts[3]) / 100 : Number(parts[3]);
    return { r: Number(parts[0]), g: Number(parts[1]), b: Number(parts[2]), a: alpha };
  }
  return null;
}

describe('设计令牌阶梯完整性', () => {
  const requiredGroups = {
    间距: ['--ai-space-1', '--ai-space-2', '--ai-space-3', '--ai-space-4', '--ai-space-6', '--ai-space-8'],
    圆角: ['--ai-radius-sm', '--ai-radius-md', '--ai-radius-lg', '--ai-radius-pill', '--ai-radius-card'],
    字号: ['--ai-font-size-xs', '--ai-font-size-sm', '--ai-font-size-base', '--ai-font-size-lg', '--ai-font-size-xl', '--ai-font-size-2xl'],
    字重: ['--ai-font-weight-regular', '--ai-font-weight-medium', '--ai-font-weight-strong', '--ai-font-weight-heavy'],
    行高: ['--ai-line-height-tight', '--ai-line-height-base', '--ai-line-height-loose'],
    外壳: [
      '--ai-layout-header-height',
      '--ai-layout-logo-height',
      '--ai-layout-sidebar-collapsed',
      '--ai-sidebar-item-height',
      '--ai-layout-workbench-history-width',
      '--ai-layout-workbench-trace-width',
      '--ai-layout-workbench-min-height',
      '--ai-layout-workbench-viewport-offset'
    ],
    阴影: ['--ai-shadow-card', '--ai-shadow-float', '--ai-shadow-raised', '--ai-shadow-pop', '--ai-shadow-dialog']
  };

  for (const [group, names] of Object.entries(requiredGroups)) {
    it(`${group}令牌齐备`, () => {
      for (const name of names) {
        assert.ok(tokenValue(name), `缺少${group}令牌 ${name}`);
      }
    });
  }
});

describe('图表分类色板', () => {
  // ECharts 不能消费 CSS 变量，各应用通过 getComputedStyle 读取这组令牌；
  // 令牌缺失时图表会退回 ECharts 默认色，与页面主题脱节，因此在此固定校验。
  const chartTokens = [
    '--ai-chart-category-1',
    '--ai-chart-category-2',
    '--ai-chart-category-3',
    '--ai-chart-category-4',
    '--ai-chart-category-5',
    '--ai-chart-category-6',
    '--ai-chart-category-7'
  ];

  it('七个图表分类色都能解析为颜色', () => {
    for (const name of chartTokens) {
      const color = normalizeColor(resolveToken(name));
      assert.ok(color, `图表分类色 ${name} 缺失或无法解析`);
    }
  });
});

describe('画布主题与 tokens.css 镜像一致', () => {
  // ECharts / canvas 不吃 CSS 变量，biCanvasTheme.js 是真实色值副本；
  // 这里把两处绑定，改一处而漏另一处时单测直接失败。
  const mirrorPairs = [
    ['--ai-canvas-bg-dark', 'dark', 'canvasBg'],
    ['--ai-canvas-bg-dark-2', 'dark', 'gradientTo'],
    ['--ai-canvas-bg-deep', 'dark', 'previewBg'],
    ['--ai-canvas-grid-light', 'dark', 'gridLine'],
    ['--ai-canvas-grid-dark', 'light', 'gridLine'],
    ['--ai-bg-main', 'light', 'canvasBg'],
    ['--ai-bg-card', 'light', 'cardBg'],
    ['--ai-border-light', 'light', 'headerBorder']
  ];

  for (const [name, theme, key] of mirrorPairs) {
    it(`${name} 与 BI_CANVAS_THEMES.${theme}.${key} 一致`, () => {
      const cssColor = normalizeColor(resolveToken(name));
      const jsColor = normalizeColor(BI_CANVAS_THEMES[theme][key]);
      assert.ok(cssColor, `${name} 取值无法解析为颜色`);
      assert.ok(jsColor, `BI_CANVAS_THEMES.${theme}.${key} 取值无法解析为颜色`);
      assert.deepEqual(cssColor, jsColor, `${name} 与画布主题已漂移，需同步两处`);
    });
  }
});

describe('共享组件禁止硬编码色值', () => {
  const componentsDir = path.join(sharedSrc, 'components');
  const vueFiles = [];

  function walk(dir) {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const full = path.join(dir, entry.name);
      if (entry.isDirectory()) walk(full);
      else if (entry.name.endsWith('.vue')) vueFiles.push(full);
    }
  }
  walk(componentsDir);

  it('components/**/*.vue 只允许消费令牌，不写 #hex / rgb()', () => {
    assert.ok(vueFiles.length > 0, '未找到共享组件');
    const offenders = [];
    for (const file of vueFiles) {
      const text = fs.readFileSync(file, 'utf8');
      const lines = text.split(/\r?\n/);
      lines.forEach((line, idx) => {
        if (/^\s*(\/\/|\*|\/\*)/.test(line)) return;
        // 只拦字面色值；`rgba(${r},${g},${b},${a})` 这类运行时拼装允许（颜色本身来自数据）
        if (/#[0-9a-fA-F]{3,8}\b|rgba?\(\s*[0-9]/.test(line)) {
          offenders.push(`${path.relative(sharedSrc, file)}:${idx + 1} ${line.trim()}`);
        }
      });
    }
    assert.deepEqual(offenders, [], `共享组件出现硬编码色值:\n${offenders.join('\n')}`);
  });
});

describe('应用层禁止消费未定义令牌', () => {
  // 2026-12-05：Agent 工作台曾大量使用 var(--ai-primary) / var(--ai-bg-elevated) 等
  // 从未声明的名字，浏览器静默丢弃整条样式，页面「看起来能跑」但配色与边框全部失效。
  // 这里把「引用的 --ai-* 必须有定义」变成守卫，按应用分批纳入（本批 @web/agent）。
  const stylesDir = path.join(sharedSrc, 'styles');
  const defined = new Set();
  (function collect(dir) {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const full = path.join(dir, entry.name);
      if (entry.isDirectory()) collect(full);
      else if (entry.name.endsWith('.css')) {
        for (const m of fs.readFileSync(full, 'utf8').matchAll(/(--ai-[a-zA-Z0-9_-]+)\s*:/g)) {
          defined.add(m[1]);
        }
      }
    }
  })(stylesDir);

  // 按应用分批纳入：B11-3 纳管 @web/agent，B11-4 起逐域追加。
  const GUARDED_APPS = ['agent', 'data-warehouse', 'kb', 'monitor', 'admin-api', 'admin-log', 'data-bi', 'ontology'];

  for (const app of GUARDED_APPS) {
    const appSrc = path.resolve(__dirname, `../../../apps/${app}/src`);

    it(`@web/${app} 引用的 --ai-* 变量都在 shared/styles 中有定义`, () => {
      const offenders = [];
      (function walk(dir) {
        for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
          const full = path.join(dir, entry.name);
          if (entry.isDirectory()) {
            walk(full);
            continue;
          }
          if (!/\.(vue|js|css)$/.test(entry.name)) continue;
          const lines = fs.readFileSync(full, 'utf8').split(/\r?\n/);
          lines.forEach((line, idx) => {
            if (/^\s*(\/\/|\*|\/\*)/.test(line)) return;
            for (const m of line.matchAll(/var\(\s*(--ai-[a-zA-Z0-9_-]+)/g)) {
              if (!defined.has(m[1])) {
                offenders.push(`${path.relative(appSrc, full)}:${idx + 1} ${m[1]}`);
              }
            }
          });
        }
      })(appSrc);
      assert.deepEqual(offenders, [], `引用了未定义令牌:\n${offenders.join('\n')}`);
    });
  }
});
