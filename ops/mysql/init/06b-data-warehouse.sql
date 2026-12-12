-- =============================================================================
-- ai-demo-v2 · data_warehouse 建库脚本（ADV-143，2026-11-28）
-- 来源：运行库 ai-v2-mysql mysqldump 只读导出（13 张 dw_* + Flyway 历史 + job_slot）。
-- 说明：MySQL 官方镜像 docker-entrypoint 按文件名字典序执行；
--       本脚本必须先于 07-demo-data.sql 的 data_warehouse 跨库种子执行（见 DICTIONARY 初始化序列注记）。
-- =============================================================================
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `data_warehouse` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE `data_warehouse`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dw_dataset_digest` (
  `id` bigint NOT NULL,
  `dataset_id` bigint NOT NULL COMMENT '关联 dw_dataset_table.id',
  `summary` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '自然语言描述：数据内容、规模、维度、用途',
  `row_count_estimate` bigint DEFAULT '0' COMMENT '估计行数',
  `time_range` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '数据时间范围',
  `update_frequency` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '更新频率: real-time / 60s / daily / manual',
  `data_domain` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '数据域: knowledge / user / log / analytics',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dataset_id` (`dataset_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='数据集摘要（Data Digest）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dw_dataset_field` (
  `id` bigint NOT NULL,
  `table_id` bigint NOT NULL,
  `origin_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `group_type` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `de_type` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '0',
  `checked` tinyint DEFAULT '1',
  `column_index` int DEFAULT NULL,
  `ext_field` tinyint NOT NULL DEFAULT '0' COMMENT '0=物理字段 1=计算字段',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `is_primary` tinyint DEFAULT '0' COMMENT '主键标记(1=主键,每表至多一个)',
  `field_length` int DEFAULT NULL COMMENT '字段长度(文本类超长截断,NULL=不限制)',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dw_dataset_field_meta` (
  `id` bigint NOT NULL,
  `dataset_id` bigint NOT NULL COMMENT '关联 dw_dataset_table.id',
  `field_name` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '字段名',
  `display_name` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '中文含义/显示名',
  `alias` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '别名',
  `enum_values` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '枚举值（JSON 数组）',
  `is_sensitive` tinyint DEFAULT '0' COMMENT '是否敏感字段',
  `is_indexed` tinyint DEFAULT '0' COMMENT '是否索引/推荐过滤',
  `description` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '字段说明',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dataset_field` (`dataset_id`,`field_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='字段扩展元数据（Schema Discovery）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dw_dataset_group` (
  `id` bigint NOT NULL,
  `name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `pid` bigint DEFAULT '0',
  `level` int DEFAULT '0',
  `type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT 'group',
  `create_by` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dw_dataset_join` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `dataset_id` bigint NOT NULL COMMENT '主数据集ID(左表)',
  `join_dataset_id` bigint NOT NULL COMMENT '关联数据集ID(右表)',
  `join_type` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'LEFT' COMMENT 'JOIN类型: LEFT/INNER/RIGHT/FULL',
  `left_field` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '左表关联字段',
  `right_field` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '右表关联字段',
  `enabled` tinyint NOT NULL DEFAULT '1' COMMENT '是否启用',
  `sort_order` int NOT NULL DEFAULT '0' COMMENT '排序(多个JOIN时)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_dataset` (`dataset_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='数据集JOIN配置';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dw_dataset_recommend` (
  `id` bigint NOT NULL,
  `dataset_id` bigint NOT NULL COMMENT '关联 dw_dataset_table.id',
  `recommended_filters` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '推荐过滤字段（JSON 数组）',
  `recommended_dimensions` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '推荐维度字段（JSON 数组）',
  `recommended_metrics` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '推荐度量字段（JSON 数组）',
  `recommended_time_field` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '推荐时间字段',
  `sample_queries` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '示例查询（JSON 数组）',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dataset_id` (`dataset_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='查询推荐（Recommendation）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dw_dataset_table` (
  `id` bigint NOT NULL,
  `name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `group_id` bigint DEFAULT NULL,
  `datasource_id` bigint DEFAULT NULL,
  `type` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `info` json DEFAULT NULL,
  `doris_sync` tinyint DEFAULT '0',
  `doris_table` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `deleted` tinyint DEFAULT '0',
  `create_by` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_name_group` (`name`,`group_id`,`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dw_datasource` (
  `id` bigint NOT NULL,
  `name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `description` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `configuration` json NOT NULL,
  `status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT 'unknown',
  `version` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '0',
  `create_by` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_name_type` (`name`,`type`,`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dw_materialized_table` (
  `id` bigint NOT NULL,
  `table_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '物化表名',
  `description` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '说明',
  `refresh_sql` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '刷新 SQL（INSERT INTO ... SELECT ...）',
  `sort_order` int DEFAULT '0' COMMENT '刷新顺序',
  `enabled` tinyint DEFAULT '1' COMMENT '1=启用, 0=禁用',
  `refresh_interval` int DEFAULT '300' COMMENT '刷新间隔（秒）',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_table_name` (`table_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='物化表配置';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dw_published_api` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `name` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '接口名称',
  `dataset_id` bigint NOT NULL COMMENT '源数据集ID',
  `api_code` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '接口编码(开放路径段)',
  `token` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '访问令牌（ENCv1 密文）',
  `token_hash` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '令牌摘要 SHA-256(salt+明文)',
  `token_salt` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '令牌盐',
  `description` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '描述',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '1=启用 0=停用',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` int NOT NULL DEFAULT '0' COMMENT '删除标记',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_api_code` (`api_code`),
  KEY `idx_dataset` (`dataset_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='数据集发布接口';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dw_seatunnel_job` (
  `id` bigint NOT NULL,
  `job_id` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `job_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `job_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `start_time` datetime DEFAULT NULL,
  `end_time` datetime DEFAULT NULL,
  `read_row_count` bigint DEFAULT '0',
  `write_row_count` bigint DEFAULT '0',
  `config` json DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dw_sync_restart_batch` (
  `batch_id` varchar(36) NOT NULL COMMENT '批次ID(UUID)',
  `status` varchar(24) NOT NULL COMMENT 'QUEUED/RUNNING/SUCCEEDED/COMPLETED_WITH_ERRORS/FAILED/INTERRUPTED',
  `total` int NOT NULL DEFAULT '0' COMMENT '批次内任务总数',
  `processed` int NOT NULL DEFAULT '0' COMMENT '已处理任务数',
  `started` int NOT NULL DEFAULT '0' COMMENT '成功启动任务数',
  `failed` int NOT NULL DEFAULT '0' COMMENT '失败任务数',
  `active_task_id` bigint DEFAULT NULL COMMENT '当前正在处理的任务ID',
  `active_table` varchar(200) DEFAULT NULL COMMENT '当前正在处理的源表名',
  `errors` text COMMENT '失败明细(JSON 数组字符串)',
  `submitted_at` datetime NOT NULL COMMENT '提交时间',
  `finished_at` datetime DEFAULT NULL COMMENT '结束时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '进度心跳',
  PRIMARY KEY (`batch_id`),
  KEY `idx_status` (`status`),
  KEY `idx_update_time` (`update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='CDC 批量重启批次进度(多实例共享)';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dw_sync_task` (
  `id` bigint NOT NULL,
  `name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `source_datasource_id` bigint NOT NULL,
  `source_table` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `target_table` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `sync_mode` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT 'cdc',
  `cron_expression` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `seatunnel_job_id` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT 'stopped',
  `last_sync_time` datetime DEFAULT NULL,
  `sync_count` bigint DEFAULT '0',
  `error_message` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
  `incremental_column` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '增量同步依据列名(update_time/create_time/id)',
  `last_watermark` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '上次同步水位线(时间戳或最大ID)',
  `exclude_columns` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '排除同步列名(逗号分隔)',
  `create_by` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint DEFAULT '0',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `flyway_schema_history_data_warehouse` (
  `installed_rank` int NOT NULL,
  `version` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `description` varchar(200) COLLATE utf8mb4_unicode_ci NOT NULL,
  `type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL,
  `script` varchar(1000) COLLATE utf8mb4_unicode_ci NOT NULL,
  `checksum` int DEFAULT NULL,
  `installed_by` varchar(100) COLLATE utf8mb4_unicode_ci NOT NULL,
  `installed_on` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `execution_time` int NOT NULL,
  `success` tinyint(1) NOT NULL,
  PRIMARY KEY (`installed_rank`),
  KEY `flyway_schema_history_data_warehouse_s_idx` (`success`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_scheduler_job_slot` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `job_name` varchar(128) NOT NULL COMMENT '任务标识',
  `slot_key` varchar(64) NOT NULL COMMENT '时间桶，如 202610221905',
  `node` varchar(160) NOT NULL COMMENT '抢占节点 hostname:pid',
  `status` varchar(16) NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING/DONE',
  `acquired_time` datetime(3) NOT NULL COMMENT '抢占时间',
  `expire_time` datetime(3) NOT NULL COMMENT '失效时间，过期后可重新抢占',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_job_slot` (`job_name`,`slot_key`),
  KEY `idx_job_expire` (`job_name`,`expire_time`)
) ENGINE=InnoDB AUTO_INCREMENT=812 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='集群定时任务槽位（Redis 主备切换下的强一致判重）';
/*!40101 SET character_set_client = @saved_cs_client */;

-- =============================================================================
-- 2026-12-12 新增：数据图谱（实体对齐）6 张表
-- 存量库增量迁移脚本：ops/mysql/migration/20261212-dw-entity-graph.sql
-- =============================================================================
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
