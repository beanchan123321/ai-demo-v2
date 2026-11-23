// @AI-GEN:2026-11-23 [UPDATE] by [Codex] vue_developer - 数据仓库 API 封装：分页 GET 走 params，写操作 POST；测试/详情静默降级（ADV-110）
import request from '@web/shared/src/request'

// ── 数据源 ─────────────────────────────────────
export function getDatasourcePage(params, config = {}) {
  return request({ url: '/warehouse/datasource/page', method: 'get', params, ...config })
}

export function createDatasource(data) {
  return request({ url: '/warehouse/datasource/add', method: 'post', data })
}

export function updateDatasource(id, data) {
  return request({ url: '/warehouse/datasource/update', method: 'post', data: { ...data, id } })
}

export function deleteDatasource(id) {
  return request({ url: '/warehouse/datasource/delete', method: 'post', data: { id } })
}

// mock 未实现 /warehouse/datasource/test 时静默返回失败，由页面提示“已发起测试”并刷新状态
export function testDatasource(id) {
  return request({ url: '/warehouse/datasource/test', method: 'post', data: { id }, silent: true })
}

// ── 数据集 ─────────────────────────────────────
export function getDatasetPage(params, config = {}) {
  return request({ url: '/warehouse/dataset/page', method: 'get', params, ...config })
}

export function createDataset(data) {
  return request({ url: '/warehouse/dataset/add', method: 'post', data })
}

export function getDatasetDetail(id) {
  return request({ url: '/warehouse/dataset/detail', method: 'post', data: { id }, silent: true })
}

export function updateDataset(id, data) {
  return request({ url: '/warehouse/dataset/update', method: 'post', data: { ...data, id } })
}

export function deleteDataset(id) {
  return request({ url: '/warehouse/dataset/delete', method: 'post', data: { id } })
}

// ── 数据同步 ───────────────────────────────────
export function getSyncPage(params, config = {}) {
  return request({ url: '/warehouse/sync/page', method: 'get', params, ...config })
}

export function createSyncTask(data) {
  return request({ url: '/warehouse/sync/add', method: 'post', data })
}

export function updateSyncTask(id, data) {
  return request({ url: '/warehouse/sync/update', method: 'post', data: { ...data, id } })
}

export function startSyncTask(id) {
  return request({ url: '/warehouse/sync/start', method: 'post', data: { id } })
}

export function stopSyncTask(id) {
  return request({ url: '/warehouse/sync/stop', method: 'post', data: { id } })
}

export function restartSyncTask(id) {
  return request({ url: '/warehouse/sync/restart', method: 'post', data: { id } })
}

// ── 物化表 ─────────────────────────────────────
export function getMaterializedPage(params, config = {}) {
  return request({ url: '/warehouse/materialized/page', method: 'get', params, ...config })
}

export function createMaterialized(data) {
  return request({ url: '/warehouse/materialized/add', method: 'post', data })
}

export function updateMaterialized(id, data) {
  return request({ url: '/warehouse/materialized/update', method: 'post', data: { ...data, id } })
}

export function refreshMaterialized(id) {
  return request({
    url: '/warehouse/materialized/refresh',
    method: 'post',
    data: { id },
    timeout: 120000
  })
}
