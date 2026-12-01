-- =====================================================================
-- V1__init_ontology_hub.sql
-- ontology-service 初始化与存量本体表平滑接管（严禁 DROP / TRUNCATE）
-- Flyway 历史表: flyway_schema_history_ontology_service (baseline-version: 0)
-- =====================================================================
SET NAMES utf8mb4;

-- 1. 存量三表平滑建表兜底（若已存在则跳过）
CREATE TABLE IF NOT EXISTS `ont_class` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `parent_id` bigint NOT NULL DEFAULT '0' COMMENT '父概念类ID',
  `code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '概念类编码',
  `name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '概念类名称',
  `version` int NOT NULL DEFAULT '1' COMMENT '版本号',
  `approval_status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'DRAFT' COMMENT '审批状态: DRAFT/PENDING/APPROVED/REJECTED',
  `deleted` bigint NOT NULL DEFAULT '0' COMMENT '逻辑删除: 0=正常',
  `created_by` bigint DEFAULT NULL COMMENT '创建人',
  `updated_by` bigint DEFAULT NULL COMMENT '更新人',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ont_class_code` (`tenant_id`,`code`,`deleted`),
  KEY `idx_ont_class_parent` (`tenant_id`,`parent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='本体概念类';

CREATE TABLE IF NOT EXISTS `ont_property` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `class_id` bigint NOT NULL COMMENT '所属概念类ID',
  `code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '属性编码',
  `name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '属性名称',
  `data_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'STRING/INT/DECIMAL/BOOLEAN/DATE/DATETIME/ENUM',
  `is_required` tinyint NOT NULL DEFAULT '0' COMMENT '是否必填: 1=是 0=否',
  `deleted` bigint NOT NULL DEFAULT '0' COMMENT '逻辑删除: 0=正常',
  `created_by` bigint DEFAULT NULL COMMENT '创建人',
  `updated_by` bigint DEFAULT NULL COMMENT '更新人',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ont_property_code` (`tenant_id`,`class_id`,`code`,`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='本体属性';

CREATE TABLE IF NOT EXISTS `ont_relation` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `source_class_id` bigint NOT NULL COMMENT '源概念类ID',
  `target_class_id` bigint NOT NULL COMMENT '目标概念类ID',
  `code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '关系编码',
  `name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '关系名称',
  `deleted` bigint NOT NULL DEFAULT '0' COMMENT '逻辑删除: 0=正常',
  `created_by` bigint DEFAULT NULL COMMENT '创建人',
  `updated_by` bigint DEFAULT NULL COMMENT '更新人',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ont_relation` (`tenant_id`,`source_class_id`,`target_class_id`,`code`,`deleted`),
  KEY `idx_ont_relation_target` (`tenant_id`,`target_class_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='本体关系';

-- 2. 幂等增量扩列：ont_class / ont_property / ont_relation
DROP PROCEDURE IF EXISTS `sp_ont_add_col_if_missing`;
DELIMITER //
CREATE PROCEDURE `sp_ont_add_col_if_missing`(
  IN p_table VARCHAR(64),
  IN p_col VARCHAR(64),
  IN p_def VARCHAR(512)
)
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = p_table AND COLUMN_NAME = p_col
  ) THEN
    SET @sql = CONCAT('ALTER TABLE `', p_table, '` ADD COLUMN `', p_col, '` ', p_def);
    PREPARE stmt FROM @sql;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;
  END IF;
END//
DELIMITER ;

CALL `sp_ont_add_col_if_missing`('ont_class', 'aliases_json', 'varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT ''[]'' COMMENT ''同义词列表(JSON数组)''');
CALL `sp_ont_add_col_if_missing`('ont_class', 'is_platform_base', 'tinyint(1) NOT NULL DEFAULT 0 COMMENT ''平台公共基线标识: 1=公共基线 0=租户自定义''');

CALL `sp_ont_add_col_if_missing`('ont_property', 'aliases_json', 'varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT ''[]'' COMMENT ''同义词列表(JSON数组)''');
CALL `sp_ont_add_col_if_missing`('ont_property', 'property_kind', 'varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT ''ATTRIBUTE'' COMMENT ''属性类型: ATTRIBUTE/METRIC''');
CALL `sp_ont_add_col_if_missing`('ont_property', 'metric_formula', 'varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT ''指标计算口径公式(property_kind=METRIC时使用)''');

CALL `sp_ont_add_col_if_missing`('ont_relation', 'aliases_json', 'varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT ''[]'' COMMENT ''关系同义词列表(JSON数组)''');

DROP PROCEDURE IF EXISTS `sp_ont_add_col_if_missing`;

-- 3. 三绑定与版本快照新表
CREATE TABLE IF NOT EXISTS `ont_data_binding` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `class_id` bigint NOT NULL COMMENT '关联本体概念类ID',
  `source_service` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '来源微服务(data-warehouse/monitor-service/admin-api)',
  `dataset_or_table` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '数据集或物理表标识',
  `primary_key_field` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键字段名',
  `display_field` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '展示名称字段名',
  `field_mapping_json` text COLLATE utf8mb4_unicode_ci COMMENT '本体属性与物理字段映射(JSON)',
  `row_scope_field` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '行级权限隔离字段(如tenant_id/dept_id)',
  `mask_rule_codes_json` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT '[]' COMMENT '关联脱敏规则编码列表(JSON)',
  `drift_status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'SYNCED' COMMENT '漂移状态: SYNCED/DRIFTED/BROKEN',
  `enabled` tinyint(1) NOT NULL DEFAULT 1 COMMENT '是否启用: 1=启用 0=停用',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_ont_data_binding_class` (`tenant_id`, `class_id`, `enabled`),
  KEY `idx_ont_data_binding_src` (`tenant_id`, `source_service`, `dataset_or_table`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='本体数据绑定表';

CREATE TABLE IF NOT EXISTS `ont_knowledge_binding` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `class_id` bigint NOT NULL COMMENT '关联本体概念类ID',
  `target_type` varchar(24) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '目标类型: KB_SPACE/KB_DOCUMENT/KB_WIKI',
  `target_id` bigint NOT NULL COMMENT '目标知识资产ID',
  `binding_weight` decimal(5,2) NOT NULL DEFAULT 1.00 COMMENT '语义关联权重(0~10)',
  `drift_status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'SYNCED' COMMENT '漂移状态: SYNCED/DRIFTED/BROKEN',
  `enabled` tinyint(1) NOT NULL DEFAULT 1 COMMENT '是否启用: 1=启用 0=停用',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ont_kb_binding` (`tenant_id`, `class_id`, `target_type`, `target_id`),
  KEY `idx_ont_kb_binding_class` (`tenant_id`, `class_id`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='本体知识绑定表';

CREATE TABLE IF NOT EXISTS `ont_action` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `class_id` bigint NOT NULL COMMENT '关联本体概念类ID',
  `action_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '行动编码',
  `action_name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '行动名称',
  `aliases_json` varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT '[]' COMMENT '行动同义词列表(JSON)',
  `description` varchar(512) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '行动语义说明',
  `target_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '执行目标类型: TOOL/SKILL',
  `target_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '关联Tool或Skill编码',
  `param_mapping_json` text COLLATE utf8mb4_unicode_ci COMMENT '本体属性到工具入参映射(JSON)',
  `required_perm_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '所需用户权限编码',
  `require_approval` tinyint(1) NOT NULL DEFAULT 0 COMMENT '是否需要人工确认: 1=需要 0=自动',
  `drift_status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'SYNCED' COMMENT '漂移状态: SYNCED/DRIFTED/BROKEN',
  `enabled` tinyint(1) NOT NULL DEFAULT 1 COMMENT '是否启用: 1=启用 0=停用',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ont_action_code` (`tenant_id`, `action_code`),
  KEY `idx_ont_action_class` (`tenant_id`, `class_id`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='本体行动绑定表';

CREATE TABLE IF NOT EXISTS `ont_version_snapshot` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `version_tag` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '版本标签(如v1.0.0)',
  `snapshot_json` longtext COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '全量本体与三绑定快照(JSON)',
  `published_by` bigint DEFAULT NULL COMMENT '发布人ID',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '发布时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ont_snapshot_tag` (`tenant_id`, `version_tag`),
  KEY `idx_ont_snapshot_tenant` (`tenant_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='本体版本快照表';
