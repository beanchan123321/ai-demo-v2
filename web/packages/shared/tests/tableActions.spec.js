import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { computeTableActionLayout } from '../src/utils/tableActions.js';

function action(label, options = {}) {
  return { label, ...options };
}

describe('computeTableActionLayout', () => {
  it('窄屏仅外露 1 个动作', () => {
    const result = computeTableActionLayout([
      action('详情', { priority: 3 }),
      action('编辑', { priority: 2 }),
      action('删除', { priority: 1, danger: true })
    ], { viewportWidth: 1279 });
    assert.deepEqual(result.visible.map(item => item.label), ['详情']);
    assert.equal(result.hasMenu, true);
  });

  it('中屏外露 2 个动作', () => {
    const result = computeTableActionLayout([
      action('详情', { priority: 3 }),
      action('编辑', { priority: 2 }),
      action('删除', { priority: 1, danger: true })
    ], { viewportWidth: 1440 });
    assert.deepEqual(result.visible.map(item => item.label), ['详情', '编辑']);
    assert.equal(result.hasMenu, true);
  });

  it('大屏外露 3 个动作', () => {
    const result = computeTableActionLayout([
      action('详情', { priority: 3 }),
      action('编辑', { priority: 2 }),
      action('审核', { priority: 1 }),
      action('删除', { priority: 0, danger: true })
    ], { viewportWidth: 1920 });
    assert.deepEqual(result.visible.map(item => item.label), ['详情', '编辑', '审核']);
    assert.equal(result.hasMenu, true);
  });

  it('高危动作在动作数大于 2 时沉底', () => {
    const result = computeTableActionLayout([
      action('详情', { priority: 3 }),
      action('编辑', { priority: 2 }),
      action('删除', { priority: 1, danger: true })
    ], { viewportWidth: 1920, maxVisible: 2 });
    assert.deepEqual(result.visible.map(item => item.label), ['详情', '编辑']);
    assert.deepEqual(result.menu.map(item => item.label), ['删除']);
    assert.equal(result.menuGroups.at(-1).key, 'danger');
  });

  it('动作数不超过 2 且槽位足够时高危动作可外露', () => {
    const result = computeTableActionLayout([
      action('编辑', { priority: 2 }),
      action('删除', { priority: 1, danger: true })
    ], { viewportWidth: 1920 });
    assert.deepEqual(result.visible.map(item => item.label), ['编辑', '删除']);
    assert.equal(result.hasMenu, false);
  });

  it('仅剩 1 个非高危动作时不再折叠', () => {
    const result = computeTableActionLayout([
      action('详情', { priority: 3 }),
      action('编辑', { priority: 2 })
    ], { viewportWidth: 1280 });
    assert.deepEqual(result.visible.map(item => item.label), ['详情', '编辑']);
    assert.equal(result.hasMenu, false);
  });

  it('权限过滤后隐藏空下拉菜单', () => {
    const result = computeTableActionLayout([
      action('详情', { priority: 3 }),
      action('编辑', { priority: 2 }),
      action('删除', { priority: 1, danger: true, permission: 'system:delete' })
    ], {
      viewportWidth: 1920,
      maxVisible: 2,
      canUse: () => false
    });
    assert.deepEqual(result.visible.map(item => item.label), ['详情', '编辑']);
    assert.equal(result.hasMenu, false);
  });
});
