// @AI-GEN:2026-11-24 [FIX] by [Codex] vue_developer - 路径/方法/参数对齐 data-bi 后端真实契约（ADV-124）
// 依据：api/data-bi PanelController / TemplateController。含 ID 类参数的读端点全部为 POST + JSON body；
// /tree、/my-published、/home、/home-scope/list、/template/list 为契约豁免的 GET。
import request from '@web/shared/src/request'

// ── 驾驶舱 PanelController (/api/bi/panel) ──────────────────────────────
// GET /tree?keyword（按操作人可见性过滤，节点带 canEdit）
export function getPanelTree(keyword) {
  return request({ url: '/bi/panel/tree', method: 'get', params: { keyword }, processing: false })
}

// POST /detail body {id}
export function getPanelDetail(id) {
  return request({ url: '/bi/panel/detail', method: 'post', data: { id }, processing: false })
}

// GET /my-published（当前用户可见的已发布看板）
export function getMyPublishedPanels() {
  return request({ url: '/bi/panel/my-published', method: 'get', processing: false, silent: true })
}

// POST /published body {id}
export function getPublishedPanel(id) {
  return request({ url: '/bi/panel/published', method: 'post', data: { id }, processing: false })
}

// POST /published/chart-data body {panelId, chartId, customFilter}
export function getPublishedChartData(panelId, chartId, customFilter) {
  return request({ url: '/bi/panel/published/chart-data', method: 'post', data: { panelId, chartId, customFilter }, processing: false })
}

// POST /save body PanelRequest {name, pid, nodeType, panelStyle, panelData, status}
export function savePanel(data) {
  return request({ url: '/bi/panel/save', method: 'post', data, processing: false })
}

// POST /update body PanelRequest（id 在 body 内）
export function updatePanel(id, data) {
  return request({ url: '/bi/panel/update', method: 'post', data: { ...data, id }, processing: false })
}

// POST /rename body {id, name}（轻量改名，不重写画布大字段）
export function renamePanel(id, name) {
  return request({ url: '/bi/panel/rename', method: 'post', data: { id, name }, processing: false })
}

// POST /publish body PublishRequest {id, scope, targetUserIds, targetRoleIds, targetRoleGroupIds}
export function publishPanel(id, data = {}) {
  return request({ url: '/bi/panel/publish', method: 'post', data: { scope: 'ALL', ...data, id }, processing: false })
}

// POST /publish-info body {id}
export function getPanelPublishInfo(id) {
  return request({ url: '/bi/panel/publish-info', method: 'post', data: { id }, processing: false })
}

// POST /unpublish body {id}
export function unpublishPanel(id) {
  return request({ url: '/bi/panel/unpublish', method: 'post', data: { id }, processing: false })
}

// POST /delete body {id}
export function deletePanel(id) {
  return request({ url: '/bi/panel/delete', method: 'post', data: { id }, processing: false })
}

// GET /home（当前用户首页驾驶舱，可能为 null）
export function getHomePanel() {
  return request({ url: '/bi/panel/home', method: 'get', processing: false, silent: true })
}

// POST /set-home body {id}
export function setPanelHome(id) {
  return request({ url: '/bi/panel/set-home', method: 'post', data: { id }, processing: false })
}

// POST /set-default body {id}
export function setPanelDefault(id) {
  return request({ url: '/bi/panel/set-default', method: 'post', data: { id }, processing: false })
}

// POST /unset-default body {id}
export function unsetPanelDefault(id) {
  return request({ url: '/bi/panel/unset-default', method: 'post', data: { id }, processing: false })
}

// GET /home-scope/list
export function listHomeScopes() {
  return request({ url: '/bi/panel/home-scope/list', method: 'get', processing: false })
}

// POST /home-scope body {panelId, scopeType, scopeId, targetUserId}
export function setPanelHomeScope(panelId, data) {
  return request({ url: '/bi/panel/home-scope', method: 'post', data: { ...data, panelId }, processing: false })
}

// POST /home-scope/delete body {scopeType, scopeId}
export function deleteHomeScope(scopeType, scopeId) {
  return request({ url: '/bi/panel/home-scope/delete', method: 'post', data: { scopeType, scopeId }, processing: false })
}

// POST /export-template body {id}（zip 文件流）
export function exportPanelTemplate(id) {
  return request({ url: '/bi/panel/export-template', method: 'post', data: { id }, responseType: 'blob', timeout: 120000 })
}

// POST /link body LinkRequest {panelId, valid, enablePwd, pwd, expireDays}
export function getOrCreateLink(panelId, data = {}) {
  return request({ url: '/bi/panel/link', method: 'post', data: { ...data, panelId }, processing: false })
}

// POST /link/query body {panelId}
export function getLink(panelId) {
  return request({ url: '/bi/panel/link/query', method: 'post', data: { panelId }, processing: false })
}

// POST /share/list body {panelId}
export function getPanelShares(panelId) {
  return request({ url: '/bi/panel/share/list', method: 'post', data: { panelId }, processing: false })
}

// POST /share body ShareRequest {panelId, targetType, targetIds}
export function sharePanel(data) {
  return request({ url: '/bi/panel/share', method: 'post', data, processing: false })
}

// POST /share/delete body {id}
export function unsharePanel(id) {
  return request({ url: '/bi/panel/share/delete', method: 'post', data: { id }, processing: false })
}

// ── 模板 TemplateController (/api/bi/template) ──────────────────────────
// GET /list（契约豁免清单）
export function getTemplateList() {
  return request({ url: '/bi/template/list', method: 'get', processing: false })
}

// POST /detail body {id}
export function getTemplateDetail(id) {
  return request({ url: '/bi/template/detail', method: 'post', data: { id }, processing: false })
}

// POST /save body TemplateRequest（新增/更新同端点，更新时 body 带 id）
export function saveTemplate(data) {
  return request({ url: '/bi/template/save', method: 'post', data, processing: false })
}

// POST /import（multipart: file + category）
export function importTemplate(formData) {
  return request({ url: '/bi/template/import', method: 'post', data: formData, processing: false, timeout: 120000 })
}

// POST /use body {templateId, panelName, realName}
export function useTemplate(templateId, data = {}) {
  return request({ url: '/bi/template/use', method: 'post', data: { ...data, templateId }, processing: false })
}

// POST /usages body {id}（仅模板创建者可见，403 时静默隐藏）
export function getTemplateUsages(id) {
  return request({ url: '/bi/template/usages', method: 'post', data: { id }, processing: false, silent: true })
}

// POST /delete body {id}
export function deleteTemplate(id) {
  return request({ url: '/bi/template/delete', method: 'post', data: { id }, processing: false })
}

// POST /apply body {templateId, panelId}
export function applyTemplate(templateId, panelId) {
  return request({ url: '/bi/template/apply', method: 'post', data: { templateId, panelId }, processing: false })
}

