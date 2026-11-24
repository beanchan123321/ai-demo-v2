// @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 监控管理 API 封装（路径与请求方式对齐 V1 ai-admin/src/api/monitor/index.js，ADV-118）
// @AI-GEN:2026-11-24 [MOD] by [Codex] vue_developer - 逐条对齐 monitor-service 契约：toggle 传 Boolean、导出 List<Long> + Content-Disposition、补 read-all/history detail、dataset page 走 /list（ADV-127）
// 统一使用 @web/shared request；页面不拼域名、不直连 axios。写操作与行内动作传 processing:false，由触发按钮自身 loading 承担反馈。
import request from '@web/shared/src/request'

/* ---------------- 监控规则 ---------------- */

export function getRulePage(params, config = {}) {
  return request({ url: '/monitor/rule/page', method: 'post', data: params, ...config })
}

export function createRule(data) {
  return request({ url: '/monitor/rule', method: 'post', data, processing: false })
}

export function updateRule(id, data) {
  return request({ url: '/monitor/rule/update', method: 'post', data: { ...data, id }, processing: false })
}

export function deleteRule(id) {
  return request({ url: '/monitor/rule/delete', method: 'post', data: { id }, processing: false })
}

export function executeRule(id) {
  return request({ url: '/monitor/rule/execute', method: 'post', data: { id }, processing: false })
}

export function toggleRule(id, enabled) {
  // ToggleRequest.enabled 为 Boolean（0/1 依赖 Jackson 强转，按契约直接传布尔）
  return request({ url: '/monitor/rule/toggle', method: 'post', data: { id, enabled: Boolean(enabled) }, processing: false })
}

export function resetRuleNotificationCount(id) {
  return request({ url: '/monitor/rule/reset-notification-count', method: 'post', data: { id }, processing: false })
}

/* ---------------- 通知渠道 ---------------- */

export function getChannelPage(params, config = {}) {
  return request({ url: '/monitor/channel/page', method: 'post', data: params, processing: false, ...config })
}

export function createChannel(data) {
  return request({ url: '/monitor/channel', method: 'post', data, processing: false })
}

export function updateChannel(id, data) {
  return request({ url: '/monitor/channel/update', method: 'post', data: { ...data, id }, processing: false })
}

export function deleteChannel(id) {
  return request({ url: '/monitor/channel/delete', method: 'post', data: { id }, processing: false })
}

export function toggleChannel(id, enabled) {
  return request({ url: '/monitor/channel/toggle', method: 'post', data: { id, enabled: Boolean(enabled) }, processing: false })
}

export function testChannelConnection(id) {
  return request({ url: '/monitor/channel/test', method: 'post', data: { id }, processing: false })
}

/* ---------------- 通知历史 ---------------- */

export function getHistoryPage(params, config = {}) {
  return request({ url: '/monitor/history/page', method: 'post', data: params, ...config })
}

export function getHistoryDetail(id) {
  return request({ url: '/monitor/history/detail', method: 'post', data: { id }, processing: false })
}

/* ---------------- 告警事件 ---------------- */

// V1 保留 GET 豁免：alert-event/page 无 ID 类参数
export function getAlertEventPage(params, config = {}) {
  return request({ url: '/monitor/alert-event/page', method: 'get', params, ...config })
}

export function getAlertEventDetail(id, config = {}) {
  return request({ url: '/monitor/alert-event/detail', method: 'post', data: { id }, ...config })
}

export function deleteAlertEvent(id) {
  return request({ url: '/monitor/alert-event/delete', method: 'post', data: { id }, processing: false })
}

export function batchDeleteAlertEvents(ids) {
  // Controller 入参为 @RequestBody List<Long>，必须传数组而非逗号字符串
  return request({ url: '/monitor/alert-event/batch-delete', method: 'post', data: ids.map(Number), processing: false })
}

/** 从 Content-Disposition 解析文件名（优先 RFC 5987 的 filename*） */
function filenameFromDisposition(disposition = '') {
  if (!disposition) return ''
  const utf8 = /filename\*=UTF-8''([^;]+)/i.exec(disposition)
  if (utf8) {
    try {
      return decodeURIComponent(utf8[1].trim())
    } catch {
      return utf8[1].trim()
    }
  }
  const plain = /filename="?([^";]+)"?/i.exec(disposition)
  return plain ? plain[1].trim() : ''
}

/**
 * 导出告警事件：POST body AlertEventExportSo { ids:List<Long>, keyword, alertType, alertLevel, siteRead }。
 * 共享请求层对 Blob 直接返回 body，这里用 transformResponse 一并带回 Content-Disposition 供下载命名。
 */
export async function exportAlertEvents(params) {
  const [blob, disposition] = await request({
    url: '/monitor/alert-event/export',
    method: 'post',
    data: params,
    processing: false,
    responseType: 'blob',
    transformResponse: [(data, headers) => [data, headers?.['content-disposition'] || headers?.get?.('content-disposition') || '']]
  })
  // 导出接口失败时后端可能回 JSON（HTTP 200 + 业务码），responseType=blob 会把它当文件，这里拦下来
  if (blob?.type?.includes('application/json')) {
    const text = await blob.text()
    let message = '导出失败，请稍后重试'
    try {
      message = JSON.parse(text)?.message || message
    } catch {
      /* 非 JSON 保持默认文案 */
    }
    throw new Error(message)
  }
  return { blob, filename: filenameFromDisposition(disposition) }
}

export function getUnreadAlertEvents(limit = 20) {
  return request({ url: '/monitor/alert-event/unread', method: 'get', params: { limit }, silent: true })
}

export function markAlertEventRead(id) {
  return request({ url: '/monitor/alert-event/read', method: 'post', data: { id }, processing: false })
}

export function markAllAlertEventsRead() {
  return request({ url: '/monitor/alert-event/read-all', method: 'post', processing: false })
}

/* ---------------- 执行记录 ---------------- */

export function getMonitorLogPage(params, config = {}) {
  return request({ url: '/monitor/log/page', method: 'post', data: params, processing: false, ...config })
}

/* ---------------- 表单选项（数据仓库 / 用户） ---------------- */

export function getDatasetPage(params, config = {}) {
  // data-warehouse 实际端点：POST /warehouse/dataset/list（DatasetPageQuery），无 /page
  return request({ url: '/warehouse/dataset/list', method: 'post', data: params, processing: false, silent: true, ...config })
}

export function getDatasetFields(datasetId) {
  return request({ url: '/warehouse/dataset/fields', method: 'post', data: { tableId: datasetId }, processing: false, silent: true })
}

export function getUserPage(params, config = {}) {
  return request({ url: '/admin/user/page', method: 'post', data: params, silent: true, ...config })
}

/** 逐页拉取全部选项（V1 fetchAllPages 等价实现），失败由调用方降级 */
export async function fetchAllPages(fetcher, pageSize = 200) {
  const records = []
  let pageNum = 1
  for (let guard = 0; guard < 20; guard += 1) {
    const res = await fetcher({ pageNum, pageSize })
    const data = res?.data ?? res ?? {}
    const rows = data.records ?? data.list ?? []
    records.push(...rows)
    const total = Number(data.total ?? records.length)
    if (!rows.length || records.length >= total) break
    pageNum += 1
  }
  return { records }
}
