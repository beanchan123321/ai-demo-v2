import { hasPermission } from './permission.js';

function groupRank(key) {
  const rank = { flow: 0, manage: 1, danger: 3 };
  return rank[key] ?? 2;
}

function actionPriority(item) {
  const value = Number(item?.priority);
  return Number.isFinite(value) ? value : 0;
}

function sortActions(items) {
  return items
    .map((item, index) => ({ item, index }))
    .sort((a, b) => {
      const diff = actionPriority(b.item) - actionPriority(a.item);
      return diff !== 0 ? diff : a.index - b.index;
    })
    .map(entry => entry.item);
}

function canUse(item) {
  if (typeof item?.canUse === 'function') return item.canUse(item);
  if (!item?.permission) return true;
  return hasPermission(item.permission);
}

function resolveSlots(maxVisible, viewportWidth) {
  if (maxVisible === 'auto') {
    if (viewportWidth < 1280) return 2;
    return 3;
  }
  const value = Number(maxVisible);
  if (!Number.isFinite(value)) return resolveSlots('auto', viewportWidth);
  return Math.min(3, Math.max(1, Math.floor(value)));
}

function groupOverflow(items) {
  const groups = new Map();
  items.forEach((item, index) => {
    const key = item.danger ? 'danger' : item.group || 'manage';
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push({ ...item, index });
  });
  return [...groups.entries()]
    .sort((a, b) => groupRank(a[0]) - groupRank(b[0]))
    .map(([key, groupedItems]) => ({ key, items: groupedItems }));
}

/**
 * 表格操作列 Priority+ 自适应布局计算。
 *
 * @param {Array<Object>} actions
 * @param {{
 *   viewportWidth?: number,
 *   maxVisible?: number | 'auto'
 * }} options
 * @returns {{
 *   visible: Array<Object>,
 *   menu: Array<Object>,
 *   menuGroups: Array<{ key: string, items: Array<Object> }>,
 *   hasMenu: boolean,
 *   slots: number
 * }}
 */
export function computeTableActionLayout(actions, {
  viewportWidth = 1280,
  maxVisible = 'auto'
} = {}) {
  const source = Array.isArray(actions) ? actions : [];
  const usable = source.filter(item => item?.visible !== false && canUse(item));
  const normal = sortActions(usable.filter(item => !item.danger));
  const danger = sortActions(usable.filter(item => item.danger === true));
  const slots = resolveSlots(maxVisible, viewportWidth);
  const visible = [];
  const overflow = [];
  const dangerExposed = danger.length > 0
    && usable.length <= 3
    && slots >= usable.length;

  if (dangerExposed) {
    visible.push(...normal, ...danger);
  } else {
    visible.push(...normal.slice(0, slots));
    overflow.push(...normal.slice(slots), ...danger);
  }

  if (overflow.length === 1 && !overflow[0].danger) {
    visible.push(overflow.shift());
  }

  return {
    visible,
    menu: overflow,
    menuGroups: groupOverflow(overflow),
    hasMenu: overflow.length > 0,
    slots
  };
}

function estimateLabelWidth(label) {
  let px = 0;
  for (const ch of String(label || '')) {
    // 非 Latin-1 字符按全角估算（原正则 [^\x00-\xff]，等价判断且避免控制字符正则）
    px += (ch.codePointAt(0) ?? 0) > 0xff ? 13.5 : 8;
  }
  return Math.ceil(px);
}

function resolveOptions(options = {}) {
  if (options.viewportWidth !== undefined) return options;
  const viewportWidth = typeof window !== 'undefined' && Number.isFinite(window.innerWidth)
    ? window.innerWidth
    : 1280;
  return { ...options, viewportWidth };
}

/**
 * 按可见操作按钮字数与图标动态计算操作列宽度，避免列宽过大或过窄。
 *
 * @param {Array<Object>} actions
 * @param {{ viewportWidth?: number, maxVisible?: number | 'auto' }} [options]
 * @returns {number}
 */
export function computeActionColumnWidth(actions, options = {}) {
  const layout = computeTableActionLayout(actions, resolveOptions(options));
  if (layout.visible.length === 0 && !layout.hasMenu) return 88;
  let width = 28; // 单元格左右内边距
  layout.visible.forEach((item, idx) => {
    width += estimateLabelWidth(item?.label) + (item?.icon ? 20 : 0) + 18;
    if (idx > 0) width += 6;
  });
  if (layout.hasMenu) {
    width += (layout.visible.length > 0 ? 6 : 0) + 52;
  }
  return Math.max(88, Math.min(340, Math.ceil(width)));
}

/**
 * 按当前表格行集合动态计算整列操作列的最大合适宽度。
 *
 * @param {Array<Object>} rows
 * @param {(row: Object) => Array<Object>} getActions
 * @param {{ viewportWidth?: number, maxVisible?: number | 'auto', emptyWidth?: number }} [options]
 * @returns {number}
 */
export function computeTableActionColumnWidth(rows, getActions, options = {}) {
  const list = Array.isArray(rows) ? rows : [];
  if (list.length === 0) return options.emptyWidth ?? 140;
  let maxWidth = 88;
  for (const row of list) {
    const actions = typeof getActions === 'function' ? getActions(row) : [];
    const w = computeActionColumnWidth(actions, options);
    if (w > maxWidth) maxWidth = w;
  }
  return maxWidth;
}
