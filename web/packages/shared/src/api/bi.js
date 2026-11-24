//  的触发点 :loading 后加 processing:false；调用点补 loading 见对应 views 文件 PRG-08 标签）
//  函数签名不变、调用点零改动；getLink/getPanelShares 因既有 POST /link、/share 占用同路径改径 /link/query、/share/list；
//  exportPanelTemplate blob 下载同翻转（POST body）；后端无前端调用方的 panel/refs/by-dataset、favorite/check 无对应函数，跳过
import request from '../utils/request';

/**
 * BI 大屏/图表/模板/链接/分享 API
 * 后端 Controller: /api/bi/*
 * 前端 baseURL 已设为 /api，所以路径省略 /api 前缀
 * 路径参数改造：GET 改用 params，POST 改用 data 请求体传递
 */

// ── 大屏管理 ─────────────────────────────────────

export function getPanelTree(keyword) {
  return request({ url: '/bi/panel/tree', method: 'get', params: { keyword } });
}

export function getPanelById(id) {
  return request({ url: '/bi/panel/detail', method: 'post', data: { id }, processing: false });
}

export function getMyPublishedPanels() {
  return request({ url: '/bi/panel/my-published', silent: true, method: 'get' });
}

export function getPublishedPanel(id) {
  return request({ url: '/bi/panel/published', method: 'post', data: { id }, processing: false });
}

export function getPublishedChartData(panelId, chartId, customFilter) {
  return request({ url: '/bi/panel/published/chart-data', method: 'post', data: { panelId, chartId, customFilter } });
}

export function publishedChartDrill(panelId, chartId, data) {
  return request({ url: '/bi/panel/published/chart-data/drill', method: 'post', data: { ...data, panelId, chartId } });
}

export function linkedChartDrill(linkId, chartId, data, pwd) {
  return request({ url: '/bi/panel/view/chart-data/drill', method: 'post', data: { ...data, linkId, chartId, pwd } });
}

// PRG-08 新建弹窗「创建」按钮自带转圈（creating），豁免全局遮罩
export function savePanel(data) {
  return request({ url: '/bi/panel/save', method: 'post', data, processing: false });
}

// PRG-08 编辑器「保存」/详情弹窗「更新快照」按钮自带转圈（saving/snapshotting），豁免全局遮罩
export function updatePanel(id, data) {
  return request({ url: '/bi/panel/update', method: 'post', data: { ...data, id }, processing: false });
}

// 轻量改名（body: {id, name}）：只更新名称字段，不携带画布大字段
// PRG-08 编辑器顶栏改名确认自带转圈（renamingSaving），豁免全局遮罩
export function renamePanel(id, data) {
  return request({ url: '/bi/panel/rename', method: 'post', data: { id, ...data }, processing: false });
}

// PRG-08 列表卡片下拉/详情弹窗「删除」触发点自带局部 loading（卡片遮罩/按钮转圈），豁免全局遮罩
export function deletePanel(id) {
  return request({ url: '/bi/panel/delete', method: 'post', data: { id }, processing: false });
}

// PRG-08 发布弹窗「确认发布」按钮自带转圈（publishing），豁免全局遮罩
export function publishPanel(id, data) {
  return request({ url: '/bi/panel/publish', method: 'post', data: { ...data, id }, processing: false });
}

export function getPanelPublishInfo(id) {
  return request({ url: '/bi/panel/publish-info', method: 'post', data: { id }, processing: false });
}

export function unpublishPanel(id) {
  // PRG-08 列表卡片下拉「取消发布」触发点自带卡片局部 loading，豁免全局遮罩
  return request({ url: '/bi/panel/unpublish', method: 'post', data: { id }, processing: false });
}

// ── 首页驾驶舱───────────────

// 查询当前用户的首页驾驶舱（个人 > 角色组 > 全局 三级解析；无则 data 为 null）
export function getHomePanel() {
  return request({ url: '/bi/panel/home', silent: true, method: 'get' });
}

// 设为全局系统首页（清旧标记再置位，要求已发布）
// PRG-08 当前无前端调用方（全局首页入口已并入作用域设置），保守豁免防复用时漏配
export function setPanelHome(id) {
  return request({ url: '/bi/panel/set-home', method: 'post', data: { id }, processing: false });
}

// 按作用域设置首页驾驶舱：data = { scopeType: 'GLOBAL'|'ROLE_GROUP'|'USER', scopeId? }
// PRG-08 各调用点（设为首页弹窗/详情弹窗/顶栏驾驶舱弹窗/角色组首页/用户创建/首页「设为首页」按钮）触发点自带转圈，
// 豁免全局遮罩
export function setPanelHomeScope(id, data) {
  return request({ url: '/bi/panel/home-scope', method: 'post', data: { ...data, panelId: id }, processing: false });
}

// PRG-08 卡片下拉/详情弹窗「设为系统内置」触发点自带局部 loading，豁免全局遮罩
export function setPanelDefault(id) {
  return request({ url: '/bi/panel/set-default', method: 'post', data: { id }, processing: false });
}

// PRG-08 卡片下拉/详情弹窗「取消系统内置」触发点自带局部 loading，豁免全局遮罩
export function unsetPanelDefault(id) {
  return request({ url: '/bi/panel/unset-default', method: 'post', data: { id }, processing: false });
}

// 查询全部首页作用域绑定
export function listHomeScopes() {
  return request({ url: '/bi/panel/home-scope/list', method: 'get' });
}

// 解除作用域首页绑定（USER 仅允许本人）
// PRG-08 各调用点（详情弹窗/顶栏驾驶舱弹窗/角色组解除/卡片下拉「取消我的首页」）触发点自带局部 loading，豁免全局遮罩
export function deleteHomeScope(scopeType, scopeId) {
  return request({ url: '/bi/panel/home-scope/delete', method: 'post', data: { scopeType, scopeId }, processing: false });
}

// ── 图表管理 ─────────────────────────────────────

// PRG-08 编辑器拖拽添加图表（画布局部 loading）/图表「克隆」按钮自带转圈，豁免全局遮罩
export function saveChart(panelId, data) {
  return request({ url: '/bi/chart/save', method: 'post', data: { ...data, panelId }, processing: false });
}

// 批量保存图表（编辑器保存批量化）：单请求替代 N 次串行 chart/save；deletedIds 同事务删除
// PRG-08 编辑器「保存」按钮自带转圈（saving），豁免全局遮罩
export function batchSaveCharts(panelId, charts, deletedIds) {
  return request({ url: '/bi/chart/batch-save', method: 'post', data: { panelId, charts, deletedIds }, processing: false });
}

export function getChartData(data, config = {}) {
  return request({ url: '/bi/chart/data', method: 'post', data, ...config });
}

/**
 * 分页拉取图表全量数据：按 pageSize 循环（resultCount+offset，后端 LIMIT n OFFSET m），
 * 单响应体量可控（避免 SM4 大响应解密阻塞主线程），聚齐后返回与 getChartData 同构的结果。
 * @param {object} base - 除 resultCount 外的查询参数（panelId/tableId/type/xAxis/yAxis/customFilter）
 * @param {{pageSize?: number, maxRows?: number, config?: object}} [opts]
 * @returns {Promise<{data: {fields?: Array, rows: Array}}>}
 */
export async function getChartDataPaged(base, { pageSize = 500, maxRows = 25000, config = {} } = {}) {
  let offset = 0;
  let fields = null;
  const rows = [];
  for (;;) {
    const res = await getChartData({ ...base, resultCount: pageSize, offset }, config);
    const data = res.data || {};
    if (fields === null && Array.isArray(data.fields)) fields = data.fields;
    const pageRows = Array.isArray(data.rows) ? data.rows : [];
    rows.push(...pageRows);
    if (pageRows.length < pageSize || rows.length >= maxRows) break;
    offset += pageSize;
  }
  return { data: { ...(fields ? { fields } : {}), rows } };
}

// 会议看板数据（独立会议看板页面使用）
export function getMeetingBoardMonth(year, month, orgId, supportStaffs) {
  return request({
    url: '/bi/meeting-board/month',
    method: 'post',
    data: { year, month, orgId, supportStaffs: supportStaffs?.join(',') },
    timeout: 120000
  });
}

export function getMeetingBoardDay(date, orgId, supportStaffs) {
  return request({
    url: '/bi/meeting-board/day',
    method: 'post',
    data: { date, orgId, supportStaffs: supportStaffs?.join(',') },
    timeout: 120000
  });
}

// 月看板详情弹窗：按天取会议全量明细（含会场/保障员/终端），月看板列表响应已瘦身为不含会场明细
export function getMeetingBoardDayDetail(date, orgId, supportStaffs) {
  return request({
    url: '/bi/meeting-board/day-detail',
    method: 'post',
    data: { date, orgId, supportStaffs: supportStaffs?.join(',') },
    timeout: 30000
  });
}

export function getMeetingBoardSetting() {
  return request({ url: '/bi/meeting-board/setting', method: 'get' });
}

// PRG-08 会议看板设置弹窗「保存」按钮自带转圈（settingSaving），豁免全局遮罩
export function saveMeetingBoardSetting(data) {
  return request({ url: '/bi/meeting-board/setting', method: 'post', data, processing: false });
}

// ── 公开链接 ─────────────────────────────────────

// PRG-08 分享弹窗链接开关/密码开关/「保存」按钮自带转圈（linkSaving），弹窗打开自动迁移重建路径挂在链接区 loading 下，
// 豁免全局遮罩
export function getOrCreateLink(panelId, data) {
  return request({ url: '/bi/panel/link', method: 'post', data: { ...data, panelId }, processing: false });
}

export function getLink(panelId) {
  return request({ url: '/bi/panel/link/query', method: 'post', data: { panelId }, processing: false });
}

export function viewPanelByLink(linkId, pwd) {
  return request({ url: '/bi/panel/view', method: 'post', data: { linkId, pwd }, processing: false });
}

export function getLinkedChartData(linkId, chartId, pwd, customFilter) {
  return request({ url: '/bi/panel/view/chart-data', method: 'post', data: { linkId, chartId, pwd, customFilter } });
}

export function getLinkedPanelFilters(linkId, pwd) {
  return request({ url: '/bi/panel/view/filters', method: 'post', data: { linkId, pwd }, processing: false });
}

// ── 分享管理 ─────────────────────────────────────

export function getPanelShares(panelId) {
  return request({ url: '/bi/panel/share/list', method: 'post', data: { panelId }, processing: false });
}

// PRG-08 分享弹窗「分享」按钮自带转圈（sharing），豁免全局遮罩
export function sharePanel(data) {
  return request({ url: '/bi/panel/share', method: 'post', data, processing: false });
}

// PRG-08 分享列表行「取消」按钮自带转圈（unsharingId 行级），豁免全局遮罩
export function unsharePanel(id) {
  return request({ url: '/bi/panel/share/delete', method: 'post', data: { id }, processing: false });
}

// ── 模板管理 ─────────────────────────────────────

export function getTemplateList() {
  return request({ url: '/bi/template/list', method: 'get' });
}

// PRG-08 编辑器另存模板/模板市场「创建」按钮自带转圈（savingTemplate/creating），豁免全局遮罩
export function saveTemplate(data) {
  return request({ url: '/bi/template/save', method: 'post', data, processing: false });
}

// PRG-08 模板卡片/详情弹窗「删除」按钮自带转圈（deleting），豁免全局遮罩
export function deleteTemplate(id) {
  return request({ url: '/bi/template/delete', method: 'post', data: { id }, processing: false });
}

// PRG-08 应用模板弹窗「应用」按钮自带转圈（applying），豁免全局遮罩
export function applyTemplate(templateId, panelId) {
  return request({ url: '/bi/template/apply', method: 'post', data: { templateId, panelId }, processing: false });
}

// 导出大屏为模板 zip（blob）
export function exportPanelTemplate(id) {
  return request({
    url: '/bi/panel/export-template',
    method: 'post',
    data: { id },
    responseType: 'blob',
    // PRG-08 详情弹窗「下载模板」/列表卡片下拉导出触发点自带局部 loading，豁免全局遮罩
    processing: false
  });
}

// 导入模板 zip
export function importTemplate(formData) {
  return request({
    url: '/bi/template/import',
    method: 'post',
    data: formData,
    timeout: 120000,
    // PRG-08 导入弹窗「确认导入」按钮自带转圈（importing），豁免全局遮罩
    processing: false
  });
}

// 使用模板新建大屏
// PRG-08 「使用模板」弹窗「创建大屏」/新建弹窗「创建」按钮自带转圈（using/creating），豁免全局遮罩
export function useTemplate(templateId, data) {
  return request({ url: '/bi/template/use', method: 'post', data: { ...data, templateId }, processing: false });
}

// 查询模板引用（使用记录）
export function getTemplateUsages(id) {
  return request({ url: '/bi/template/usages', method: 'post', data: { id }, silent: true });
}

// ── 过滤组件 ─────────────────────────────────────

export function getFilterList(panelId) {
  return request({ url: '/bi/filter/list', method: 'post', data: { panelId }, processing: false });
}

// PRG-08 过滤组件管理弹窗「保存」按钮自带转圈（savingFilters），豁免全局遮罩
export function saveFilter(panelId, data) {
  return request({ url: '/bi/filter/save', method: 'post', data: { ...data, panelId }, processing: false });
}

// PRG-08 过滤组件管理列表行「删除」按钮自带转圈（行级 removingFilterId），豁免全局遮罩
export function deleteFilter(id) {
  return request({ url: '/bi/filter/delete', method: 'post', data: { id }, processing: false });
}

// ── 图表交互 ─────────────────────────────────────

export function getDrillData(request_body) {
  return request({ url: '/bi/chart/drill', method: 'post', data: request_body });
}

export function exportChartExcel(chartId, queryRequest) {
  return request({
    url: '/bi/chart/export',
    method: 'post',
    data: { ...queryRequest, chartId },
    responseType: 'blob',
    // PRG-08 图表卡片「导出Excel」按钮自带转圈（exportingChartId），豁免全局遮罩
    processing: false
  });
}

// ── 数据权限 ─────────────────────────────────────

export function listRowPermissions(datasetId) {
  return request({ url: '/bi/permission/row/list', method: 'post', data: { datasetId }, processing: false });
}

// PRG-08 行权限表格行「保存」按钮自带转圈（row._saving），豁免全局遮罩
export function saveRowPermission(data) {
  return request({ url: '/bi/permission/row/save', method: 'post', data, processing: false });
}

// PRG-08 行权限表格行「删除」按钮自带转圈（row._deleting），豁免全局遮罩
export function deleteRowPermission(id) {
  return request({ url: '/bi/permission/row/delete', method: 'post', data: { id }, processing: false });
}

export function listFieldPermissions(datasetId) {
  return request({ url: '/bi/permission/field/list', method: 'post', data: { datasetId }, processing: false });
}

// PRG-08 字段权限表格行「保存」按钮自带转圈（row._saving），豁免全局遮罩
export function saveFieldPermission(data) {
  return request({ url: '/bi/permission/field/save', method: 'post', data, processing: false });
}

// PRG-08 字段权限表格行「删除」按钮自带转圈（row._deleting），豁免全局遮罩
export function deleteFieldPermission(id) {
  return request({ url: '/bi/permission/field/delete', method: 'post', data: { id }, processing: false });
}

// ── 会议看板 ─────────────────────────────────────

// ── AI 智能分析 ─────────────────────────────────────
