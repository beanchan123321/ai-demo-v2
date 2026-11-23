// @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 监控管理 API 封装（路径与请求方式对齐 V1 ai-admin/src/api/monitor/index.js，ADV-118）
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
  return request({ url: '/monitor/rule/toggle', method: 'post', data: { id, enabled }, processing: false })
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
  return request({ url: '/monitor/channel/toggle', method: 'post', data: { id, enabled }, processing: false })
}

export function testChannelConnection(id) {
  return request({ url: '/monitor/channel/test', method: 'post', data: { id }, processing: false })
}

/* ---------------- 通知历史 ---------------- */

export function getHistoryPage(params, config = {}) {
  return request({ url: '/monitor/history/page', method: 'post', data: params, ...config })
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
  return request({ url: '/monitor/alert-event/batch-delete', method: 'post', data: ids, processing: false })
}

export function exportAlertEvents(params) {
  return request({
    url: '/monitor/alert-event/export',
    method: 'post',
    data: params,
    processing: false,
    responseType: 'blob'
  })
}

export function getUnreadAlertEvents(limit = 20) {
  return request({ url: '/monitor/alert-event/unread', method: 'get', params: { limit }, silent: true })
}

export function markAlertEventRead(id) {
  return request({ url: '/monitor/alert-event/read', method: 'post', data: { id }, silent: true, processing: false })
}

/* ---------------- 执行记录 ---------------- */

export function getMonitorLogPage(params, config = {}) {
  return request({ url: '/monitor/log/page', method: 'post', data: params, processing: false, ...config })
}

/* ---------------- 表单选项（数据仓库 / 用户） ---------------- */

export function getDatasetPage(params, config = {}) {
  return request({ url: '/warehouse/dataset/page', method: 'get', params, silent: true, ...config })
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
