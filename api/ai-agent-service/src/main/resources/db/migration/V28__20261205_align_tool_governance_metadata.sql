-- =====================================================================
-- V28__20261205_align_tool_governance_metadata.sql
-- B6-4（G1 / G6 / G7 / G15）：工具注册表治理元数据与本体动作对齐。
--
-- 背景：V19 之后业务动作的唯一治理面是 kb_service.ont_action，ai_tool_registry
-- 中对应的直连工具全部 enabled=0，仅保留注册行用于追溯与审计。但两表的
-- 风险等级与权限码长期不一致，导致「工具清单」展示的治理信息不可信：
--   1. 8 个写动作在工具表被降为 MEDIUM（本体动作为 HIGH）；
--   2. kb_wiki_lookup 工具侧 required_perm 为空；
--   3. dw_ai_dataset_catalog 完全没有注册行（V19 只 UPDATE 未补齐）；
--   4. dw_datasource_validate 风险等级为 LOW，不在 READ/MEDIUM/HIGH 词表内。
--
-- 词表映射（与 ai-agent.tool-governance.risk-level-equivalents 一致）：
--   ont_action.LOW    -> ai_tool_registry.READ
--   ont_action.MEDIUM -> ai_tool_registry.MEDIUM
--   ont_action.HIGH   -> ai_tool_registry.HIGH
--
-- 约束：本迁移只改元数据，不改 enabled（V19 的停用结论保持不变）；
-- 所有语句幂等，重复执行不会产生额外变更。
--
-- 定位：这里枚举的是「历史上确实写错的那几行」，属于一次性数据修复；后续新增动作或
-- 再次出现漂移，由 POST /api/agent/tools/governance-align 按本体动作目录动态对齐，
-- 不再新增按业务编码枚举的迁移。
-- =====================================================================
SET NAMES utf8mb4;

-- 1. 写动作风险等级：MEDIUM -> HIGH（与 ont_action 对齐）
UPDATE `ai_tool_registry`
SET `risk_level` = 'HIGH',
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` IN (
    'admin_dept_create',
    'admin_dept_update',
    'admin_role_assign_menus',
    'admin_role_create',
    'admin_role_group_create',
    'admin_user_update',
    'kb_document_archive',
    'kb_reindex_document'
)
  AND `risk_level` <> 'HIGH';

-- 2. 非法风险等级：LOW -> READ（与 ont_action 的 LOW 经映射后的取值一致）
UPDATE `ai_tool_registry`
SET `risk_level` = 'READ',
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'dw_datasource_validate'
  AND `risk_level` = 'LOW';

-- 3. 权限码补齐：kb_wiki_lookup 与本体动作 kb:wiki:view 对齐
UPDATE `ai_tool_registry`
SET `required_perm` = 'kb:wiki:view',
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'kb_wiki_lookup'
  AND (`required_perm` IS NULL OR `required_perm` = '');

-- 4. 注册行补齐：dw_ai_dataset_catalog（本体动作 dw_dataset_catalog 的目标）
--    行保持 enabled=0：动作已由 ontology-service 直连执行，此行的作用是让
--    target_code 可追溯，而不是重新启用直连工具。
INSERT INTO `ai_tool_registry` (
    `id`, `code`, `name`, `description`, `target_service`, `http_method`, `endpoint_path`,
    `input_schema_json`, `request_body_template`, `risk_level`, `required_perm`,
    `ontology_class_code`, `source_type`, `mcp_server_id`, `enabled`
)
SELECT
    2026120500000005002,
    'dw_ai_dataset_catalog',
    '获取数据集本体目录',
    '本体动作 dw_dataset_catalog 的目标端点：按 datasetId / datasetOrTable / keyword 取数据集目录（含字段语义）',
    'data-warehouse',
    'POST',
    '/internal/ontology/dataset-catalog',
    '{"type":"object","properties":{"datasetId":{"type":"integer"},"datasetOrTable":{"type":"string"},"keyword":{"type":"string"},"pageNum":{"type":"integer","default":1},"pageSize":{"type":"integer","default":50},"includeFields":{"type":"boolean","default":true}}}',
    NULL,
    'READ',
    'warehouse:dataset:view',
    'DwDataset',
    'REST',
    NULL,
    0
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `ai_tool_registry` WHERE `code` = 'dw_ai_dataset_catalog'
);
