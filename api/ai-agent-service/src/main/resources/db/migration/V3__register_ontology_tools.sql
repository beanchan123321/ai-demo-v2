-- =====================================================================
-- V3__register_ontology_tools.sql
-- 注册本体语义内置工具 ontology_resolve_context 与 ontology_list_actions
-- =====================================================================
SET NAMES utf8mb4;

INSERT INTO `ai_tool_registry` (`id`, `code`, `name`, `description`, `target_service`, `http_method`, `endpoint_path`, `input_schema_json`, `risk_level`, `required_perm`, `source_type`, `enabled`)
VALUES
  (2026113001000000101, 'ontology_resolve_context', '解析本体统一语义上下文', '根据本体类编码获取属性、指标口径、1~2跳关系、三绑定与可执行动作上下文。', 'ontology-service', 'GET', '/api/ontology/classes/{classCode}/semantic-context', '{"type":"object","properties":{"classCode":{"type":"string","description":"本体概念类编码"}},"required":["classCode"]}', 'READ', 'kb:ontology:view', 'REST', 1),
  (2026113001000000102, 'ontology_list_actions', '查询本体可执行动作清单', '按本体类查询租户已启用且受权的可执行动作定义与审批要求。', 'ontology-service', 'POST', '/api/ontology/actions/list', '{"type":"object","properties":{"classId":{"type":"integer","description":"可选本体类ID"}}}', 'READ', 'kb:ontology:view', 'REST', 1)
ON DUPLICATE KEY UPDATE
  `name` = VALUES(`name`),
  `description` = VALUES(`description`),
  `target_service` = VALUES(`target_service`),
  `http_method` = VALUES(`http_method`),
  `endpoint_path` = VALUES(`endpoint_path`),
  `enabled` = VALUES(`enabled`);

INSERT INTO `ai_agent_tool_rel` (`id`, `tenant_id`, `agent_id`, `tool_code`)
VALUES
  (2026113006000000101, 1, 2026113003000000001, 'ontology_resolve_context'),
  (2026113006000000102, 1, 2026113003000000001, 'ontology_list_actions')
ON DUPLICATE KEY UPDATE `tool_code` = VALUES(`tool_code`);
