import request from '../../utils/request';

/**
 * 企业本体中枢（ontology-service）统一 API 入口。
 * 网关路由前缀：/api/ontology/**
 */

// ---- 本体类与语义上下文 ----
export const getOntClassTree = () =>
  request({ url: 'ontology/classes/tree', method: 'post', data: {} });
export const getOntClassDetail = (id) =>
  request({ url: 'ontology/classes/detail', method: 'post', data: { id } });
export const createOntClass = (data) =>
  request({ url: 'ontology/classes/create', method: 'post', data, processing: false });
export const updateOntClass = (data) =>
  request({ url: 'ontology/classes/update', method: 'post', data, processing: false });
export const deleteOntClass = (id) =>
  request({ url: 'ontology/classes/delete', method: 'post', data: { id } });
export const getSemanticContext = (code) =>
  request({ url: `ontology/classes/${encodeURIComponent(code)}/semantic-context`, method: 'get' });

// ---- 属性与指标口径 ----
export const listOntProperties = (classId) =>
  request({ url: 'ontology/properties/list', method: 'post', data: { id: classId } });
export const createOntProperty = (data) =>
  request({ url: 'ontology/properties/create', method: 'post', data, processing: false });
export const updateOntProperty = (data) =>
  request({ url: 'ontology/properties/update', method: 'post', data, processing: false });
export const deleteOntProperty = (id) =>
  request({ url: 'ontology/properties/delete', method: 'post', data: { id } });

// ---- 本体关系 ----
export const listOntRelations = (classId) =>
  request({ url: 'ontology/relations/list', method: 'post', data: classId ? { classId } : {} });
export const createOntRelation = (data) =>
  request({ url: 'ontology/relations/create', method: 'post', data, processing: false });
export const deleteOntRelation = (id) =>
  request({ url: 'ontology/relations/delete', method: 'post', data: { id } });

// ---- 三绑定：数据 / 知识 / 动作 ----
export const listDataBindings = (classId) =>
  request({ url: 'ontology/bindings/data/list', method: 'post', data: classId ? { classId } : {} });
export const saveDataBinding = (data) =>
  request({ url: 'ontology/bindings/data/save', method: 'post', data, processing: false });
export const deleteDataBinding = (id) =>
  request({ url: 'ontology/bindings/data/delete', method: 'post', data: { id } });

export const listKnowledgeBindings = (classId) =>
  request({ url: 'ontology/bindings/knowledge/list', method: 'post', data: classId ? { classId } : {} });
export const saveKnowledgeBinding = (data) =>
  request({ url: 'ontology/bindings/knowledge/save', method: 'post', data, processing: false });
export const deleteKnowledgeBinding = (id) =>
  request({ url: 'ontology/bindings/knowledge/delete', method: 'post', data: { id } });

export const listOntActions = (classId) =>
  request({ url: 'ontology/actions/list', method: 'post', data: classId ? { classId } : {} });
export const saveOntAction = (data) =>
  request({ url: 'ontology/actions/save', method: 'post', data, processing: false });
export const deleteOntAction = (id) =>
  request({ url: 'ontology/actions/delete', method: 'post', data: { id } });

// ---- 受控对象浏览与动作执行 ----
export const previewOntObjects = (code, data) =>
  request({ url: `ontology/classes/${encodeURIComponent(code)}/preview-objects`, method: 'post', data: data || {} });
export const dryRunOntAction = (actionCode, data) =>
  request({ url: `ontology/actions/${encodeURIComponent(actionCode)}/dry-run`, method: 'post', data: data || {}, processing: false });
export const dispatchOntAction = (actionCode, data) =>
  request({ url: `ontology/actions/${encodeURIComponent(actionCode)}/dispatch`, method: 'post', data: data || {}, processing: false });

// ---- 3.5 治理四件套 ----
export const runDriftCheck = (classId) =>
  request({ url: 'ontology/drift-check', method: 'post', data: classId ? { classId } : {}, processing: false });
export const getClassImpact = (code) =>
  request({ url: `ontology/classes/${encodeURIComponent(code)}/impact`, method: 'get' });
export const reverseDraftFromTable = (data) =>
  request({ url: 'ontology/reverse-draft', method: 'post', data, processing: false });
export const publishOntSnapshot = (versionTag) =>
  request({ url: 'ontology/snapshots/publish', method: 'post', data: { versionTag }, processing: false });
export const listOntSnapshots = () =>
  request({ url: 'ontology/snapshots/list', method: 'post', data: {} });
export const rollbackOntSnapshot = (id) =>
  request({ url: `ontology/snapshots/${id}/rollback`, method: 'post', data: {}, processing: false });
