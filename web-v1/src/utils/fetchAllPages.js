//@AI-GEN:2026-11-13 [NEW] by [GLM] ZCH 全量分页拉取
/**
 * 逐页拉取接口直到取完。
 *
 * 背景：后端分页接口普遍有硬上限（data-warehouse 数据集 200、admin-api 用户 500），
 * 前端下拉框用 `pageSize: 1000` 一次拉取会被静默截断，数据量超过上限后选项缺失。
 * 所有"取全量做下拉/候选"的调用应使用本工具，按后端可接受的分页大小循环取完。
 *
 * @param {(params: {pageNum: number, pageSize: number}) => Promise<any>} fetcher 分页接口函数
 * @param {object} [options]
 * @param {number} [options.pageSize=200] 单页大小（取后端钳制上限内）
 * @param {number} [options.maxPages=50] 最大页数，防止接口异常时无限循环
 * @param {object} [options.params={}] 附加查询参数（关键字/筛选条件等）
 * @returns {Promise<{records: Array, total: number}>}
 */
export async function fetchAllPages(fetcher, { pageSize = 200, maxPages = 50, params = {} } = {}) {
  const records = [];
  let total = 0;
  for (let pageNum = 1; pageNum <= maxPages; pageNum++) {
    const res = await fetcher({ ...params, pageNum, pageSize });
    const data = res?.data ?? res;
    // 兼容 PageResult(records/list/total)、直接数组、以及 {data: PageResult} 三种返回形状
    const batch = Array.isArray(data) ? data : data?.records || data?.list || [];
    if (pageNum === 1) {
      total = Number(data?.total ?? data?.totalCount ?? data?.totalElements ?? batch.length) || batch.length;
    }
    if (batch.length === 0) break;
    records.push(...batch);
    if (batch.length < pageSize) break;
    if (total > 0 && records.length >= total) break;
  }
  return { records, total: total || records.length };
}

export default fetchAllPages;
