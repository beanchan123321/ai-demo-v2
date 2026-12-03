import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  computeTableActionLayout,
  computeActionColumnWidth,
  computeTableActionColumnWidth
} from '../src/utils/tableActions.js';

function action(label, options = {}) {
  return { label, ...options };
}

describe('computeTableActionLayout', () => {
  it('窄屏最多外露 2 个动作，超出折叠进更多', () => {
    const result = computeTableActionLayout([
      action('详情', { priority: 3 }),
      action('编辑', { priority: 2 }),
      action('删除', { priority: 1, danger: true })
    ], { viewportWidth: 1279 });
    assert.deepEqual(result.visible.map(item => item.label), ['详情', '编辑']);
    assert.equal(result.hasMenu, true);
  });

  it('常规桌面外露最多 3 个动作（含删除）', () => {
    const result = computeTableActionLayout([
      action('详情', { priority: 3 }),
      action('编辑', { priority: 2 }),
      action('删除', { priority: 1, danger: true })
    ], { viewportWidth: 1440 });
    assert.deepEqual(result.visible.map(item => item.label), ['详情', '编辑', '删除']);
    assert.equal(result.hasMenu, false);
  });

  it('超出 3 个动作时，最多外露 3 个，其余沉入更多下拉', () => {
    const result = computeTableActionLayout([
      action('详情', { priority: 3 }),
      action('编辑', { priority: 2 }),
      action('审核', { priority: 1 }),
      action('删除', { priority: 0, danger: true })
    ], { viewportWidth: 1920 });
    assert.deepEqual(result.visible.map(item => item.label), ['详情', '编辑', '审核']);
    assert.equal(result.hasMenu, true);
    assert.deepEqual(result.menu.map(item => item.label), ['删除']);
  });

  it('高危动作在超出限制时沉底更多菜单', () => {
    const result = computeTableActionLayout([
      action('详情', { priority: 3 }),
      action('编辑', { priority: 2 }),
      action('删除', { priority: 1, danger: true })
    ], { viewportWidth: 1920, maxVisible: 2 });
    assert.deepEqual(result.visible.map(item => item.label), ['详情', '编辑']);
    assert.deepEqual(result.menu.map(item => item.label), ['删除']);
    assert.equal(result.menuGroups.at(-1).key, 'danger');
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

  it('按按钮文字长度与图标动态计算列宽', () => {
    const twoShort = computeActionColumnWidth([
      action('编辑', { icon: 'Edit' }),
      action('删除', { icon: 'Delete', danger: true })
    ], { viewportWidth: 1440 });
    const threeLongWithMore = computeActionColumnWidth([
      action('查看明细', { icon: 'View', priority: 4 }),
      action('发布API', { icon: 'Promotion', priority: 3 }),
      action('权限配置', { icon: 'Key', priority: 2 }),
      action('删除', { icon: 'Delete', danger: true, priority: 1 })
    ], { viewportWidth: 1440 });
    assert.ok(twoShort >= 150 && twoShort <= 185, `twoShort=${twoShort}`);
    assert.ok(threeLongWithMore > twoShort && threeLongWithMore <= 340, `threeLongWithMore=${threeLongWithMore}`);
  });

  it('按整页行数据取最大操作列宽度', () => {
    const rows = [{ id: 1, canEdit: false }, { id: 2, canEdit: true }];
    const width = computeTableActionColumnWidth(
      rows,
      row => (row.canEdit
        ? [action('详情'), action('编辑'), action('删除', { danger: true })]
        : [action('详情')]),
      { viewportWidth: 1440 }
    );
    assert.ok(width >= 160);
  });
});
