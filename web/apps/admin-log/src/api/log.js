// @AI-GEN:2026-11-23 [NEW] by [Codex] vue_developer - admin-log 日志接口封装：GET 分页查询走 params，详情按 V2 契约 POST + { id }
import request from '@web/shared/src/request'

/** 操作日志分页（GET + params） */
export function getOperationLogPage(params) {
  return request({ url: '/log/operation/page', method: 'get', params })
}

/** 操作日志详情：列表不返回 requestParams/errorMsg/requestId 大字段，按 id 取全量 */
export function getOperationLogDetail(id) {
  return request({ url: '/log/operation/detail', method: 'post', data: { id } })
}

/** 异常日志分页（GET + params） */
export function getExceptionLogPage(params) {
  return request({ url: '/log/exception/page', method: 'get', params })
}

/** 异常日志详情：按 id 取含 stackTrace 的全量字段 */
export function getExceptionLogDetail(id) {
  return request({ url: '/log/exception/detail', method: 'post', data: { id } })
}

/** 访问审计分页（GET + params） */
export function getAccessLogPage(params) {
  return request({ url: '/log/access/page', method: 'get', params })
}

/**
 * 导出用数据拉取：mock 未提供 /log/operation/export 端点，
 * 前端按当前筛选条件取一批记录后生成 CSV（只读查询，不写服务端）。
 */
export async function fetchOperationLogsForExport(params) {
  const res = await request({
    url: '/log/operation/page',
    method: 'get',
    params: { ...params, pageNum: 1, pageSize: 500 }
  })
  return res?.data?.records ?? []
}

/** 异常日志导出用数据拉取（与操作日志同口径，只读分页查询） */
export async function fetchExceptionLogsForExport(params) {
  const res = await request({
    url: '/log/exception/page',
    method: 'get',
    params: { ...params, pageNum: 1, pageSize: 500 }
  })
  return res?.data?.records ?? []
}

/** 访问审计导出用数据拉取（与操作日志同口径，只读分页查询） */
export async function fetchAccessLogsForExport(params) {
  const res = await request({
    url: '/log/access/page',
    method: 'get',
    params: { ...params, pageNum: 1, pageSize: 500 }
  })
  return res?.data?.records ?? []
}
