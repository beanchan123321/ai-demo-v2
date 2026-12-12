-- =============================================================================
-- 2026-12-12 数据图谱（实体对齐）增量迁移脚本（存量库幂等执行）
-- 范围：
--   1. data_warehouse 库新增 6 张实体对齐表（dw_entity_*）
--   2. sys_user 库新增「数据图谱」菜单、warehouse:entity:manage 权限点（含 api_path）及角色授权
-- 说明：
--   - 全新安装已由 ops/mysql/init/06b-data-warehouse.sql 与 15-entity-graph-menu-seed.sql 覆盖
--   - 跨库脚本显式切换 USE，可安全重复执行
--   - 权限变更后请刷新登录用户 Redis 权限快照（auth:permissions:{userId}）或重新登录
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- Part 1: data_warehouse 库建表（6 张）
-- -----------------------------------------------------------------------------
CREATE DATABASE IF NOT EXISTS `data_warehouse` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE `data_warehouse`;

CREATE TABLE IF NOT EXISTS `dw_entity_type` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `code` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '类型编码（唯一），如 org / person / project',
  `name` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '类型名称，如 单位 / 人员 / 项目',
  `ont_class_id` bigint DEFAULT NULL COMMENT '可选关联本体概念类ID (ont_class.id)',
  `normalize_rule` json DEFAULT NULL COMMENT '规范化规则(JSON)：停用后缀、去括号、全角转半角等',
  `description` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '类型说明',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除(0=正常 1=已删)',
  `active_code` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci GENERATED ALWAYS AS (CASE WHEN `deleted` = 0 THEN `code` ELSE NULL END) STORED COMMENT '仅未删除记录生效的唯一编码',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_active_code` (`active_code`),
  KEY `idx_ont_class` (`ont_class_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='数据图谱-实体类型定义';

CREATE TABLE IF NOT EXISTS `dw_entity` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `type_id` bigint NOT NULL COMMENT '实体类型ID (dw_entity_type.id)',
  `canonical_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '标准实体名称，如：国家电网有限公司',
  `code` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '可选标准编码（统一社会信用代码等）',
  `attributes` json DEFAULT NULL COMMENT '扩展属性(JSON)',
  `status` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE / MERGED / DISABLED',
  `merged_into` bigint DEFAULT NULL COMMENT '实体合并后指向保留实体ID (status=MERGED 时有效)',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除(0=正常 1=已删)',
  `active_canonical_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci GENERATED ALWAYS AS (CASE WHEN `deleted` = 0 THEN `canonical_name` ELSE NULL END) STORED COMMENT '仅未删除记录生效的标准名唯一键',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_type_active_canonical` (`type_id`, `active_canonical_name`),
  KEY `idx_type_status` (`type_id`, `status`, `deleted`),
  KEY `idx_merged_into` (`merged_into`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='数据图谱-标准实体主表';

CREATE TABLE IF NOT EXISTS `dw_entity_alias` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `type_id` bigint NOT NULL COMMENT '实体类型ID (dw_entity_type.id)',
  `entity_id` bigint DEFAULT NULL COMMENT '归属标准实体ID；AI 建议新建实体待审时为 NULL',
  `suggested_entity_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'AI 建议新建实体时的推荐标准名',
  `alias_text` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '数据源中真实出现的原始字符串（用于 SQL 改写）',
  `normalized_text` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '规范化文本（仅用于候选召回与过滤宽松匹配）',
  `source` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'MANUAL' COMMENT '来源：MANUAL / RULE / AI / CANONICAL',
  `status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'CANDIDATE' COMMENT '状态：CANDIDATE / CONFIRMED / REJECTED',
  `confidence` decimal(4,3) DEFAULT NULL COMMENT '规则或 AI 置信度 (0.000-1.000)',
  `reason` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '规则命中说明或 AI 推荐理由',
  `reviewed_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '审核人',
  `reviewed_time` datetime DEFAULT NULL COMMENT '审核时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `confirmed_key` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin GENERATED ALWAYS AS (CASE WHEN `status` = 'CONFIRMED' THEN `alias_text` ELSE NULL END) STORED COMMENT '仅 CONFIRMED 生效的二进制精确唯一键（兼容 Doris 大小写敏感变体）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_type_confirmed_key` (`type_id`, `confirmed_key`),
  KEY `idx_entity_status` (`entity_id`, `status`),
  KEY `idx_type_status` (`type_id`, `status`),
  KEY `idx_type_norm` (`type_id`, `normalized_text`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='数据图谱-实体别名与候选审批表';

CREATE TABLE IF NOT EXISTS `dw_entity_field_binding` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `dataset_id` bigint NOT NULL COMMENT '关联 dw_dataset_table.id',
  `field_name` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '数据集原始物理列名（禁止计算字段）',
  `type_id` bigint NOT NULL COMMENT '实体类型ID (dw_entity_type.id)',
  `enabled` tinyint NOT NULL DEFAULT '1' COMMENT '1=启用 0=停用',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dataset_field` (`dataset_id`, `field_name`),
  KEY `idx_type_enabled` (`type_id`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='数据图谱-数据集字段与实体类型绑定';

CREATE TABLE IF NOT EXISTS `dw_entity_occurrence` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `binding_id` bigint NOT NULL COMMENT '关联 dw_entity_field_binding.id',
  `dataset_id` bigint NOT NULL COMMENT '冗余数据集ID，便于图谱查询',
  `field_name` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '冗余字段名',
  `raw_value` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL COMMENT '原始值（二进制精确区分大小写，兼容 Doris）',
  `normalized_text` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '规范化文本',
  `row_count` bigint NOT NULL DEFAULT '0' COMMENT '出现行数',
  `last_scan_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最近扫描时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_binding_raw` (`binding_id`, `raw_value`),
  KEY `idx_dataset_field` (`dataset_id`, `field_name`),
  KEY `idx_normalized` (`normalized_text`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='数据图谱-原始值出现分布（扫描产出）';

CREATE TABLE IF NOT EXISTS `dw_entity_change_log` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `action` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '操作：CREATE/UPDATE/DELETE/CONFIRM/REJECT/REASSIGN/MERGE/SPLIT/BIND/UNBIND',
  `target_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '对象类型：ENTITY_TYPE/ENTITY/ALIAS/BINDING',
  `target_id` bigint NOT NULL COMMENT '对象ID',
  `before_json` json DEFAULT NULL COMMENT '变更前快照(JSON)',
  `after_json` json DEFAULT NULL COMMENT '变更后快照(JSON)',
  `operator` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '操作人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
  PRIMARY KEY (`id`),
  KEY `idx_target` (`target_type`, `target_id`, `create_time`),
  KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='数据图谱-实体变更审计日志';

-- -----------------------------------------------------------------------------
-- Part 2: sys_user 库菜单、权限点与角色授权（幂等）
-- -----------------------------------------------------------------------------
USE `sys_user`;

-- 1. 菜单：挂在「数据仓库」(id=850) 下，排在 数据集(853, sort_order=5) 之后
INSERT INTO `sys_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026121200000000101, 850, '数据图谱', 1, '/warehouse/entity', 'warehouse/EntityGraph', 'Share', 6, 1, 1, 0
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `id` = 2026121200000000101 OR (`path` = '/warehouse/entity' AND `deleted` = 0)
);

-- 2. 权限点：登记 api_path=/api/warehouse/entity/**（网关 admin-auth /api/auth/check 鉴权依赖）
INSERT INTO `sys_permission`
  (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026121200000000201,
       (SELECT `id` FROM `sys_menu` WHERE `path` = '/warehouse/entity' AND `deleted` = 0 LIMIT 1),
       '数据图谱管理', 'warehouse:entity:manage', 1,
       '/api/warehouse/entity/**', '实体类型、标准实体、别名确认、字段绑定、扫描与数据图谱管理', 1, 0
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'warehouse:entity:manage'
);

-- 3. 授权菜单可见性：SUPER_ADMIN(1)、SYS_ADMIN(202)、COCKPIT_USER(362805734833913857)
INSERT INTO `sys_role_menu` (`id`, `role_id`, `menu_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_menu`) + ROW_NUMBER() OVER (ORDER BY r.role_id, m.`id`),
       r.role_id, m.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_menu` m
WHERE m.`path` = '/warehouse/entity'
  AND m.`deleted` = 0
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_id` = r.role_id AND rm.`menu_id` = m.`id`
  );

-- 4. 授权接口权限：SUPER_ADMIN(1)、SYS_ADMIN(202)、COCKPIT_USER(362805734833913857)
INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY r.role_id, p.`id`),
       r.role_id, p.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_permission` p
WHERE p.`perm_code` = 'warehouse:entity:manage'
  AND p.`deleted` = 0
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_id` = r.role_id AND rp.`permission_id` = p.`id`
  );
