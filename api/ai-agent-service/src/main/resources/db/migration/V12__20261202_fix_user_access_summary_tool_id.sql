-- =====================================================================
-- V12__20261202_fix_user_access_summary_tool_id.sql
-- 修复 V11 中 id=390100000000000116 与 admin_role_group_delete 冲突问题：
-- 1. 恢复 390100000000000116 为 admin_role_group_delete 原始定义
-- 2. 使用新主键 390100000000000401 注册 admin_user_access_summary
-- =====================================================================
SET NAMES utf8mb4;

UPDATE `ai_tool_registry`
SET `name` = '删除角色组',
    `description` = '调用 admin-api 逻辑删除指定角色组',
    `target_service` = 'admin-api',
    `http_method` = 'POST',
    `endpoint_path` = '/api/admin/role-group/delete',
    `input_schema_json` = '{"type":"object","properties":{"id":{"type":"integer","description":"角色组ID"}},"required":["id"]}',
    `risk_level` = 'HIGH',
    `required_perm` = 'role-group:delete',
    `ontology_class_code` = 'RoleGroup',
    `source_type` = 'REST',
    `enabled` = 1
WHERE `id` = 390100000000000116
  AND `code` = 'admin_role_group_delete';

INSERT INTO `ai_tool_registry` (
    `id`, `code`, `name`, `description`, `target_service`, `http_method`, `endpoint_path`,
    `input_schema_json`, `risk_level`, `required_perm`, `ontology_class_code`, `source_type`, `enabled`
) VALUES (
    390100000000000401,
    'admin_user_access_summary',
    '查询用户角色与功能权限概览',
    '调用 admin-api 按 username 或 id 实时查询用户所属部门、角色中文名称、所属角色组及按功能模块归类的全部权限名称（不含任何内部ID）',
    'admin-api',
    'POST',
    '/api/admin/user/access-summary',
    '{"type":"object","properties":{"username":{"type":"string","description":"用户名（如 bean2）"},"id":{"type":"integer","description":"用户ID（可选，优先传 username）"}}}',
    'READ',
    'user:view',
    'User',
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
    `ontology_class_code` = VALUES(`ontology_class_code`),
    `source_type` = VALUES(`source_type`),
    `enabled` = VALUES(`enabled`);
