-- 对齐 KB 已有工具、新增 6 个 KB 治理平台工具、并停用指向 kb-service 旧本体树的 ontology_class_list
UPDATE ai_tool_registry
SET risk_level = 'HIGH'
WHERE code = 'kb_wiki_resynthesize' AND risk_level = 'WRITE';

UPDATE ai_tool_registry
SET enabled = 0,
    description = '已停用：请改用 ontology-service 本体中枢统一接口'
WHERE code = 'ontology_class_list' AND target_service = 'kb-service';

INSERT INTO ai_tool_registry (
    id, code, name, description, target_service, http_method, endpoint_path,
    input_schema_json, risk_level, required_perm, ontology_class_code, source_type, enabled
) VALUES
(
    390100000000000201,
    'kb_document_detail',
    '查询知识文档详情',
    '调用 kb-service 查询指定文档的元数据、所属空间、分类、分享范围与审批/同步状态',
    'kb-service',
    'POST',
    '/api/kb/documents/{id}/detail',
    '{"type":"object","properties":{"id":{"type":"integer","description":"文档ID"}},"required":["id"]}',
    'READ',
    'kb:doc:view',
    'Document',
    'REST',
    1
),
(
    390100000000000202,
    'kb_document_archive',
    '归档知识文档',
    '调用 kb-service 将指定现行文档归档（变更生命周期状态为 ARCHIVED）',
    'kb-service',
    'POST',
    '/api/kb/documents/{id}/archive',
    '{"type":"object","properties":{"id":{"type":"integer","description":"文档ID"}},"required":["id"]}',
    'MEDIUM',
    'kb:doc:edit',
    'Document',
    'REST',
    1
),
(
    390100000000000203,
    'kb_reindex_document',
    '重建单篇文档索引',
    '调用 kb-service 触发单篇已审批文档的向量/全文/图谱索引重建',
    'kb-service',
    'POST',
    '/api/kb/admin/reindex/doc/{docId}',
    '{"type":"object","properties":{"docId":{"type":"integer","description":"文档ID"}},"required":["docId"]}',
    'MEDIUM',
    'kb:doc:edit',
    'Document',
    'REST',
    1
),
(
    390100000000000204,
    'kb_reindex_space',
    '重建知识空间全量索引',
    '高危写操作：调用 kb-service 触发整个知识空间下所有已审批文档的索引重建',
    'kb-service',
    'POST',
    '/api/kb/admin/reindex/kb/{kbId}',
    '{"type":"object","properties":{"kbId":{"type":"integer","description":"知识库空间ID"}},"required":["kbId"]}',
    'HIGH',
    'kb:base:edit',
    'KnowledgeBase',
    'REST',
    1
),
(
    390100000000000205,
    'kb_approval_approve',
    '审批通过知识资产',
    '高危写操作：调用 kb-service 审批通过指定文档或 Wiki 词条并触发入库/合成流水线',
    'kb-service',
    'POST',
    '/api/kb/approvals/{bizType}/{bizId}/approve',
    '{"type":"object","properties":{"bizType":{"type":"string","enum":["DOC","WIKI"],"description":"业务类型"},"bizId":{"type":"integer","description":"文档或Wiki词条ID"},"comment":{"type":"string","description":"审批意见"}},"required":["bizType","bizId"]}',
    'HIGH',
    'kb:doc:approve',
    'Document',
    'REST',
    1
),
(
    390100000000000206,
    'kb_approval_reject',
    '审批驳回知识资产',
    '高危写操作：调用 kb-service 驳回指定文档或 Wiki 词条审批请求并记录意见',
    'kb-service',
    'POST',
    '/api/kb/approvals/{bizType}/{bizId}/reject',
    '{"type":"object","properties":{"bizType":{"type":"string","enum":["DOC","WIKI"],"description":"业务类型"},"bizId":{"type":"integer","description":"文档或Wiki词条ID"},"comment":{"type":"string","description":"驳回理由"}},"required":["bizType","bizId"]}',
    'HIGH',
    'kb:doc:approve',
    'Document',
    'REST',
    1
)
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    description = VALUES(description),
    target_service = VALUES(target_service),
    http_method = VALUES(http_method),
    endpoint_path = VALUES(endpoint_path),
    input_schema_json = VALUES(input_schema_json),
    risk_level = VALUES(risk_level),
    required_perm = VALUES(required_perm),
    ontology_class_code = VALUES(ontology_class_code),
    source_type = VALUES(source_type),
    enabled = VALUES(enabled);
