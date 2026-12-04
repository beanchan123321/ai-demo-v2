-- =====================================================================
-- V19__20261204_retire_direct_business_tools.sql
-- 彻底解耦后，TOOL 类型本体动作由 ontology-service 直连下游微服务执行，
-- ai_tool_registry 停用已迁移至 ont_action 的直连业务工具（admin_*/dw_*/kb_*/ontology_class_list），
-- 仅保留 5 个 ontology_* 运行时统一入口（及暂未本体化的 monitor_alert_query）。
-- =====================================================================
SET NAMES utf8mb4;

UPDATE `ai_tool_registry`
SET `enabled` = 0,
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` NOT IN (
    'ontology_resolve_context',
    'ontology_list_actions',
    'ontology_preview_objects',
    'ontology_action_dry_run',
    'ontology_action_dispatch',
    'monitor_alert_query'
);
