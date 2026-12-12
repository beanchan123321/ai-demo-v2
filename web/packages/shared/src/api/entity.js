import request, { TIMEOUT_CONFIG } from '../utils/request';

/**
 * 数据图谱（实体对齐）API
 * 后端 Controller: /api/warehouse/entity/**（全量 POST + JSON）
 * 前端 baseURL 已设为 /api，路径省略 /api 前缀
 */

// ── 1. 实体类型 (4) ──────────────────────────────────

export function listEntityTypes(data = {}) {
  return request({ url: '/warehouse/entity/type/list', method: 'post', data, processing: false });
}

export function saveEntityType(data) {
  return request({ url: '/warehouse/entity/type/save', method: 'post', data, processing: false });
}

export function updateEntityType(data) {
  return request({ url: '/warehouse/entity/type/update', method: 'post', data, processing: false });
}

export function deleteEntityType(id) {
  return request({ url: '/warehouse/entity/type/delete', method: 'post', data: { id }, processing: false });
}

// ── 2. 标准实体 (7) ──────────────────────────────────

export function listEntities(data = {}) {
  return request({ url: '/warehouse/entity/list', method: 'post', data, processing: false });
}

export function getEntityDetail(id) {
  return request({ url: '/warehouse/entity/detail', method: 'post', data: { id }, processing: false });
}

export function saveEntity(data) {
  return request({ url: '/warehouse/entity/save', method: 'post', data, processing: false });
}

export function updateEntity(data) {
  return request({ url: '/warehouse/entity/update', method: 'post', data, processing: false });
}

export function deleteEntity(id) {
  return request({ url: '/warehouse/entity/delete', method: 'post', data: { id }, processing: false });
}

export function mergeEntities(data) {
  return request({ url: '/warehouse/entity/merge', method: 'post', data, processing: false });
}

export function splitEntity(data) {
  return request({ url: '/warehouse/entity/split', method: 'post', data, processing: false });
}

// ── 3. 别名与待确认队列 (6) ───────────────────────────

export function listEntityAliases(data = {}) {
  return request({ url: '/warehouse/entity/alias/list', method: 'post', data, processing: false });
}

export function saveEntityAlias(data) {
  return request({ url: '/warehouse/entity/alias/save', method: 'post', data, processing: false });
}

export function confirmEntityAlias(data) {
  return request({ url: '/warehouse/entity/alias/confirm', method: 'post', data, processing: false });
}

export function rejectEntityAlias(data) {
  return request({ url: '/warehouse/entity/alias/reject', method: 'post', data, processing: false });
}

export function reassignEntityAlias(data) {
  return request({ url: '/warehouse/entity/alias/reassign', method: 'post', data, processing: false });
}

export function deleteEntityAlias(id) {
  return request({ url: '/warehouse/entity/alias/delete', method: 'post', data: { id }, processing: false });
}

// ── 4. 字段绑定 (3) ──────────────────────────────────

export function listEntityBindings(data = {}) {
  return request({ url: '/warehouse/entity/binding/list', method: 'post', data, processing: false });
}

export function saveEntityBinding(data) {
  return request({ url: '/warehouse/entity/binding/save', method: 'post', data, processing: false });
}

export function deleteEntityBinding(id) {
  return request({ url: '/warehouse/entity/binding/delete', method: 'post', data: { id }, processing: false });
}

// ── 5. 扫描 / 候选发现 / 图谱 / 消歧 / 审计 (6) ────────

export function scanEntityValues(data = {}) {
  return request({ url: '/warehouse/entity/scan', method: 'post', data, processing: false });
}

export function getEntityScanStatus(taskId) {
  return request({ url: '/warehouse/entity/scan/status', method: 'post', data: { taskId }, processing: false });
}

export function suggestEntityAliases(data = {}) {
  return request({
    url: '/warehouse/entity/suggest',
    method: 'post',
    data,
    timeout: TIMEOUT_CONFIG?.LONG || 120000,
    processing: false
  });
}

export function getEntityGraph(data = {}) {
  return request({ url: '/warehouse/entity/graph', method: 'post', data, processing: false });
}

export function resolveEntityText(data) {
  return request({ url: '/warehouse/entity/resolve', method: 'post', data, processing: false });
}

export function listEntityChangelog(data = {}) {
  return request({ url: '/warehouse/entity/changelog', method: 'post', data, processing: false });
}
