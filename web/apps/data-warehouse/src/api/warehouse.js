// @AI-GEN:2026-11-24 [FIX] by [Codex] vue_developer - 路径/方法/参数对齐 data-warehouse 后端真实契约（ADV-124）
// 依据：api/data-warehouse DatasourceController / DatasetController / DatasetGroupController /
//       SyncTaskController / MaterializedTableController。查询类 POST 端点均携带 processing:false，
//       由页面局部 loading 承担反馈（INTERACTION-SPEC 第 4 节）。
import request from '@web/shared/src/request'

// ── 数据源 DatasourceController (/api/warehouse/datasource) ─────────────
// GET /list?type&keyword&pageNum&pageSize（契约豁免清单，保持 GET）
export function getDatasourcePage(params, config = {}) {
  return request({ url: '/warehouse/datasource/list', method: 'get', params, processing: false, ...config })
}

// POST /base  body {id}  基础详情（configuration 已脱敏）
export function getDatasourceBase(id) {
  return request({ url: '/warehouse/datasource/base', method: 'post', data: { id }, processing: false })
}

// POST /detail body {id}  元信息 + 引用数据集清单
export function getDatasourceDetail(id) {
  return request({ url: '/warehouse/datasource/detail', method: 'post', data: { id }, processing: false })
}

// POST /copy body {id}
export function copyDatasource(id) {
  return request({ url: '/warehouse/datasource/copy', method: 'post', data: { id }, processing: false })
}

// POST /add  body DatasourceRequest {name, description, type, configuration}
export function createDatasource(data) {
  return request({ url: '/warehouse/datasource/add', method: 'post', data, processing: false })
}

// POST /update body DatasourceRequest（id 在 body 内）
export function updateDatasource(id, data) {
  return request({ url: '/warehouse/datasource/update', method: 'post', data: { ...data, id }, processing: false })
}

// POST /delete body {id}
export function deleteDatasource(id) {
  return request({ url: '/warehouse/datasource/delete', method: 'post', data: { id }, processing: false })
}

// POST /validate body DatasourceRequest（表单未保存时测试连接）
export function validateDatasource(data) {
  return request({ url: '/warehouse/datasource/validate', method: 'post', data, processing: false })
}

// POST /validate/saved body {id}（已保存数据源测试连接）
export function validateDatasourceById(id) {
  return request({ url: '/warehouse/datasource/validate/saved', method: 'post', data: { id }, processing: false })
}

// POST /api-test-all body {id}（API 数据源逐表测试）
export function apiTestAll(id) {
  return request({ url: '/warehouse/datasource/api-test-all', method: 'post', data: { id }, processing: false })
}

// POST /api-structure body {id, apiIndex}
export function apiStructure(id, apiIndex) {
  return request({ url: '/warehouse/datasource/api-structure', method: 'post', data: { id, apiIndex }, processing: false })
}

// POST /api-refresh body {id}（API 数据源立即刷新）
export function refreshApiDatasource(id) {
  return request({ url: '/warehouse/datasource/api-refresh', method: 'post', data: { id }, processing: false, timeout: 120000 })
}

// POST /tables body {id}
export function getDatasourceTables(id) {
  return request({ url: '/warehouse/datasource/tables', method: 'post', data: { id }, processing: false })
}

// POST /tableFields body {id, tableName}
export function getDatasourceTableFields(id, tableName) {
  return request({ url: '/warehouse/datasource/tableFields', method: 'post', data: { id, tableName }, processing: false })
}

// GET /types（契约豁免清单）
export function getDatasourceTypes() {
  return request({ url: '/warehouse/datasource/types', method: 'get', processing: false })
}

// GET /import-template（文件流）
export function downloadImportTemplate() {
  return request({ url: '/warehouse/datasource/import-template', method: 'get', responseType: 'blob' })
}

// POST /import-excel（multipart: file/name/groupId）
export function importExcel(file, name, groupId) {
  const formData = new FormData()
  formData.append('file', file)
  formData.append('name', name)
  if (groupId) formData.append('groupId', groupId)
  return request({ url: '/warehouse/datasource/import-excel', method: 'post', data: formData, timeout: 120000 })
}

// ── 数据集 DatasetController (/api/warehouse/dataset) ───────────────────
// POST /list body DatasetPageQuery {groupId, keyword, pageNum, pageSize}
export function getDatasetPage(params, config = {}) {
  return request({ url: '/warehouse/dataset/list', method: 'post', data: params, processing: false, ...config })
}

// POST /detail body {id}
export function getDatasetDetail(id) {
  return request({ url: '/warehouse/dataset/detail', method: 'post', data: { id }, processing: false })
}

// POST /listByGroup body {groupId}
export function listDatasetsByGroup(groupId) {
  return request({ url: '/warehouse/dataset/listByGroup', method: 'post', data: { groupId }, processing: false })
}

// POST /save body DatasetTableRequest {name, groupId, datasourceId, type, info}
export function createDataset(data) {
  return request({ url: '/warehouse/dataset/save', method: 'post', data, processing: false })
}

// POST /update body DatasetTableRequest（id 在 body 内）
export function updateDataset(id, data) {
  return request({ url: '/warehouse/dataset/update', method: 'post', data: { ...data, id }, processing: false })
}

// POST /delete body {id}
export function deleteDataset(id) {
  return request({ url: '/warehouse/dataset/delete', method: 'post', data: { id }, processing: false })
}

// POST /preview body DatasetPreviewRequest
export function previewDataset(data) {
  return request({ url: '/warehouse/dataset/preview', method: 'post', data, processing: false, timeout: 60000 })
}

// POST /export body DatasetPreviewRequest（文件流）
export function exportDatasetPreview(data) {
  return request({ url: '/warehouse/dataset/export', method: 'post', data, responseType: 'blob', timeout: 300000 })
}

// POST /fields body {tableId}
export function getDatasetFields(tableId) {
  return request({ url: '/warehouse/dataset/fields', method: 'post', data: { tableId }, processing: false })
}

// POST /fields/copy body {tableId, fieldId}
export function copyDatasetField(tableId, fieldId) {
  return request({ url: '/warehouse/dataset/fields/copy', method: 'post', data: { tableId, fieldId }, processing: false })
}

// POST /fields/calc/save body DatasetCalcFieldRequest
export function saveCalcField(data) {
  return request({ url: '/warehouse/dataset/fields/calc/save', method: 'post', data, processing: false })
}

// POST /fields/calc/validate body DatasetCalcFieldRequest
export function validateCalcField(data) {
  return request({ url: '/warehouse/dataset/fields/calc/validate', method: 'post', data, processing: false })
}

// POST /fields/batchEdit body {fields:[{id,name,groupType,deType,checked,fieldLength,isPrimary}]}
export function batchEditDatasetFields(data) {
  return request({ url: '/warehouse/dataset/fields/batchEdit', method: 'post', data, processing: false })
}

// POST /fields/delete body {id}
export function deleteDatasetField(id) {
  return request({ url: '/warehouse/dataset/fields/delete', method: 'post', data: { id }, processing: false })
}

// POST /refs body {id}  返回 {panels, publishedApi}
export function getDatasetRefs(id) {
  return request({ url: '/warehouse/dataset/refs', method: 'post', data: { id }, processing: false })
}

// POST /syncToDoris body {id}
export function syncDatasetToDoris(id) {
  return request({ url: '/warehouse/dataset/syncToDoris', method: 'post', data: { id }, processing: false, timeout: 120000 })
}

// ── 数据集分组 DatasetGroupController (/api/warehouse/dataset/group) ────
export function getDatasetGroupTree() {
  return request({ url: '/warehouse/dataset/group/tree', method: 'get', processing: false })
}

export function createDatasetGroup(data) {
  return request({ url: '/warehouse/dataset/group/save', method: 'post', data, processing: false })
}

export function updateDatasetGroup(id, data) {
  return request({ url: '/warehouse/dataset/group/update', method: 'post', data: { ...data, id }, processing: false })
}

export function deleteDatasetGroup(id) {
  return request({ url: '/warehouse/dataset/group/delete', method: 'post', data: { id }, processing: false })
}

// ── 数据同步 SyncTaskController (/api/warehouse/sync) ───────────────────
// GET /list?keyword&pageNum&pageSize（契约豁免清单）
export function getSyncPage(params, config = {}) {
  return request({ url: '/warehouse/sync/list', method: 'get', params, processing: false, ...config })
}

// POST /detail body {id}
export function getSyncDetail(id) {
  return request({ url: '/warehouse/sync/detail', method: 'post', data: { id }, processing: false })
}

// POST /create body SyncTaskRequest {name, sourceDatasourceId, sourceTable, targetTable, syncMode, cronExpression}
export function createSyncTask(data) {
  return request({ url: '/warehouse/sync/create', method: 'post', data, processing: false })
}

// POST /update body SyncTaskRequest（id 在 body 内）
export function updateSyncTask(id, data) {
  return request({ url: '/warehouse/sync/update', method: 'post', data: { ...data, id }, processing: false })
}

// POST /start body {id}
export function startSyncTask(id) {
  return request({ url: '/warehouse/sync/start', method: 'post', data: { id }, processing: false })
}

// POST /stop body {id}
export function stopSyncTask(id) {
  return request({ url: '/warehouse/sync/stop', method: 'post', data: { id }, processing: false })
}

// POST /delete body {id}
export function deleteSyncTask(id) {
  return request({ url: '/warehouse/sync/delete', method: 'post', data: { id }, processing: false })
}

// POST /restart-all-cdc（无请求体，返回批次 VO）
export function restartAllCdcTasks() {
  return request({ url: '/warehouse/sync/restart-all-cdc', method: 'post', processing: false })
}

// POST /restart-all-cdc/status body {batchId}
export function getCdcRestartBatch(batchId) {
  return request({ url: '/warehouse/sync/restart-all-cdc/status', method: 'post', data: { batchId }, processing: false })
}

// POST /status body {id}
export function getSyncStatus(id) {
  return request({ url: '/warehouse/sync/status', method: 'post', data: { id }, processing: false })
}

// ── 物化表 MaterializedTableController (/api/warehouse/materialized) ────
// GET /config/list（契约豁免清单）
export function getMaterializedConfigList() {
  return request({ url: '/warehouse/materialized/config/list', method: 'get', processing: false })
}

// POST /config/detail body {id}
export function getMaterializedConfigDetail(id) {
  return request({ url: '/warehouse/materialized/config/detail', method: 'post', data: { id }, processing: false })
}

// POST /config/add body DwMaterializedTable
export function createMaterializedConfig(data) {
  return request({ url: '/warehouse/materialized/config/add', method: 'post', data, processing: false })
}

// POST /config/update body DwMaterializedTable（id 在 body 内）
export function updateMaterializedConfig(data) {
  return request({ url: '/warehouse/materialized/config/update', method: 'post', data, processing: false })
}

// POST /config/delete body {id}
export function deleteMaterializedConfig(id) {
  return request({ url: '/warehouse/materialized/config/delete', method: 'post', data: { id }, processing: false })
}

// POST /refresh body {tableName}（异步提交，立即返回）
export function refreshMaterialized(tableName) {
  return request({ url: '/warehouse/materialized/refresh', method: 'post', data: { tableName }, processing: false, timeout: 120000 })
}

// POST /refresh-all（异步提交，立即返回）
export function refreshAllMaterialized() {
  return request({ url: '/warehouse/materialized/refresh-all', method: 'post', processing: false, timeout: 120000 })
}

