import request from '../../utils/request';

/**
 * 知识库服务（kb-service Phase 0）统一 API 入口。
 * 网关路由前缀：/api/kb/**（网关 HTTP 方法白名单仅放行 GET/POST，故更新/删除统一走 POST .../update、.../delete）。
 */

// ---- 知识库空间 ----
export const getKbBasePage = (params) => request({ url: 'kb/bases', method: 'get', params });
export const getKbBase = (id) => request({ url: `kb/bases/${id}`, method: 'get' });
export const createKbBase = (data) => request({ url: 'kb/bases', method: 'post', data, processing: false });
export const updateKbBase = (id, data) => request({ url: `kb/bases/${id}/update`, method: 'post', data, processing: false });
export const deleteKbBase = (id) => request({ url: `kb/bases/${id}/delete`, method: 'post' });

// ---- 文档分类树 ----
export const getCategoryTree = (kbId) => request({ url: 'kb/categories/tree', method: 'get', params: { kbId } });
export const createCategory = (data) => request({ url: 'kb/categories', method: 'post', data, processing: false });
export const updateCategory = (id, data) => request({ url: `kb/categories/${id}/update`, method: 'post', data, processing: false });
export const deleteCategory = (id) => request({ url: `kb/categories/${id}/delete`, method: 'post' });

// ---- 文档与切片 ----
export const getDocumentPage = (params) => request({ url: 'kb/documents', method: 'get', params });
export const createDocument = (data) => request({ url: 'kb/documents', method: 'post', data, processing: false });
export const updateDocument = (id, data) => request({ url: `kb/documents/${id}/update`, method: 'post', data, processing: false });
export const deleteDocument = (id) => request({ url: `kb/documents/${id}/delete`, method: 'post' });

export const getChunkList = (docId) => request({ url: `kb/documents/${docId}/chunks`, method: 'get' });
export const addChunk = (docId, data) => request({ url: `kb/documents/${docId}/chunks`, method: 'post', data, processing: false });
export const updateChunk = (id, data) => request({ url: `kb/chunks/${id}/update`, method: 'post', data, processing: false });
export const deleteChunk = (id) => request({ url: `kb/chunks/${id}/delete`, method: 'post' });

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
export const updateOntClass = (id, data) => request({ url: `kb/ontology/classes/${id}/update`, method: 'post', data, processing: false });
export const deleteOntClass = (id) => request({ url: `kb/ontology/classes/${id}/delete`, method: 'post' });

export const getOntProperties = (classId) => request({ url: `kb/ontology/classes/${classId}/properties`, method: 'get' });
export const createOntProperty = (classId, data) =>
  request({ url: `kb/ontology/classes/${classId}/properties`, method: 'post', data, processing: false });
export const updateOntProperty = (id, data) =>
  request({ url: `kb/ontology/properties/${id}/update`, method: 'post', data, processing: false });
export const deleteOntProperty = (id) => request({ url: `kb/ontology/properties/${id}/delete`, method: 'post' });

export const getOntRelations = (classId) =>
  request({ url: 'kb/ontology/relations', method: 'get', params: classId ? { classId } : {} });
export const createOntRelation = (data) => request({ url: 'kb/ontology/relations', method: 'post', data, processing: false });
export const updateOntRelation = (id, data) =>
  request({ url: `kb/ontology/relations/${id}/update`, method: 'post', data, processing: false });
export const deleteOntRelation = (id) => request({ url: `kb/ontology/relations/${id}/delete`, method: 'post' });
export const autoChunkDocument = (docId, data) =>
  request({ url: `kb/documents/${docId}/auto-chunk`, method: 'post', data, processing: false });
