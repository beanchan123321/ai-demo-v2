import request from '../../utils/request';

/**
 * 知识库服务（kb-service Phase 0）统一 API 入口。
 * 网关路由前缀：/api/kb/**（网关 HTTP 方法白名单仅放行 GET/POST，故更新/删除统一走 POST .../update、.../delete）。
 */

// ---- 知识库空间 ----
export const getKbBasePage = (data) => request({ url: 'kb/bases/list', method: 'post', data: data || {} });
export const getVisibleSpaceTree = () => request({ url: 'kb/bases/visible-tree', method: 'post', data: {} });
export const getKbBase = (id) => request({ url: `kb/bases/${id}/detail`, method: 'post', data: {} });
export const createKbBase = (data) => request({ url: 'kb/bases', method: 'post', data, processing: false });
export const updateKbBase = (id, data) => request({ url: `kb/bases/${id}/update`, method: 'post', data, processing: false });
export const deleteKbBase = (id) => request({ url: `kb/bases/${id}/delete`, method: 'post' });

// ---- 文档分类树 ----
export const getCategoryTree = (kbId) => request({ url: 'kb/categories/tree', method: 'post', data: { kbId } });
export const createCategory = (data) => request({ url: 'kb/categories', method: 'post', data, processing: false });
export const updateCategory = (id, data) => request({ url: `kb/categories/${id}/update`, method: 'post', data, processing: false });
export const deleteCategory = (id) => request({ url: `kb/categories/${id}/delete`, method: 'post' });

// ---- 文档与切片 ----
export const getDocumentPage = (data) => request({ url: 'kb/documents/list', method: 'post', data: data || {} });
export const createDocument = (data) => request({ url: 'kb/documents', method: 'post', data, processing: false });
export const updateDocument = (id, data) => request({ url: `kb/documents/${id}/update`, method: 'post', data, processing: false });
export const deleteDocument = (id) => request({ url: `kb/documents/${id}/delete`, method: 'post' });

export const getChunkList = (docId) => request({ url: `kb/documents/${docId}/chunks`, method: 'post', data: {} });
export const autoChunkDocument = (docId, data) =>
  request({ url: `kb/documents/${docId}/auto-chunk`, method: 'post', data, processing: false });

// ---- 通用审批 ----
export const submitApproval = (bizType, bizId, comment) =>
  request({ url: `kb/approvals/${bizType}/${bizId}/submit`, method: 'post', data: { comment } });
export const approveBiz = (bizType, bizId, comment) =>
  request({ url: `kb/approvals/${bizType}/${bizId}/approve`, method: 'post', data: { comment } });
export const rejectBiz = (bizType, bizId, comment) =>
  request({ url: `kb/approvals/${bizType}/${bizId}/reject`, method: 'post', data: { comment } });
export const getApprovalHistory = (bizType, bizId) =>
  request({ url: `kb/approvals/${bizType}/${bizId}/history`, method: 'post', data: {} });

// ---- 知识全景洞察（支持 AbortController signal） ----
export const getInsightsOverview = (data, config = {}) =>
  request({ url: 'kb/insights/overview', method: 'post', data: data || {}, ...config });
export const getInsightsCategoryDistribution = (data, config = {}) =>
  request({ url: 'kb/insights/category-distribution', method: 'post', data: data || {}, ...config });
export const getInsightsKeywordDistribution = (data, config = {}) =>
  request({ url: 'kb/insights/keyword-distribution', method: 'post', data: data || {}, ...config });
export const getInsightsContentDistribution = (data, config = {}) =>
  request({ url: 'kb/insights/content-distribution', method: 'post', data: data || {}, ...config });
export const getInsightsTopicGraph = (data, config = {}) =>
  request({ url: 'kb/insights/topic-graph', method: 'post', data: data || {}, ...config });

// ---- LLM Wiki 管理 ----
export const getWikiPageList = (data, config = {}) =>
  request({ url: 'kb/wiki/pages/list', method: 'post', data: data || {}, ...config });
export const getWikiPageDetail = (id, config = {}) =>
  request({ url: `kb/wiki/pages/${id}/detail`, method: 'post', data: {}, ...config });
export const updateWikiPage = (id, data) =>
  request({ url: `kb/wiki/pages/${id}/update`, method: 'post', data, processing: false });
export const resynthesizeWikiPage = (id) =>
  request({ url: `kb/wiki/pages/${id}/resynthesize`, method: 'post', processing: false });
export const submitWikiApproval = (id, comment) =>
  request({ url: `kb/wiki/pages/${id}/submit-approval`, method: 'post', data: { comment }, processing: false });
export const acceptWikiDraft = (id) =>
  request({ url: `kb/wiki/pages/${id}/accept-draft`, method: 'post', processing: false });
export const keepWikiCurrent = (id) =>
  request({ url: `kb/wiki/pages/${id}/keep-current`, method: 'post', processing: false });
export const toggleWikiLock = (id, locked) =>
  request({ url: `kb/wiki/pages/${id}/toggle-lock`, method: 'post', data: { locked }, processing: false });
export const retryDocSemantic = (id) =>
  request({ url: `kb/documents/${id}/retry-semantic`, method: 'post', processing: false });

// ---- RAG 检索命中调试 ----
export const debugKbRetrieval = (data) =>
  request({ url: 'kb/retrieval/debug', method: 'post', data, processing: false });

// ---- 文档版本替换与归档 ----
export const uploadDocument = (formData) =>
  request({ url: 'kb/documents/upload', method: 'post', data: formData, processing: false });
export const uploadNewDocVersion = (id, formData) =>
  request({ url: `kb/documents/${id}/new-version`, method: 'post', data: formData, processing: false });
export const archiveDocument = (id) =>
  request({ url: `kb/documents/${id}/archive`, method: 'post', processing: false });
export const getDocVersions = (id) =>
  request({ url: `kb/documents/${id}/versions`, method: 'post', data: {} });

// ---- RAG 黄金评测集 ----
export const listEvalCases = (data) => request({ url: 'kb/eval/cases/list', method: 'post', data });
export const createEvalCase = (data) => request({ url: 'kb/eval/cases', method: 'post', data, processing: false });
export const updateEvalCase = (id, data) => request({ url: `kb/eval/cases/${id}/update`, method: 'post', data, processing: false });
export const deleteEvalCase = (id) => request({ url: `kb/eval/cases/${id}/delete`, method: 'post', processing: false });
export const runEval = (kbId) => request({ url: 'kb/eval/runs', method: 'post', data: { kbId }, processing: false });
export const listEvalRuns = (data) => request({ url: 'kb/eval/runs/list', method: 'post', data });
export const compareEvalRuns = (data) => request({ url: 'kb/eval/runs/compare', method: 'post', data });
