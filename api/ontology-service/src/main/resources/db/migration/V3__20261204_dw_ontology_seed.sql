-- ============================================================================
-- V3: 数仓域本体建模（ADV-181）。参照 admin 域（User/Department/Role/Permission/RoleGroup）：
--     5 类 + 属性(=ADS 列) + 3 关系 + 数据绑定(ds:<datasetId>) + 6 Action。
-- 依赖：data-warehouse V4 已注册 05_数仓元数据域数据集；ai-agent-service V14 已注册 dw_* 工具。
-- 幂等：全部 WHERE NOT EXISTS。tenant_id=1。不创建版本快照（由本体中枢『发布版本』生成）。
-- ============================================================================
SET NAMES utf8mb4;

-- ---- DwDatasource 数据源
INSERT INTO `ont_class` (`id`, `tenant_id`, `parent_id`, `code`, `name`, `version`, `approval_status`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `is_platform_base`)
SELECT 2026120400000003001, 1, 0, 'DwDatasource', '数据源', 1, 'DRAFT', 0, 1, 1, '["数仓数据源", "连接配置"]', 0
WHERE NOT EXISTS (SELECT 1 FROM `ont_class` WHERE `tenant_id` = 1 AND `code` = 'DwDatasource' AND `deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003006, 1, c.`id`, 'id', '数据源ID', 'INT', 1, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDatasource' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'id' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003007, 1, c.`id`, 'name', '数据源名称', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDatasource' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'name' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003008, 1, c.`id`, 'description', '描述', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDatasource' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'description' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003009, 1, c.`id`, 'type', '数据源类型', 'ENUM', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDatasource' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'type' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003010, 1, c.`id`, 'status', '连通状态', 'ENUM', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDatasource' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'status' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003011, 1, c.`id`, 'version', '版本', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDatasource' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'version' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003012, 1, c.`id`, 'create_by', '创建人', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDatasource' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'create_by' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003013, 1, c.`id`, 'update_time', '更新时间', 'DATETIME', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDatasource' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'update_time' AND p.`deleted` = 0);
INSERT INTO `ont_data_binding` (`id`, `tenant_id`, `class_id`, `source_service`, `dataset_or_table`, `primary_key_field`, `display_field`, `field_mapping_json`, `row_scope_field`, `mask_rule_codes_json`, `drift_status`, `enabled`)
SELECT 2026120400000003014, 1, c.`id`, 'data-warehouse', 'ds:2026120400000002101', 'id', 'name', '{"bindingRole":"primary"}', NULL, '[]', 'SYNCED', 1
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDatasource' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_data_binding` b WHERE b.`tenant_id` = 1 AND b.`class_id` = c.`id` AND b.`dataset_or_table` = 'ds:2026120400000002101');

-- ---- DwDataset 数据集
INSERT INTO `ont_class` (`id`, `tenant_id`, `parent_id`, `code`, `name`, `version`, `approval_status`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `is_platform_base`)
SELECT 2026120400000003002, 1, 0, 'DwDataset', '数据集', 1, 'DRAFT', 0, 1, 1, '["数仓数据集", "语义数据集"]', 0
WHERE NOT EXISTS (SELECT 1 FROM `ont_class` WHERE `tenant_id` = 1 AND `code` = 'DwDataset' AND `deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003015, 1, c.`id`, 'id', '数据集ID', 'INT', 1, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDataset' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'id' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003016, 1, c.`id`, 'name', '数据集名称', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDataset' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'name' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003017, 1, c.`id`, 'group_id', '分组ID', 'INT', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDataset' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'group_id' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003018, 1, c.`id`, 'group_name', '分组名称', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDataset' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'group_name' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003019, 1, c.`id`, 'datasource_id', '数据源ID', 'INT', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDataset' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'datasource_id' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003020, 1, c.`id`, 'datasource_name', '数据源名称', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDataset' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'datasource_name' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003021, 1, c.`id`, 'type', '数据集类型', 'ENUM', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDataset' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'type' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003022, 1, c.`id`, 'doris_sync', '是否Doris同步', 'ENUM', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDataset' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'doris_sync' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003023, 1, c.`id`, 'doris_table', 'Doris表名', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDataset' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'doris_table' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003024, 1, c.`id`, 'update_time', '更新时间', 'DATETIME', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDataset' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'update_time' AND p.`deleted` = 0);
INSERT INTO `ont_data_binding` (`id`, `tenant_id`, `class_id`, `source_service`, `dataset_or_table`, `primary_key_field`, `display_field`, `field_mapping_json`, `row_scope_field`, `mask_rule_codes_json`, `drift_status`, `enabled`)
SELECT 2026120400000003025, 1, c.`id`, 'data-warehouse', 'ds:2026120400000002102', 'id', 'name', '{"bindingRole":"primary"}', NULL, '[]', 'SYNCED', 1
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDataset' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_data_binding` b WHERE b.`tenant_id` = 1 AND b.`class_id` = c.`id` AND b.`dataset_or_table` = 'ds:2026120400000002102');

-- ---- DwSyncTask 同步任务
INSERT INTO `ont_class` (`id`, `tenant_id`, `parent_id`, `code`, `name`, `version`, `approval_status`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `is_platform_base`)
SELECT 2026120400000003003, 1, 0, 'DwSyncTask', '同步任务', 1, 'DRAFT', 0, 1, 1, '["CDC任务", "数据同步任务"]', 0
WHERE NOT EXISTS (SELECT 1 FROM `ont_class` WHERE `tenant_id` = 1 AND `code` = 'DwSyncTask' AND `deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003026, 1, c.`id`, 'id', '任务ID', 'INT', 1, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'id' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003027, 1, c.`id`, 'name', '任务名称', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'name' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003028, 1, c.`id`, 'source_datasource_id', '源数据源ID', 'INT', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'source_datasource_id' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003029, 1, c.`id`, 'source_datasource_name', '源数据源名称', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'source_datasource_name' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003030, 1, c.`id`, 'source_table', '源表', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'source_table' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003031, 1, c.`id`, 'target_table', '目标表', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'target_table' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003032, 1, c.`id`, 'sync_mode', '同步模式', 'ENUM', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'sync_mode' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003033, 1, c.`id`, 'status', '运行状态', 'ENUM', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'status' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003034, 1, c.`id`, 'last_sync_time', '最近同步时间', 'DATETIME', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'last_sync_time' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003035, 1, c.`id`, 'sync_count', '累计同步行数', 'INT', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'sync_count' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003036, 1, c.`id`, 'update_time', '更新时间', 'DATETIME', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'update_time' AND p.`deleted` = 0);
INSERT INTO `ont_data_binding` (`id`, `tenant_id`, `class_id`, `source_service`, `dataset_or_table`, `primary_key_field`, `display_field`, `field_mapping_json`, `row_scope_field`, `mask_rule_codes_json`, `drift_status`, `enabled`)
SELECT 2026120400000003037, 1, c.`id`, 'data-warehouse', 'ds:2026120400000002103', 'id', 'name', '{"bindingRole":"primary"}', NULL, '[]', 'SYNCED', 1
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_data_binding` b WHERE b.`tenant_id` = 1 AND b.`class_id` = c.`id` AND b.`dataset_or_table` = 'ds:2026120400000002103');

-- ---- DwMaterializedTable 物化表
INSERT INTO `ont_class` (`id`, `tenant_id`, `parent_id`, `code`, `name`, `version`, `approval_status`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `is_platform_base`)
SELECT 2026120400000003004, 1, 0, 'DwMaterializedTable', '物化表', 1, 'DRAFT', 0, 1, 1, '["ADS物化表", "物化任务"]', 0
WHERE NOT EXISTS (SELECT 1 FROM `ont_class` WHERE `tenant_id` = 1 AND `code` = 'DwMaterializedTable' AND `deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003038, 1, c.`id`, 'id', '物化表ID', 'INT', 1, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwMaterializedTable' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'id' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003039, 1, c.`id`, 'table_name', '物化表名', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwMaterializedTable' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'table_name' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003040, 1, c.`id`, 'description', '说明', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwMaterializedTable' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'description' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003041, 1, c.`id`, 'sort_order', '刷新顺序', 'INT', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwMaterializedTable' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'sort_order' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003042, 1, c.`id`, 'enabled', '是否启用', 'ENUM', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwMaterializedTable' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'enabled' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003043, 1, c.`id`, 'refresh_interval', '刷新间隔(秒)', 'INT', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwMaterializedTable' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'refresh_interval' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003044, 1, c.`id`, 'update_time', '更新时间', 'DATETIME', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwMaterializedTable' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'update_time' AND p.`deleted` = 0);
INSERT INTO `ont_data_binding` (`id`, `tenant_id`, `class_id`, `source_service`, `dataset_or_table`, `primary_key_field`, `display_field`, `field_mapping_json`, `row_scope_field`, `mask_rule_codes_json`, `drift_status`, `enabled`)
SELECT 2026120400000003045, 1, c.`id`, 'data-warehouse', 'ds:2026120400000002104', 'id', 'table_name', '{"bindingRole":"primary"}', NULL, '[]', 'SYNCED', 1
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwMaterializedTable' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_data_binding` b WHERE b.`tenant_id` = 1 AND b.`class_id` = c.`id` AND b.`dataset_or_table` = 'ds:2026120400000002104');

-- ---- DwPublishedApi 已发布接口
INSERT INTO `ont_class` (`id`, `tenant_id`, `parent_id`, `code`, `name`, `version`, `approval_status`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `is_platform_base`)
SELECT 2026120400000003005, 1, 0, 'DwPublishedApi', '已发布接口', 1, 'DRAFT', 0, 1, 1, '["数据集接口", "开放接口"]', 0
WHERE NOT EXISTS (SELECT 1 FROM `ont_class` WHERE `tenant_id` = 1 AND `code` = 'DwPublishedApi' AND `deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003046, 1, c.`id`, 'id', '接口ID', 'INT', 1, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwPublishedApi' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'id' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003047, 1, c.`id`, 'name', '接口名称', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwPublishedApi' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'name' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003048, 1, c.`id`, 'dataset_id', '数据集ID', 'INT', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwPublishedApi' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'dataset_id' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003049, 1, c.`id`, 'dataset_name', '数据集名称', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwPublishedApi' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'dataset_name' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003050, 1, c.`id`, 'api_code', '接口编码', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwPublishedApi' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'api_code' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003051, 1, c.`id`, 'description', '描述', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwPublishedApi' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'description' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003052, 1, c.`id`, 'status', '状态', 'ENUM', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwPublishedApi' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'status' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003053, 1, c.`id`, 'create_by', '创建人', 'STRING', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwPublishedApi' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'create_by' AND p.`deleted` = 0);
INSERT INTO `ont_property` (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`, `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`)
SELECT 2026120400000003054, 1, c.`id`, 'update_time', '更新时间', 'DATETIME', 0, 0, 1, 1, '[]', 'ATTRIBUTE'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwPublishedApi' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_property` p WHERE p.`tenant_id` = 1 AND p.`class_id` = c.`id` AND p.`code` = 'update_time' AND p.`deleted` = 0);
INSERT INTO `ont_data_binding` (`id`, `tenant_id`, `class_id`, `source_service`, `dataset_or_table`, `primary_key_field`, `display_field`, `field_mapping_json`, `row_scope_field`, `mask_rule_codes_json`, `drift_status`, `enabled`)
SELECT 2026120400000003055, 1, c.`id`, 'data-warehouse', 'ds:2026120400000002105', 'id', 'name', '{"bindingRole":"primary"}', NULL, '[]', 'SYNCED', 1
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwPublishedApi' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_data_binding` b WHERE b.`tenant_id` = 1 AND b.`class_id` = c.`id` AND b.`dataset_or_table` = 'ds:2026120400000002105');

-- ---- 关系
INSERT INTO `ont_relation` (`id`, `tenant_id`, `source_class_id`, `target_class_id`, `code`, `name`, `deleted`, `created_by`, `updated_by`, `aliases_json`)
SELECT 2026120400000003056, 1, s.`id`, t.`id`, 'BELONGS_TO_DATASOURCE', '所属数据源', 0, 1, 1, '[]'
FROM `ont_class` s JOIN `ont_class` t ON t.`tenant_id` = 1 AND t.`code` = 'DwDatasource' AND t.`deleted` = 0
WHERE s.`tenant_id` = 1 AND s.`code` = 'DwDataset' AND s.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_relation` r WHERE r.`tenant_id` = 1 AND r.`source_class_id` = s.`id` AND r.`target_class_id` = t.`id` AND r.`code` = 'BELONGS_TO_DATASOURCE' AND r.`deleted` = 0);
INSERT INTO `ont_relation` (`id`, `tenant_id`, `source_class_id`, `target_class_id`, `code`, `name`, `deleted`, `created_by`, `updated_by`, `aliases_json`)
SELECT 2026120400000003057, 1, s.`id`, t.`id`, 'SYNC_FROM', '来源数据源', 0, 1, 1, '[]'
FROM `ont_class` s JOIN `ont_class` t ON t.`tenant_id` = 1 AND t.`code` = 'DwDatasource' AND t.`deleted` = 0
WHERE s.`tenant_id` = 1 AND s.`code` = 'DwSyncTask' AND s.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_relation` r WHERE r.`tenant_id` = 1 AND r.`source_class_id` = s.`id` AND r.`target_class_id` = t.`id` AND r.`code` = 'SYNC_FROM' AND r.`deleted` = 0);
INSERT INTO `ont_relation` (`id`, `tenant_id`, `source_class_id`, `target_class_id`, `code`, `name`, `deleted`, `created_by`, `updated_by`, `aliases_json`)
SELECT 2026120400000003058, 1, s.`id`, t.`id`, 'PUBLISHES_DATASET', '发布数据集', 0, 1, 1, '[]'
FROM `ont_class` s JOIN `ont_class` t ON t.`tenant_id` = 1 AND t.`code` = 'DwDataset' AND t.`deleted` = 0
WHERE s.`tenant_id` = 1 AND s.`code` = 'DwPublishedApi' AND s.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_relation` r WHERE r.`tenant_id` = 1 AND r.`source_class_id` = s.`id` AND r.`target_class_id` = t.`id` AND r.`code` = 'PUBLISHES_DATASET' AND r.`deleted` = 0);

-- ---- Action（READ 免审批；写类 require_approval=1，防自提权由 Ontology 运行时校验）
INSERT INTO `ont_action` (`id`, `tenant_id`, `class_id`, `action_code`, `action_name`, `aliases_json`, `description`, `target_type`, `target_code`, `param_mapping_json`, `required_perm_code`, `require_approval`, `drift_status`, `enabled`, `risk_level`, `requires_confirmation`, `confusable_with`, `required_slots`)
SELECT 2026120400000003059, 1, c.`id`, 'dw_sync_task_status', '查询同步任务状态', '["同步状态", "CDC状态"]', '查询指定数仓同步任务的实时运行状态与最近同步时间', 'TOOL', 'dw_sync_task_status', '{"id": "id", "taskId": "id"}', 'warehouse:sync:view', 0, 'SYNCED', 1, 'LOW', 0, NULL, '["taskId"]'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_action` a WHERE a.`tenant_id` = 1 AND a.`action_code` = 'dw_sync_task_status');
INSERT INTO `ont_action` (`id`, `tenant_id`, `class_id`, `action_code`, `action_name`, `aliases_json`, `description`, `target_type`, `target_code`, `param_mapping_json`, `required_perm_code`, `require_approval`, `drift_status`, `enabled`, `risk_level`, `requires_confirmation`, `confusable_with`, `required_slots`)
SELECT 2026120400000003060, 1, c.`id`, 'dw_sync_task_start', '启动同步任务', '["启动CDC", "恢复同步"]', '启动已停止或异常的数仓同步任务（提交 SeaTunnel CDC 作业）', 'TOOL', 'dw_sync_task_start', '{"id": "id", "taskId": "id"}', 'warehouse:sync:manage', 1, 'SYNCED', 1, 'HIGH', 1, '["dw_sync_task_stop"]', '["taskId"]'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_action` a WHERE a.`tenant_id` = 1 AND a.`action_code` = 'dw_sync_task_start');
INSERT INTO `ont_action` (`id`, `tenant_id`, `class_id`, `action_code`, `action_name`, `aliases_json`, `description`, `target_type`, `target_code`, `param_mapping_json`, `required_perm_code`, `require_approval`, `drift_status`, `enabled`, `risk_level`, `requires_confirmation`, `confusable_with`, `required_slots`)
SELECT 2026120400000003061, 1, c.`id`, 'dw_sync_task_stop', '停止同步任务', '["停止CDC", "暂停同步"]', '停止运行中的数仓同步任务（取消 SeaTunnel 作业，下游 ADS 将停止更新）', 'TOOL', 'dw_sync_task_stop', '{"id": "id", "taskId": "id"}', 'warehouse:sync:manage', 1, 'SYNCED', 1, 'HIGH', 1, '["dw_sync_task_start"]', '["taskId"]'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwSyncTask' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_action` a WHERE a.`tenant_id` = 1 AND a.`action_code` = 'dw_sync_task_stop');
INSERT INTO `ont_action` (`id`, `tenant_id`, `class_id`, `action_code`, `action_name`, `aliases_json`, `description`, `target_type`, `target_code`, `param_mapping_json`, `required_perm_code`, `require_approval`, `drift_status`, `enabled`, `risk_level`, `requires_confirmation`, `confusable_with`, `required_slots`)
SELECT 2026120400000003062, 1, c.`id`, 'dw_materialized_refresh', '刷新物化表', '["刷新ADS表", "重跑物化"]', '立即触发一张 ADS/DWD 物化表的刷新', 'TOOL', 'dw_materialized_refresh', '{"tableName": "table_name"}', 'warehouse:materialized:manage', 1, 'SYNCED', 1, 'MEDIUM', 1, NULL, '["tableName"]'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwMaterializedTable' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_action` a WHERE a.`tenant_id` = 1 AND a.`action_code` = 'dw_materialized_refresh');
INSERT INTO `ont_action` (`id`, `tenant_id`, `class_id`, `action_code`, `action_name`, `aliases_json`, `description`, `target_type`, `target_code`, `param_mapping_json`, `required_perm_code`, `require_approval`, `drift_status`, `enabled`, `risk_level`, `requires_confirmation`, `confusable_with`, `required_slots`)
SELECT 2026120400000003063, 1, c.`id`, 'dw_materialized_config_detail', '查询物化表配置', '["物化配置"]', '查询物化表的刷新 SQL、间隔与启停配置', 'TOOL', 'dw_materialized_config_detail', '{"id": "id"}', 'warehouse:materialized:view', 0, 'SYNCED', 1, 'LOW', 0, NULL, '["id"]'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwMaterializedTable' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_action` a WHERE a.`tenant_id` = 1 AND a.`action_code` = 'dw_materialized_config_detail');
INSERT INTO `ont_action` (`id`, `tenant_id`, `class_id`, `action_code`, `action_name`, `aliases_json`, `description`, `target_type`, `target_code`, `param_mapping_json`, `required_perm_code`, `require_approval`, `drift_status`, `enabled`, `risk_level`, `requires_confirmation`, `confusable_with`, `required_slots`)
SELECT 2026120400000003064, 1, c.`id`, 'dw_datasource_validate', '测试数据源连接', '["连通性测试", "校验数据源"]', '测试已保存数据源的连通性并回写连通状态（不返回连接配置）', 'TOOL', 'dw_datasource_validate', '{"id": "id", "datasourceId": "id"}', 'warehouse:datasource:manage', 0, 'SYNCED', 1, 'LOW', 0, NULL, '["datasourceId"]'
FROM `ont_class` c WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDatasource' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_action` a WHERE a.`tenant_id` = 1 AND a.`action_code` = 'dw_datasource_validate');
