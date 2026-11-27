// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S6582 判空调用改可选链（语义不变）
//@AI-GEN:2026-11-10 [NEW] by [GLM] ZR（跨面板联动过滤器统一存取：修复 Editor 写裸数组/消费方按对象解构导致联动从未生效的格式断裂）
/**
 * 跨面板联动过滤器的 sessionStorage 统一存取，供编辑器与查看页共用。
 *
 * 存储格式：{ filters: [{ sourceField, targetField, filterValue }], timestamp }
 * 读取为一次性消费（取出即删除），5 分钟内有效；兼容历史裸数组格式。
 */
const KEY = 'pendingLinkageFilter';
const MAX_AGE_MS = 5 * 60 * 1000;

export const savePendingLinkageFilters = filters => {
  try {
    sessionStorage.setItem(KEY, JSON.stringify({ filters, timestamp: Date.now() }));
  } catch {
    /* sessionStorage 不可用时跨面板联动静默降级 */
  }
};

export const takePendingLinkageFilters = () => {
  try {
    const raw = sessionStorage.getItem(KEY);
    if (!raw) return [];
    sessionStorage.removeItem(KEY);
    const parsed = JSON.parse(raw);
    const legacy = Array.isArray(parsed);
    const filters = legacy ? parsed : parsed.filters;
    const timestamp = legacy ? parsed[0]?.timestamp || 0 : parsed.timestamp || 0;
    if (!Array.isArray(filters) || Date.now() - timestamp > MAX_AGE_MS) return [];
    return filters
      .filter(f => f?.filterValue != null && f.filterValue !== '' && (f.targetField || f.sourceField))
      .map(f => ({
        sourceField: f.sourceField || '',
        targetField: f.targetField || f.sourceField,
        filterValue: String(f.filterValue)
      }));
  } catch {
    return [];
  }
};

/**
 * 图表维度轴（xAxis JSON，元素可能是 JSON 字符串）是否包含指定字段。
 * 跨面板联动过滤器按此规则决定落到哪些图表（targetField 需为图表的维度字段）。
 */
export const chartHasDimField = (chart, fieldName) => {
  if (!fieldName) return false;
  try {
    const arr = JSON.parse(chart?.xAxis || '[]');
    return arr.some(item => {
      const o = typeof item === 'string' ? JSON.parse(item) : item;
      if (!o) return false;
      return o.originName ? o.originName === fieldName : o.name === fieldName;
    });
  } catch {
    return false;
  }
};
