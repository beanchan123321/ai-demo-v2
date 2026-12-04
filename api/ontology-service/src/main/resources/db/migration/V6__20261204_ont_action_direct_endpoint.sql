-- =====================================================================
-- V6__20261204_ont_action_direct_endpoint.sql
-- 彻底解耦 ontology-service 与 ai-agent-service：
--   1. 为 ont_action 增加 target_service / http_method / endpoint_path 三列
--   2. 回填全部 TOOL 类型动作的直连微服务端点，使 ontology-service 直接调度下游服务
-- =====================================================================
SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS `sp_ont_action_add_col_if_missing`;
DELIMITER //
CREATE PROCEDURE `sp_ont_action_add_col_if_missing`(
  IN p_col VARCHAR(64),
  IN p_def VARCHAR(512)
)
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ont_action' AND COLUMN_NAME = p_col
  ) THEN
    SET @sql = CONCAT('ALTER TABLE `ont_action` ADD COLUMN `', p_col, '` ', p_def);
    PREPARE stmt FROM @sql;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;
  END IF;
END//
DELIMITER ;

CALL `sp_ont_action_add_col_if_missing`('target_service', 'varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT ''目标微服务(admin-api/data-warehouse/kb-service/monitor-service/ai-gateway-service)''');
CALL `sp_ont_action_add_col_if_missing`('http_method', 'varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT ''POST'' COMMENT ''HTTP方法(GET/POST)''');
CALL `sp_ont_action_add_col_if_missing`('endpoint_path', 'varchar(256) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT ''下游微服务REST路径''');

DROP PROCEDURE IF EXISTS `sp_ont_action_add_col_if_missing`;

-- 回填全部 TOOL 动作直连微服务端点
UPDATE `ont_action` SET `target_service` = 'admin-api', `http_method` = 'POST', `endpoint_path` = CASE `action_code`
  WHEN 'assign_role_menus' THEN '/api/admin/role/menus'
  WHEN 'assign_role_permissions' THEN '/api/admin/role/permissions'
  WHEN 'assign_role_users' THEN '/api/admin/role/users'
  WHEN 'create_dept' THEN '/api/admin/dept'
  WHEN 'create_role' THEN '/api/admin/role'
  WHEN 'create_role_group' THEN '/api/admin/role-group'
  WHEN 'delete_dept' THEN '/api/admin/dept/delete'
  WHEN 'delete_role_group' THEN '/api/admin/role-group/delete'
  WHEN 'query_dept_detail' THEN '/api/admin/dept/detail'
  WHEN 'query_permission_detail' THEN '/api/admin/permission/detail'
  WHEN 'query_role_detail' THEN '/api/admin/role/detail'
  WHEN 'query_role_group_detail' THEN '/api/admin/role-group/detail'
  WHEN 'query_user_access_summary' THEN '/api/admin/user/access-summary'
  WHEN 'query_user_realtime_detail' THEN '/api/admin/user/detail'
  WHEN 'toggle_user_status' THEN '/api/admin/user/status'
  WHEN 'update_dept' THEN '/api/admin/dept/update'
  WHEN 'update_permission' THEN '/api/admin/permission/update'
  WHEN 'update_role_group' THEN '/api/admin/role-group/update'
  WHEN 'update_user' THEN '/api/admin/user/update'
  ELSE `endpoint_path` END
WHERE `target_type` = 'TOOL' AND `action_code` IN (
  'assign_role_menus','assign_role_permissions','assign_role_users','create_dept','create_role','create_role_group',
  'delete_dept','delete_role_group','query_dept_detail','query_permission_detail','query_role_detail',
  'query_role_group_detail','query_user_access_summary','query_user_realtime_detail','toggle_user_status',
  'update_dept','update_permission','update_role_group','update_user'
);

UPDATE `ont_action` SET `target_service` = 'data-warehouse',
  `http_method` = CASE `action_code` WHEN 'dw_dataset_list' THEN 'GET' ELSE 'POST' END,
  `endpoint_path` = CASE `action_code`
  WHEN 'dw_dataset_digest' THEN '/api/warehouse/ai/digest'
  WHEN 'dw_dataset_fields' THEN '/api/warehouse/ai/datasets/fields'
  WHEN 'dw_dataset_list' THEN '/api/warehouse/ai/datasets'
  WHEN 'dw_dataset_query' THEN '/api/warehouse/ai/query'
  WHEN 'dw_dataset_recommend' THEN '/api/warehouse/ai/recommend'
  WHEN 'dw_dataset_schema' THEN '/api/warehouse/ai/schema'
  WHEN 'dw_datasource_validate' THEN '/api/warehouse/datasource/validate/saved'
  WHEN 'dw_materialized_config_detail' THEN '/api/warehouse/materialized/config/detail'
  WHEN 'dw_materialized_refresh' THEN '/api/warehouse/materialized/refresh'
  WHEN 'dw_sync_task_start' THEN '/api/warehouse/sync/start'
  WHEN 'dw_sync_task_status' THEN '/api/warehouse/sync/status'
  WHEN 'dw_sync_task_stop' THEN '/api/warehouse/sync/stop'
  ELSE `endpoint_path` END
WHERE `target_type` = 'TOOL' AND `action_code` LIKE 'dw\_%';

UPDATE `ont_action` SET `target_service` = 'kb-service', `http_method` = 'POST', `endpoint_path` = CASE `action_code`
  WHEN 'kb_approval_approve' THEN '/api/kb/approvals/{bizType}/{bizId}/approve'
  WHEN 'kb_approval_reject' THEN '/api/kb/approvals/{bizType}/{bizId}/reject'
  WHEN 'kb_document_archive' THEN '/api/kb/documents/{id}/archive'
  WHEN 'kb_document_detail' THEN '/api/kb/documents/{id}/detail'
  WHEN 'kb_hybrid_search' THEN '/api/kb/retrieval/debug'
  WHEN 'kb_reindex_document' THEN '/api/kb/admin/reindex/doc/{docId}'
  WHEN 'kb_reindex_space' THEN '/api/kb/admin/reindex/kb/{kbId}'
  WHEN 'kb_wiki_lookup' THEN '/api/kb/wiki/pages/list'
  WHEN 'kb_wiki_resynthesize' THEN '/api/kb/wiki/pages/{id}/resynthesize'
  ELSE `endpoint_path` END
WHERE `target_type` = 'TOOL' AND `action_code` LIKE 'kb\_%';
