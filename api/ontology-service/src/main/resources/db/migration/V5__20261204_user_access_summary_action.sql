-- =====================================================================
-- V5__20261204_user_access_summary_action.sql
-- 为 User 本体类补齐 query_user_access_summary 动作，使 admin-ops-specialist
-- 查询用户角色/角色组/权限概览时同样经过 ontology-service 鉴权与审计。
-- =====================================================================
SET NAMES utf8mb4;

INSERT INTO `ont_action` (
    `id`, `tenant_id`, `class_id`, `action_code`, `action_name`, `aliases_json`,
    `description`, `target_type`, `target_code`, `param_mapping_json`,
    `required_perm_code`, `require_approval`, `drift_status`, `enabled`,
    `risk_level`, `requires_confirmation`, `confusable_with`, `required_slots`
)
SELECT 2026120400000003107, 1, c.`id`, 'query_user_access_summary', '查询用户角色与权限概览',
       '["查用户权限","查用户角色","查角色组"]',
       '按用户名或ID实时查询用户所属部门、角色中文名、角色组与分模块功能权限（不含内部ID）',
       'TOOL', 'admin_user_access_summary', '{"username":"username","id":"id","userId":"id"}',
       'user:view', 0, 'SYNCED', 1, 'LOW', 0, NULL, '["username"]'
FROM `ont_class` c
WHERE c.`tenant_id` = 1 AND c.`code` = 'User' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_action` a WHERE a.`tenant_id` = 1 AND a.`action_code` = 'query_user_access_summary');
