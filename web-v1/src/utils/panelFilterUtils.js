// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S6594 match 改 RegExp.exec（语义不变）
//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
/**
 * 面板过滤组件的纯函数工具 —— 编辑器与查看页（ViewPanel）共用，
 * 保证「发布/分享页默认口径 = 编辑器打开时默认值应用后的口径」。
 *
 * 过滤条件构建语义与 Editor.buildPanelFiltersForDataset 一致：
 * - daterange → [{originName >= 起 00:00:00}, {originName < 止+1天 00:00:00}]（左闭右开）
 * - 其他     → [{originName = value}]
 */

/** 日期快捷预设（today/week/month/quarter/year）→ [起 yyyy-MM-dd, 止 yyyy-MM-dd] */
export const resolveDatePreset = key => {
  if (!key || typeof key !== 'string') return null;
  const fmt = d =>
    `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  const now = new Date();
  const day = 24 * 3600 * 1000;
  if (key === 'today') {
    const t = fmt(now);
    return [t, t];
  }
  if (key === 'week') {
    const start = new Date(now);
    start.setHours(0, 0, 0, 0);
    const dow = (start.getDay() + 6) % 7;
    start.setTime(start.getTime() - dow * day);
    return [fmt(start), fmt(new Date(start.getTime() + 6 * day))];
  }
  if (key === 'month') {
    return [
      fmt(new Date(now.getFullYear(), now.getMonth(), 1)),
      fmt(new Date(now.getFullYear(), now.getMonth() + 1, 0))
    ];
  }
  if (key === 'quarter') {
    const qm = Math.floor(now.getMonth() / 3) * 3;
    return [fmt(new Date(now.getFullYear(), qm, 1)), fmt(new Date(now.getFullYear(), qm + 3, 0))];
  }
  if (key === 'year') return [`${now.getFullYear()}-01-01`, `${now.getFullYear()}-12-31`];
  return null;
};

export const toFilterDate = value => {
  if (value instanceof Date && !Number.isNaN(value.getTime())) {
    const year = value.getFullYear();
    const month = String(value.getMonth() + 1).padStart(2, '0');
    const day = String(value.getDate()).padStart(2, '0');
    return `${year}-${month}-${day}`;
  }
  const match = /^(\d{4}-\d{2}-\d{2})/.exec(String(value || ''));
  return match ? match[1] : null;
};

export const nextFilterDate = value => {
  const parts = value.split('-').map(Number);
  if (parts.length !== 3 || parts.some(Number.isNaN)) return null;
  const date = new Date(Date.UTC(parts[0], parts[1] - 1, parts[2] + 1));
  return `${date.getUTCFullYear()}-${String(date.getUTCMonth() + 1).padStart(2, '0')}-${String(date.getUTCDate()).padStart(2, '0')}`;
};

/**
 * 按过滤组件默认值初始化过滤值表 { [filterId]: value }。
 * daterange 默认值兼容 JSON 数组与日期快捷预设两种存法，与 Editor.loadPanelOptions 一致。
 */
export const initFilterValues = filters => {
  const values = {};
  (filters || []).forEach(f => {
    if (f.filterType === 'daterange') {
      let value;
      try {
        const parsed = f.defaultValue ? JSON.parse(f.defaultValue) : undefined;
        value = Array.isArray(parsed) ? parsed : resolveDatePreset(parsed) || undefined;
      } catch {
        value = resolveDatePreset(f.defaultValue) || undefined;
      }
      values[f.id] = value;
    } else if (f.defaultValue !== undefined && f.defaultValue !== null && f.defaultValue !== '') {
      values[f.id] = f.defaultValue;
    }
  });
  return values;
};

export const hasFilterValue = (flt, filterValues) => {
  const value = filterValues?.[flt.id];
  if (flt.filterType === 'daterange') {
    return Array.isArray(value) && value.length === 2 && value[0] && value[1];
  }
  return value !== undefined && value !== null && value !== '';
};

/** 单个过滤组件 → customFilter 条件数组（daterange 产出左闭右开的一对条件） */
export const buildFilterConditions = (flt, value) => {
  if (flt.filterType === 'daterange') {
    const start = toFilterDate(value?.[0]);
    const end = toFilterDate(value?.[1]);
    const endExclusive = end && nextFilterDate(end);
    if (!start || !endExclusive) return [];
    return [
      { originName: flt.fieldName, operator: '>=', value: `${start} 00:00:00` },
      { originName: flt.fieldName, operator: '<', value: `${endExclusive} 00:00:00` }
    ];
  }
  return [{ originName: flt.fieldName, operator: '=', value }];
};

/** 数据集维度的面板过滤条件（过滤组件按 datasetId 匹配后合并） */
export const buildFiltersForDataset = (filters, filterValues, datasetId) => {
  const result = [];
  (filters || []).forEach(flt => {
    if (!hasFilterValue(flt, filterValues) || String(flt.datasetId) !== String(datasetId)) return;
    result.push(...buildFilterConditions(flt, filterValues[flt.id]));
  });
  return result;
};

/**
 * 图表查询用合并过滤：图表自身 customFilter（JSON 字符串）+ 面板过滤条件。
 * 返回 undefined 表示无任何过滤（不传参），数组顺序 = [图表自身, 面板]。
 */
export const mergeChartCustomFilter = (chartCustomFilterJson, panelConditions) => {
  let baseFilter = [];
  if (chartCustomFilterJson) {
    try {
      const parsed = JSON.parse(chartCustomFilterJson);
      baseFilter = Array.isArray(parsed) ? parsed : [];
    } catch {
      baseFilter = [];
    }
  }
  const all = [...baseFilter, ...(panelConditions || [])];
  return all.length > 0 ? JSON.stringify(all) : undefined;
};
