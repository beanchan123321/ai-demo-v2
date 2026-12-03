-- =====================================================================
-- V7__register_ontology_runtime_tools.sql
-- 注册 3 个本体运行时内置工具：ontology_preview_objects / ontology_action_dry_run / ontology_action_dispatch
-- 严禁将任何审批通过/签发审批票据接口注册进 ai_tool_registry
-- =====================================================================
SET NAMES utf8mb4;

INSERT INTO `ai_tool_registry` (
    `id`, `code`, `name`, `description`, `target_service`, `http_method`, `endpoint_path`,
    `input_schema_json`, `risk_level`, `required_perm`, `source_type`, `enabled`
) VALUES
(
    390100000000000301,
    'ontology_preview_objects',
    '受控预览本体对象数据',
    '调用 ontology-service 受控预览指定本体类的对象记录，自动应用行级组织隔离与列级脱敏规则',
    'ontology-service',
    'POST',
    '/api/ontology/classes/{code}/preview-objects',
    '{"type":"object","properties":{"classCode":{"type":"string","description":"本体类编码"},"keyword":{"type":"string","description":"搜索关键词"},"filters":{"type":"array","description":"结构化过滤条件"},"expandRelations":{"type":"boolean","default":false,"description":"是否展开关联对象"},"pageNum":{"type":"integer","default":1},"pageSize":{"type":"integer","default":10}},"required":["classCode"]}',
    'READ',
    'kb:ontology:view',
    'REST',
    1
),
(
    390100000000000302,
    'ontology_action_dry_run',
    '预演本体动作参数与权限',
    '调用 ontology-service 预演指定本体动作的参数映射、权限校验及是否需要人工审批票据（不实际落库）',
    'ontology-service',
    'POST',
    '/api/ontology/actions/{actionCode}/dry-run',
    '{"type":"object","properties":{"actionCode":{"type":"string","description":"本体动作编码"},"params":{"type":"object","description":"动作业务参数"}},"required":["actionCode"]}',
    'READ',
    'kb:ontology:view',
    'REST',
    1
),
(
    390100000000000303,
    'ontology_action_dispatch',
    '分派执行本体动作',
    '高危受控执行：分派执行本体动作（强制携带幂等键）；若返回 PENDING_APPROVAL 与 approvalTicketId，必须立即中止并交由人工审批',
    'ontology-service',
    'POST',
    '/api/ontology/actions/{actionCode}/dispatch',
    '{"type":"object","properties":{"actionCode":{"type":"string","description":"本体动作编码"},"params":{"type":"object","description":"动作业务参数"},"approvalTicketId":{"type":"string","description":"已批准的审批票据ID（仅人工审批后传入）"}},"required":["actionCode"]}',
    'HIGH',
    'kb:ontology:view',
    'REST',
    1
)
ON DUPLICATE KEY UPDATE
    `name` = VALUES(`name`),
    `description` = VALUES(`description`),
    `target_service` = VALUES(`target_service`),
    `http_method` = VALUES(`http_method`),
    `endpoint_path` = VALUES(`endpoint_path`),
    `input_schema_json` = VALUES(`input_schema_json`),
    `risk_level` = VALUES(`risk_level`),
    `required_perm` = VALUES(`required_perm`),
    `source_type` = VALUES(`source_type`),
    `enabled` = VALUES(`enabled`);
