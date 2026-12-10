import request from '@web/shared/src/utils/request';

/**
 * 语义层管理与查询 API（对应 SemanticMetaController & SemanticQueryController）。
 * 所有业务接口均使用 POST + JSON Body。
 */

function unwrapData(res) {
  if (res && typeof res === 'object' && !Array.isArray(res) && 'code' in res && 'data' in res) {
    return res.data;
  }
  return res;
}

function postSemantic(url, data = {}) {
  return request({ url, method: 'post', data, processing: false }).then(unwrapData);
}

export function listDatasetsForSemantic(params = { pageNum: 1, pageSize: 200 }) {
  return request({ url: '/warehouse/ai/datasets', method: 'get', params, processing: false }).then(unwrapData);
}

// ── 语义模型 ─────────────────────────────────────────

export function listSemModels(data = {}) {
  return postSemantic('/warehouse/semantic/models/list', data);
}

export function initSemModelFromDataset(data) {
  return postSemantic('/warehouse/semantic/models/init-from-dataset', data);
}

export function createSemModel(data) {
  return postSemantic('/warehouse/semantic/models/create', data);
}

export function updateSemModel(data) {
  return postSemantic('/warehouse/semantic/models/update', data);
}

export function approveSemModel(data) {
  return postSemantic('/warehouse/semantic/models/approve', data);
}

export function deleteSemModel(id) {
  return postSemantic('/warehouse/semantic/models/delete', { id });
}

// ── 语义维度 ─────────────────────────────────────────

export function listSemDimensions(data = {}) {
  return postSemantic('/warehouse/semantic/dimensions/list', data);
}

export function createSemDimension(data) {
  return postSemantic('/warehouse/semantic/dimensions/create', data);
}

export function updateSemDimension(data) {
  return postSemantic('/warehouse/semantic/dimensions/update', data);
}

export function deleteSemDimension(id) {
  return postSemantic('/warehouse/semantic/dimensions/delete', { id });
}

// ── 语义指标 ─────────────────────────────────────────

export function listSemMetrics(data = {}) {
  return postSemantic('/warehouse/semantic/metrics/list', data);
}

export function createSemMetric(data) {
  return postSemantic('/warehouse/semantic/metrics/create', data);
}

export function updateSemMetric(data) {
  return postSemantic('/warehouse/semantic/metrics/update', data);
}

export function approveSemMetric(data) {
  return postSemantic('/warehouse/semantic/metrics/approve', data);
}

export function deleteSemMetric(id) {
  return postSemantic('/warehouse/semantic/metrics/delete', { id });
}

// ── 模型关联拓扑 (Join Graph) ─────────────────────────

export function listSemRelations(data = {}) {
  return postSemantic('/warehouse/semantic/relations/list', data);
}

export function createSemRelation(data) {
  return postSemantic('/warehouse/semantic/relations/create', data);
}

export function updateSemRelation(data) {
  return postSemantic('/warehouse/semantic/relations/update', data);
}

export function updateSemRelationStatus(data) {
  return postSemantic('/warehouse/semantic/relations/status', data);
}

export function importSemRelationsFromOntology() {
  return postSemantic('/warehouse/semantic/relations/import-from-ontology', {});
}

export function deleteSemRelation(id) {
  return postSemantic('/warehouse/semantic/relations/delete', { id });
}

// ── 确定性查询、下钻与补偿同步 ────────────────────────

export function drilldownSemanticMetric(data) {
  return postSemantic('/warehouse/semantic/query/drilldown', data);
}

export function replaySemanticSync() {
  return postSemantic('/warehouse/semantic/query/sync-replay', {});
}
