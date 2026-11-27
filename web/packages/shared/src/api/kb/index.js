import request from '../../utils/request';

/**
 * 知识库服务（kb-service Phase 0）统一 API 入口。
 * 网关路由前缀：/api/kb/**（request baseURL=/api，故此处均以 kb/ 开头）。
 */

// ---- 知识库空间 ----
export const getKbBasePage = (params) => request({ url: 'kb/bases', method: 'get', params });
export const getKbBase = (id) => request({ url: `kb/bases/${id}`, method: 'get' });
export const createKbBase = (data) => request({ url: 'kb/bases', method: 'post', data, processing: false });
export const updateKbBase = (id, data) => request({ url: `kb/bases/${id}`, method: 'put', data, processing: false });
export const deleteKbBase = (id) => request({ url: `kb/bases/${id}`, method: 'delete' });

// ---- 文档分类树 ----
export const getCategoryTree = (kbId) => request({ url: 'kb/categories/tree', method: 'get', params: { kbId } });
export const createCategory = (data) => request({ url: 'kb/categories', method: 'post', data, processing: false });
export const updateCategory = (id, data) => request({ url: `kb/categories/${id}`, method: 'put', data, processing: false });
export const deleteCategory = (id) => request({ url: `kb/categories/${id}`, method: 'delete' });

// ---- 文档与切片 ----
export const getDocumentPage = (params) => request({ url: 'kb/documents', method: 'get', params });
export const createDocument = (data) => request({ url: 'kb/documents', method: 'post', data, processing: false });
export const updateDocument = (id, data) => request({ url: `kb/documents/${id}`, method: 'put', data, processing: false });
export const deleteDocument = (id) => request({ url: `kb/documents/${id}`, method: 'delete' });

export const getChunkList = (docId) => request({ url: `kb/documents/${docId}/chunks`, method: 'get' });
export const addChunk = (docId, data) => request({ url: `kb/documents/${docId}/chunks`, method: 'post', data, processing: false });
export const updateChunk = (id, data) => request({ url: `kb/chunks/${id}`, method: 'put', data, processing: false });
export const deleteChunk = (id) => request({ url: `kb/chunks/${id}`, method: 'delete' });

// ---- 通用审批 ----
export const submitApproval = (bizType, bizId, comment) =>
  request({ url: `kb/approvals/${bizType}/${bizId}/submit`, method: 'post', data: { comment } });
export const approveBiz = (bizType, bizId, comment) =>
  request({ url: `kb/approvals/${bizType}/${bizId}/approve`, method: 'post', data: { comment } });
export const rejectBiz = (bizType, bizId, comment) =>
  request({ url: `kb/approvals/${bizType}/${bizId}/reject`, method: 'post', data: { comment } });
export const getApprovalHistory = (bizType, bizId) =>
  request({ url: `kb/approvals/${bizType}/${bizId}/history`, method: 'get' });

// ---- 本体建模 ----
export const getOntClassTree = () => request({ url: 'kb/ontology/classes/tree', method: 'get' });
export const createOntClass = (data) => request({ url: 'kb/ontology/classes', method: 'post', data, processing: false });
export const updateOntClass = (id, data) => request({ url: `kb/ontology/classes/${id}`, method: 'put', data, processing: false });
export const deleteOntClass = (id) => request({ url: `kb/ontology/classes/${id}`, method: 'delete' });

export const getOntProperties = (classId) => request({ url: `kb/ontology/classes/${classId}/properties`, method: 'get' });
export const createOntProperty = (classId, data) =>
  request({ url: `kb/ontology/classes/${classId}/properties`, method: 'post', data, processing: false });
export const updateOntProperty = (id, data) =>
  request({ url: `kb/ontology/properties/${id}`, method: 'put', data, processing: false });
export const deleteOntProperty = (id) => request({ url: `kb/ontology/properties/${id}`, method: 'delete' });

export const getOntRelations = (classId) =>
  request({ url: 'kb/ontology/relations', method: 'get', params: classId ? { classId } : {} });
export const createOntRelation = (data) => request({ url: 'kb/ontology/relations', method: 'post', data, processing: false });
export const updateOntRelation = (id, data) =>
  request({ url: `kb/ontology/relations/${id}`, method: 'put', data, processing: false });
export const deleteOntRelation = (id) => request({ url: `kb/ontology/relations/${id}`, method: 'delete' });
