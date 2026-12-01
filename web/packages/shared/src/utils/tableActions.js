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
    if (viewportWidth < 1280) return 1;
    if (viewportWidth >= 1600) return 3;
    return 2;
  }
  const value = Number(maxVisible);
  if (!Number.isFinite(value)) return resolveSlots('auto', viewportWidth);
  return Math.min(4, Math.max(1, Math.floor(value)));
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
    && usable.length <= 2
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
