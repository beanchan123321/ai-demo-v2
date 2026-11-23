// @AI-GEN:2026-11-23 [NEW] by [Codex] vue_developer - 数据分析微应用 BI 接口封装（分页 GET 用 params，写操作 POST + body）
import request from '@web/shared/src/request'

// 驾驶舱分页：GET /bi/panel/page?pageNum&pageSize&keyword&status&folder
export function getPanelPage(params) {
  return request({ url: '/bi/panel/page', method: 'get', params })
}

// 模板分页：GET /bi/template/page?pageNum&pageSize&keyword&category
export function getTemplatePage(params) {
  return request({ url: '/bi/template/page', method: 'get', params })
}

// 以下写操作统一 POST + { id } 口径；silent 由页面自行给出可读反馈
export function savePanel(data) {
  return request({ url: '/bi/panel/save', method: 'post', data, silent: true })
}

export function updatePanel(data) {
  return request({ url: '/bi/panel/update', method: 'post', data, silent: true })
}

export function publishPanel(id) {
  return request({ url: '/bi/panel/publish', method: 'post', data: { id }, silent: true })
}

export function deletePanel(id) {
  return request({ url: '/bi/panel/delete', method: 'post', data: { id }, silent: true })
}

export function saveTemplate(data) {
  return request({ url: '/bi/template/save', method: 'post', data, silent: true })
}

export function updateTemplate(data) {
  return request({ url: '/bi/template/update', method: 'post', data, silent: true })
}

export function deleteTemplate(id) {
  return request({ url: '/bi/template/delete', method: 'post', data: { id }, silent: true })
}

export function useTemplate(id, panelName) {
  return request({ url: '/bi/template/use', method: 'post', data: { id, panelName }, silent: true })
}
