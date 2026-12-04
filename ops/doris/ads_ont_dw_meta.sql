-- ADS 层：数仓自身元数据域（ADV-181）。由 data-warehouse 物化刷新服务按 dw_materialized_table 定时 INSERT。
-- 执行方式：mysql -h doris-fe -P 9030 -uroot < ads_ont_dw_meta.sql（幂等 CREATE IF NOT EXISTS）。
USE datahub;

CREATE TABLE IF NOT EXISTS `ads_ont_dw_datasource` (
  `id` bigint NULL,
  `name` varchar(200) NULL,
  `description` varchar(1000) NULL,
  `type` varchar(50) NULL,
  `status` varchar(50) NULL,
  `version` varchar(200) NULL,
  `create_by` varchar(100) NULL,
  `update_time` datetime NULL
) ENGINE=OLAP
DUPLICATE KEY(`id`)
DISTRIBUTED BY HASH(`id`) BUCKETS 10
PROPERTIES ("replication_allocation" = "tag.location.default: 1");

CREATE TABLE IF NOT EXISTS `ads_ont_dw_dataset` (
  `id` bigint NULL,
  `name` varchar(200) NULL,
  `group_id` bigint NULL,
  `group_name` varchar(200) NULL,
  `datasource_id` bigint NULL,
  `datasource_name` varchar(200) NULL,
  `type` varchar(20) NULL,
  `doris_sync` tinyint NULL,
  `doris_table` varchar(400) NULL,
  `update_time` datetime NULL
) ENGINE=OLAP
DUPLICATE KEY(`id`)
DISTRIBUTED BY HASH(`id`) BUCKETS 10
PROPERTIES ("replication_allocation" = "tag.location.default: 1");

CREATE TABLE IF NOT EXISTS `ads_ont_dw_sync_task` (
  `id` bigint NULL,
  `name` varchar(400) NULL,
  `source_datasource_id` bigint NULL,
  `source_datasource_name` varchar(200) NULL,
  `source_table` varchar(400) NULL,
  `target_table` varchar(400) NULL,
  `sync_mode` varchar(50) NULL,
  `status` varchar(50) NULL,
  `last_sync_time` datetime NULL,
  `sync_count` bigint NULL,
  `update_time` datetime NULL
) ENGINE=OLAP
DUPLICATE KEY(`id`)
DISTRIBUTED BY HASH(`id`) BUCKETS 10
PROPERTIES ("replication_allocation" = "tag.location.default: 1");

CREATE TABLE IF NOT EXISTS `ads_ont_dw_materialized_table` (
  `id` bigint NULL,
  `table_name` varchar(200) NULL,
  `description` varchar(1000) NULL,
  `sort_order` int NULL,
  `enabled` tinyint NULL,
  `refresh_interval` int NULL,
  `update_time` datetime NULL
) ENGINE=OLAP
DUPLICATE KEY(`id`)
DISTRIBUTED BY HASH(`id`) BUCKETS 10
PROPERTIES ("replication_allocation" = "tag.location.default: 1");

CREATE TABLE IF NOT EXISTS `ads_ont_dw_published_api` (
  `id` bigint NULL,
  `name` varchar(400) NULL,
  `dataset_id` bigint NULL,
  `dataset_name` varchar(200) NULL,
  `api_code` varchar(100) NULL,
  `description` varchar(800) NULL,
  `status` tinyint NULL,
  `create_by` varchar(200) NULL,
  `update_time` datetime NULL
) ENGINE=OLAP
DUPLICATE KEY(`id`)
DISTRIBUTED BY HASH(`id`) BUCKETS 10
PROPERTIES ("replication_allocation" = "tag.location.default: 1");
