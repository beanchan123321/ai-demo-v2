-- ============================================================================
-- V4: 数仓自身元数据域 ADS→数据集链路（ADV-181）。参照 admin 域 ads_ont_* 建模。
-- 链路：dw_* 元数据表 -CDC-> Doris dw_*_cdc_data -物化-> ads_ont_dw_* -> 数据集(05_数仓元数据域) -> Ontology。
-- 红线：敏感列（连接配置/令牌/刷新SQL/错误详情）在 CDC 层经 exclude_columns 剔除；不绑定 cdc_* 贴源表。
-- 依赖：ops/doris/ads_ont_dw_meta.sql 已在 Doris datahub 库建好 ADS 表。幂等：WHERE NOT EXISTS / INSERT IGNORE。
-- ============================================================================

-- 1) 数据源 dw-mysql：复用 admin-mysql 的连接凭据，仅切换库名为 data_warehouse（凭据零字面量）
INSERT INTO `dw_datasource` (`id`, `name`, `description`, `type`, `configuration`, `status`, `create_by`, `deleted`)
SELECT 2026120400000002010, 'dw-mysql', '数仓自身元数据库（data_warehouse）CDC 源', 'mysql',
       JSON_SET(a.`configuration`, '$.database', 'data_warehouse'), 'unknown', 'system', 0
FROM `dw_datasource` a WHERE a.`name` = 'admin-mysql' AND a.`type` = 'mysql' AND a.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `dw_datasource` WHERE `name` = 'dw-mysql' AND `type` = 'mysql' AND `deleted` = 0)
LIMIT 1;

-- 2) CDC 同步任务（初始 stopped，由运维在「同步任务」页启动或批量重启 CDC）
INSERT INTO `dw_sync_task` (`id`, `name`, `source_datasource_id`, `source_table`, `target_table`, `sync_mode`, `status`, `exclude_columns`, `create_by`, `deleted`)
SELECT 2026120400000002201, 'cdc_dw_datasource', d.`id`, 'dw_datasource', 'dw_datasource', 'cdc', 'stopped', 'configuration', 1, 0
FROM `dw_datasource` d WHERE d.`name` = 'dw-mysql' AND d.`type` = 'mysql' AND d.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `dw_sync_task` WHERE `name` = 'cdc_dw_datasource' AND `deleted` = 0);
INSERT INTO `dw_sync_task` (`id`, `name`, `source_datasource_id`, `source_table`, `target_table`, `sync_mode`, `status`, `exclude_columns`, `create_by`, `deleted`)
SELECT 2026120400000002202, 'cdc_dw_dataset_table', d.`id`, 'dw_dataset_table', 'dw_dataset_table', 'cdc', 'stopped', 'info', 1, 0
FROM `dw_datasource` d WHERE d.`name` = 'dw-mysql' AND d.`type` = 'mysql' AND d.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `dw_sync_task` WHERE `name` = 'cdc_dw_dataset_table' AND `deleted` = 0);
INSERT INTO `dw_sync_task` (`id`, `name`, `source_datasource_id`, `source_table`, `target_table`, `sync_mode`, `status`, `exclude_columns`, `create_by`, `deleted`)
SELECT 2026120400000002203, 'cdc_dw_dataset_group', d.`id`, 'dw_dataset_group', 'dw_dataset_group', 'cdc', 'stopped', NULL, 1, 0
FROM `dw_datasource` d WHERE d.`name` = 'dw-mysql' AND d.`type` = 'mysql' AND d.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `dw_sync_task` WHERE `name` = 'cdc_dw_dataset_group' AND `deleted` = 0);
INSERT INTO `dw_sync_task` (`id`, `name`, `source_datasource_id`, `source_table`, `target_table`, `sync_mode`, `status`, `exclude_columns`, `create_by`, `deleted`)
SELECT 2026120400000002204, 'cdc_dw_sync_task', d.`id`, 'dw_sync_task', 'dw_sync_task', 'cdc', 'stopped', 'error_message', 1, 0
FROM `dw_datasource` d WHERE d.`name` = 'dw-mysql' AND d.`type` = 'mysql' AND d.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `dw_sync_task` WHERE `name` = 'cdc_dw_sync_task' AND `deleted` = 0);
INSERT INTO `dw_sync_task` (`id`, `name`, `source_datasource_id`, `source_table`, `target_table`, `sync_mode`, `status`, `exclude_columns`, `create_by`, `deleted`)
SELECT 2026120400000002205, 'cdc_dw_materialized_table', d.`id`, 'dw_materialized_table', 'dw_materialized_table', 'cdc', 'stopped', 'refresh_sql', 1, 0
FROM `dw_datasource` d WHERE d.`name` = 'dw-mysql' AND d.`type` = 'mysql' AND d.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `dw_sync_task` WHERE `name` = 'cdc_dw_materialized_table' AND `deleted` = 0);
INSERT INTO `dw_sync_task` (`id`, `name`, `source_datasource_id`, `source_table`, `target_table`, `sync_mode`, `status`, `exclude_columns`, `create_by`, `deleted`)
SELECT 2026120400000002206, 'cdc_dw_published_api', d.`id`, 'dw_published_api', 'dw_published_api', 'cdc', 'stopped', 'token,token_hash,token_salt', 1, 0
FROM `dw_datasource` d WHERE d.`name` = 'dw-mysql' AND d.`type` = 'mysql' AND d.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `dw_sync_task` WHERE `name` = 'cdc_dw_published_api' AND `deleted` = 0);

-- 3) ADS 物化表刷新配置
INSERT INTO `dw_materialized_table` (`id`, `table_name`, `description`, `refresh_sql`, `sort_order`, `enabled`, `refresh_interval`)
SELECT 2026120400000002301, 'ads_ont_dw_datasource', '数据源主数据（ads_ont_dw_datasource）：数仓数据源主数据（已剔除连接配置/账号密码），用于 AI 查询数仓接入了哪些源库与连通状态。', 'INSERT INTO ads_ont_dw_datasource SELECT id, name, description, type, status, version, create_by, update_time FROM dw_datasource_cdc_data WHERE COALESCE(deleted, 0) = 0', 60, 1, 300
WHERE NOT EXISTS (SELECT 1 FROM `dw_materialized_table` WHERE `table_name` = 'ads_ont_dw_datasource');
INSERT INTO `dw_materialized_table` (`id`, `table_name`, `description`, `refresh_sql`, `sort_order`, `enabled`, `refresh_interval`)
SELECT 2026120400000002302, 'ads_ont_dw_dataset', '数据集主数据（ads_ont_dw_dataset）：数仓语义数据集清单（含分组与所属数据源），用于 AI 定位可用数据集。', 'INSERT INTO ads_ont_dw_dataset SELECT t.id, t.name, t.group_id, g.name AS group_name, t.datasource_id, s.name AS datasource_name, t.type, t.doris_sync, t.doris_table, t.update_time FROM dw_dataset_table_cdc_data t LEFT JOIN dw_dataset_group_cdc_data g ON t.group_id = g.id LEFT JOIN dw_datasource_cdc_data s ON t.datasource_id = s.id AND COALESCE(s.deleted, 0) = 0 WHERE COALESCE(t.deleted, 0) = 0', 61, 1, 300
WHERE NOT EXISTS (SELECT 1 FROM `dw_materialized_table` WHERE `table_name` = 'ads_ont_dw_dataset');
INSERT INTO `dw_materialized_table` (`id`, `table_name`, `description`, `refresh_sql`, `sort_order`, `enabled`, `refresh_interval`)
SELECT 2026120400000002303, 'ads_ont_dw_sync_task', '同步任务主数据（ads_ont_dw_sync_task）：数仓同步任务（SeaTunnel CDC）运行状态清单，已剔除错误详情，用于 AI 巡检同步链路。', 'INSERT INTO ads_ont_dw_sync_task SELECT t.id, t.name, t.source_datasource_id, s.name AS source_datasource_name, t.source_table, t.target_table, t.sync_mode, t.status, t.last_sync_time, t.sync_count, t.update_time FROM dw_sync_task_cdc_data t LEFT JOIN dw_datasource_cdc_data s ON t.source_datasource_id = s.id AND COALESCE(s.deleted, 0) = 0 WHERE COALESCE(t.deleted, 0) = 0', 62, 1, 300
WHERE NOT EXISTS (SELECT 1 FROM `dw_materialized_table` WHERE `table_name` = 'ads_ont_dw_sync_task');
INSERT INTO `dw_materialized_table` (`id`, `table_name`, `description`, `refresh_sql`, `sort_order`, `enabled`, `refresh_interval`)
SELECT 2026120400000002304, 'ads_ont_dw_materialized_table', '物化表配置（ads_ont_dw_materialized_table）：数仓 ADS/DWD 物化表刷新配置（不含刷新 SQL 正文），用于 AI 查看物化链路。', 'INSERT INTO ads_ont_dw_materialized_table SELECT id, table_name, description, sort_order, enabled, refresh_interval, update_time FROM dw_materialized_table_cdc_data', 63, 1, 300
WHERE NOT EXISTS (SELECT 1 FROM `dw_materialized_table` WHERE `table_name` = 'ads_ont_dw_materialized_table');
INSERT INTO `dw_materialized_table` (`id`, `table_name`, `description`, `refresh_sql`, `sort_order`, `enabled`, `refresh_interval`)
SELECT 2026120400000002305, 'ads_ont_dw_published_api', '数据集发布接口（ads_ont_dw_published_api）：数据集对外发布接口清单，已剔除令牌/盐/摘要等凭据列。', 'INSERT INTO ads_ont_dw_published_api SELECT a.id, a.name, a.dataset_id, t.name AS dataset_name, a.api_code, a.description, a.status, a.create_by, a.update_time FROM dw_published_api_cdc_data a LEFT JOIN dw_dataset_table_cdc_data t ON a.dataset_id = t.id WHERE COALESCE(a.deleted, 0) = 0', 64, 1, 300
WHERE NOT EXISTS (SELECT 1 FROM `dw_materialized_table` WHERE `table_name` = 'ads_ont_dw_published_api');

-- 4) 数据集分组 05_数仓元数据域
INSERT INTO `dw_dataset_group` (`id`, `name`, `pid`, `level`, `type`, `create_by`)
SELECT 2026120400000002000, '05_数仓元数据域', 0, 1, 'group', 1
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_group` WHERE `id` = 2026120400000002000);

-- 5) 数据集 / 字段 / 字段语义 / 摘要 / 推荐
-- ---- 数据源主数据（ads_ont_dw_datasource）
INSERT INTO `dw_dataset_table` (`id`, `name`, `group_id`, `datasource_id`, `type`, `info`, `doris_sync`, `doris_table`, `deleted`, `create_by`)
SELECT 2026120400000002101, '数据源主数据（ads_ont_dw_datasource）', 2026120400000002000, 386071937786314752, 'db', '{"table": "ads_ont_dw_datasource"}', NULL, NULL, 0, 'system'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_table` WHERE `id` = 2026120400000002101);
INSERT IGNORE INTO `dw_dataset_field` (`id`, `table_id`, `origin_name`, `name`, `group_type`, `type`, `de_type`, `checked`, `column_index`, `ext_field`, `is_primary`) VALUES
(2026120400000002401, 2026120400000002101, 'id', 'id', 'q', 'bigint', '2', 1, 1, 0, 0),
(2026120400000002402, 2026120400000002101, 'name', 'name', 'd', 'varchar', '0', 1, 2, 0, 0),
(2026120400000002403, 2026120400000002101, 'description', 'description', 'd', 'varchar', '0', 1, 3, 0, 0),
(2026120400000002404, 2026120400000002101, 'type', 'type', 'd', 'varchar', '0', 1, 4, 0, 0),
(2026120400000002405, 2026120400000002101, 'status', 'status', 'd', 'varchar', '0', 1, 5, 0, 0),
(2026120400000002406, 2026120400000002101, 'version', 'version', 'd', 'varchar', '0', 1, 6, 0, 0),
(2026120400000002407, 2026120400000002101, 'create_by', 'create_by', 'd', 'varchar', '0', 1, 7, 0, 0),
(2026120400000002408, 2026120400000002101, 'update_time', 'update_time', 'd', 'datetime', '1', 1, 8, 0, 0);
INSERT IGNORE INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`) VALUES
(2026120400000002601, 2026120400000002101, 'id', '数据源ID', NULL, NULL, 0, 1, '数据源主键雪花ID'),
(2026120400000002602, 2026120400000002101, 'name', '数据源名称', NULL, NULL, 0, 1, '数据源展示名称，如 admin-mysql'),
(2026120400000002603, 2026120400000002101, 'description', '描述', NULL, NULL, 0, 1, '数据源用途说明'),
(2026120400000002604, 2026120400000002101, 'type', '数据源类型', NULL, '{"mysql": "MySQL", "doris": "Doris"}', 0, 1, '数据源引擎类型(mysql/doris)'),
(2026120400000002605, 2026120400000002101, 'status', '连通状态', NULL, '{"success": "连通", "unknown": "未校验"}', 0, 1, '最近一次连接校验状态(success=连通)'),
(2026120400000002606, 2026120400000002101, 'version', '版本', NULL, NULL, 0, 1, '数据源版本标识'),
(2026120400000002607, 2026120400000002101, 'create_by', '创建人', NULL, NULL, 0, 1, '创建人账号'),
(2026120400000002608, 2026120400000002101, 'update_time', '更新时间', NULL, NULL, 0, 0, '记录最后更新时间');
INSERT IGNORE INTO `dw_dataset_digest` (`id`, `dataset_id`, `summary`, `row_count_estimate`, `time_range`, `update_frequency`, `data_domain`) VALUES
(2026120400000002701, 2026120400000002101, '数仓数据源主数据（已剔除连接配置/账号密码），用于 AI 查询数仓接入了哪些源库与连通状态。', 0, '全量', '300s', 'metadata');
INSERT IGNORE INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`) VALUES
(2026120400000002801, 2026120400000002101, '["name", "type", "status"]', '["type", "status"]', '[]', 'update_time');

-- ---- 数据集主数据（ads_ont_dw_dataset）
INSERT INTO `dw_dataset_table` (`id`, `name`, `group_id`, `datasource_id`, `type`, `info`, `doris_sync`, `doris_table`, `deleted`, `create_by`)
SELECT 2026120400000002102, '数据集主数据（ads_ont_dw_dataset）', 2026120400000002000, 386071937786314752, 'db', '{"table": "ads_ont_dw_dataset"}', NULL, NULL, 0, 'system'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_table` WHERE `id` = 2026120400000002102);
INSERT IGNORE INTO `dw_dataset_field` (`id`, `table_id`, `origin_name`, `name`, `group_type`, `type`, `de_type`, `checked`, `column_index`, `ext_field`, `is_primary`) VALUES
(2026120400000002409, 2026120400000002102, 'id', 'id', 'q', 'bigint', '2', 1, 1, 0, 0),
(2026120400000002410, 2026120400000002102, 'name', 'name', 'd', 'varchar', '0', 1, 2, 0, 0),
(2026120400000002411, 2026120400000002102, 'group_id', 'group_id', 'q', 'bigint', '2', 1, 3, 0, 0),
(2026120400000002412, 2026120400000002102, 'group_name', 'group_name', 'd', 'varchar', '0', 1, 4, 0, 0),
(2026120400000002413, 2026120400000002102, 'datasource_id', 'datasource_id', 'q', 'bigint', '2', 1, 5, 0, 0),
(2026120400000002414, 2026120400000002102, 'datasource_name', 'datasource_name', 'd', 'varchar', '0', 1, 6, 0, 0),
(2026120400000002415, 2026120400000002102, 'type', 'type', 'd', 'varchar', '0', 1, 7, 0, 0),
(2026120400000002416, 2026120400000002102, 'doris_sync', 'doris_sync', 'q', 'tinyint', '2', 1, 8, 0, 0),
(2026120400000002417, 2026120400000002102, 'doris_table', 'doris_table', 'd', 'varchar', '0', 1, 9, 0, 0),
(2026120400000002418, 2026120400000002102, 'update_time', 'update_time', 'd', 'datetime', '1', 1, 10, 0, 0);
INSERT IGNORE INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`) VALUES
(2026120400000002609, 2026120400000002102, 'id', '数据集ID', NULL, NULL, 0, 1, '数据集主键雪花ID'),
(2026120400000002610, 2026120400000002102, 'name', '数据集名称', NULL, NULL, 0, 1, '数据集展示名称'),
(2026120400000002611, 2026120400000002102, 'group_id', '分组ID', NULL, NULL, 0, 1, '所属数据集分组ID'),
(2026120400000002612, 2026120400000002102, 'group_name', '分组名称', NULL, NULL, 0, 1, '所属数据集分组名称'),
(2026120400000002613, 2026120400000002102, 'datasource_id', '数据源ID', NULL, NULL, 0, 1, '数据集依附的数据源ID'),
(2026120400000002614, 2026120400000002102, 'datasource_name', '数据源名称', NULL, NULL, 0, 1, '数据集依附的数据源名称'),
(2026120400000002615, 2026120400000002102, 'type', '数据集类型', NULL, '{"db": "库表数据集", "doris": "Doris数据集"}', 0, 1, '数据集类型(db=库表,doris=Doris直连)'),
(2026120400000002616, 2026120400000002102, 'doris_sync', '是否Doris同步', NULL, '{"0": "否", "1": "是"}', 0, 1, '是否已同步至Doris(1=是)'),
(2026120400000002617, 2026120400000002102, 'doris_table', 'Doris表名', NULL, NULL, 0, 1, '同步后的Doris物理表名'),
(2026120400000002618, 2026120400000002102, 'update_time', '更新时间', NULL, NULL, 0, 0, '记录最后更新时间');
INSERT IGNORE INTO `dw_dataset_digest` (`id`, `dataset_id`, `summary`, `row_count_estimate`, `time_range`, `update_frequency`, `data_domain`) VALUES
(2026120400000002702, 2026120400000002102, '数仓语义数据集清单（含分组与所属数据源），用于 AI 定位可用数据集。', 0, '全量', '300s', 'metadata');
INSERT IGNORE INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`) VALUES
(2026120400000002802, 2026120400000002102, '["name", "group_name", "type"]', '["group_name", "datasource_name", "type"]', '[]', 'update_time');

-- ---- 同步任务主数据（ads_ont_dw_sync_task）
INSERT INTO `dw_dataset_table` (`id`, `name`, `group_id`, `datasource_id`, `type`, `info`, `doris_sync`, `doris_table`, `deleted`, `create_by`)
SELECT 2026120400000002103, '同步任务主数据（ads_ont_dw_sync_task）', 2026120400000002000, 386071937786314752, 'db', '{"table": "ads_ont_dw_sync_task"}', NULL, NULL, 0, 'system'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_table` WHERE `id` = 2026120400000002103);
INSERT IGNORE INTO `dw_dataset_field` (`id`, `table_id`, `origin_name`, `name`, `group_type`, `type`, `de_type`, `checked`, `column_index`, `ext_field`, `is_primary`) VALUES
(2026120400000002419, 2026120400000002103, 'id', 'id', 'q', 'bigint', '2', 1, 1, 0, 0),
(2026120400000002420, 2026120400000002103, 'name', 'name', 'd', 'varchar', '0', 1, 2, 0, 0),
(2026120400000002421, 2026120400000002103, 'source_datasource_id', 'source_datasource_id', 'q', 'bigint', '2', 1, 3, 0, 0),
(2026120400000002422, 2026120400000002103, 'source_datasource_name', 'source_datasource_name', 'd', 'varchar', '0', 1, 4, 0, 0),
(2026120400000002423, 2026120400000002103, 'source_table', 'source_table', 'd', 'varchar', '0', 1, 5, 0, 0),
(2026120400000002424, 2026120400000002103, 'target_table', 'target_table', 'd', 'varchar', '0', 1, 6, 0, 0),
(2026120400000002425, 2026120400000002103, 'sync_mode', 'sync_mode', 'd', 'varchar', '0', 1, 7, 0, 0),
(2026120400000002426, 2026120400000002103, 'status', 'status', 'd', 'varchar', '0', 1, 8, 0, 0),
(2026120400000002427, 2026120400000002103, 'last_sync_time', 'last_sync_time', 'd', 'datetime', '1', 1, 9, 0, 0),
(2026120400000002428, 2026120400000002103, 'sync_count', 'sync_count', 'q', 'bigint', '2', 1, 10, 0, 0),
(2026120400000002429, 2026120400000002103, 'update_time', 'update_time', 'd', 'datetime', '1', 1, 11, 0, 0);
INSERT IGNORE INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`) VALUES
(2026120400000002619, 2026120400000002103, 'id', '任务ID', NULL, NULL, 0, 1, '同步任务主键雪花ID'),
(2026120400000002620, 2026120400000002103, 'name', '任务名称', NULL, NULL, 0, 1, '同步任务名称，如 cdc_admin_sys_user'),
(2026120400000002621, 2026120400000002103, 'source_datasource_id', '源数据源ID', NULL, NULL, 0, 1, '同步来源数据源ID'),
(2026120400000002622, 2026120400000002103, 'source_datasource_name', '源数据源名称', NULL, NULL, 0, 1, '同步来源数据源名称'),
(2026120400000002623, 2026120400000002103, 'source_table', '源表', NULL, NULL, 0, 1, '同步来源物理表名'),
(2026120400000002624, 2026120400000002103, 'target_table', '目标表', NULL, NULL, 0, 1, 'Doris 目标表名(自动追加 _cdc_data 后缀)'),
(2026120400000002625, 2026120400000002103, 'sync_mode', '同步模式', NULL, '{"cdc": "实时CDC"}', 0, 1, '同步模式(cdc=实时变更捕获)'),
(2026120400000002626, 2026120400000002103, 'status', '运行状态', NULL, '{"running": "运行中", "stopped": "已停止", "error": "异常"}', 0, 1, '任务运行状态'),
(2026120400000002627, 2026120400000002103, 'last_sync_time', '最近同步时间', NULL, NULL, 0, 1, '最近一次同步完成时间'),
(2026120400000002628, 2026120400000002103, 'sync_count', '累计同步行数', NULL, NULL, 0, 1, '累计同步记录数'),
(2026120400000002629, 2026120400000002103, 'update_time', '更新时间', NULL, NULL, 0, 0, '记录最后更新时间');
INSERT IGNORE INTO `dw_dataset_digest` (`id`, `dataset_id`, `summary`, `row_count_estimate`, `time_range`, `update_frequency`, `data_domain`) VALUES
(2026120400000002703, 2026120400000002103, '数仓同步任务（SeaTunnel CDC）运行状态清单，已剔除错误详情，用于 AI 巡检同步链路。', 0, '全量', '300s', 'metadata');
INSERT IGNORE INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`) VALUES
(2026120400000002803, 2026120400000002103, '["name", "status", "source_datasource_name"]', '["status", "source_datasource_name", "sync_mode"]', '["sync_count"]', 'last_sync_time');

-- ---- 物化表配置（ads_ont_dw_materialized_table）
INSERT INTO `dw_dataset_table` (`id`, `name`, `group_id`, `datasource_id`, `type`, `info`, `doris_sync`, `doris_table`, `deleted`, `create_by`)
SELECT 2026120400000002104, '物化表配置（ads_ont_dw_materialized_table）', 2026120400000002000, 386071937786314752, 'db', '{"table": "ads_ont_dw_materialized_table"}', NULL, NULL, 0, 'system'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_table` WHERE `id` = 2026120400000002104);
INSERT IGNORE INTO `dw_dataset_field` (`id`, `table_id`, `origin_name`, `name`, `group_type`, `type`, `de_type`, `checked`, `column_index`, `ext_field`, `is_primary`) VALUES
(2026120400000002430, 2026120400000002104, 'id', 'id', 'q', 'bigint', '2', 1, 1, 0, 0),
(2026120400000002431, 2026120400000002104, 'table_name', 'table_name', 'd', 'varchar', '0', 1, 2, 0, 0),
(2026120400000002432, 2026120400000002104, 'description', 'description', 'd', 'varchar', '0', 1, 3, 0, 0),
(2026120400000002433, 2026120400000002104, 'sort_order', 'sort_order', 'q', 'int', '2', 1, 4, 0, 0),
(2026120400000002434, 2026120400000002104, 'enabled', 'enabled', 'q', 'tinyint', '2', 1, 5, 0, 0),
(2026120400000002435, 2026120400000002104, 'refresh_interval', 'refresh_interval', 'q', 'int', '2', 1, 6, 0, 0),
(2026120400000002436, 2026120400000002104, 'update_time', 'update_time', 'd', 'datetime', '1', 1, 7, 0, 0);
INSERT IGNORE INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`) VALUES
(2026120400000002630, 2026120400000002104, 'id', '物化表ID', NULL, NULL, 0, 1, '物化表配置主键雪花ID'),
(2026120400000002631, 2026120400000002104, 'table_name', '物化表名', NULL, NULL, 0, 1, 'Doris 物化表名，如 ads_ont_user'),
(2026120400000002632, 2026120400000002104, 'description', '说明', NULL, NULL, 0, 1, '物化表用途说明'),
(2026120400000002633, 2026120400000002104, 'sort_order', '刷新顺序', NULL, NULL, 0, 1, '物化刷新先后顺序'),
(2026120400000002634, 2026120400000002104, 'enabled', '是否启用', NULL, '{"0": "禁用", "1": "启用"}', 0, 1, '是否启用定时刷新(1=启用)'),
(2026120400000002635, 2026120400000002104, 'refresh_interval', '刷新间隔(秒)', NULL, NULL, 0, 1, '定时刷新间隔秒数'),
(2026120400000002636, 2026120400000002104, 'update_time', '更新时间', NULL, NULL, 0, 0, '记录最后更新时间');
INSERT IGNORE INTO `dw_dataset_digest` (`id`, `dataset_id`, `summary`, `row_count_estimate`, `time_range`, `update_frequency`, `data_domain`) VALUES
(2026120400000002704, 2026120400000002104, '数仓 ADS/DWD 物化表刷新配置（不含刷新 SQL 正文），用于 AI 查看物化链路。', 0, '全量', '300s', 'metadata');
INSERT IGNORE INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`) VALUES
(2026120400000002804, 2026120400000002104, '["table_name", "enabled"]', '["enabled"]', '["refresh_interval"]', 'update_time');

-- ---- 数据集发布接口（ads_ont_dw_published_api）
INSERT INTO `dw_dataset_table` (`id`, `name`, `group_id`, `datasource_id`, `type`, `info`, `doris_sync`, `doris_table`, `deleted`, `create_by`)
SELECT 2026120400000002105, '数据集发布接口（ads_ont_dw_published_api）', 2026120400000002000, 386071937786314752, 'db', '{"table": "ads_ont_dw_published_api"}', NULL, NULL, 0, 'system'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_table` WHERE `id` = 2026120400000002105);
INSERT IGNORE INTO `dw_dataset_field` (`id`, `table_id`, `origin_name`, `name`, `group_type`, `type`, `de_type`, `checked`, `column_index`, `ext_field`, `is_primary`) VALUES
(2026120400000002437, 2026120400000002105, 'id', 'id', 'q', 'bigint', '2', 1, 1, 0, 0),
(2026120400000002438, 2026120400000002105, 'name', 'name', 'd', 'varchar', '0', 1, 2, 0, 0),
(2026120400000002439, 2026120400000002105, 'dataset_id', 'dataset_id', 'q', 'bigint', '2', 1, 3, 0, 0),
(2026120400000002440, 2026120400000002105, 'dataset_name', 'dataset_name', 'd', 'varchar', '0', 1, 4, 0, 0),
(2026120400000002441, 2026120400000002105, 'api_code', 'api_code', 'd', 'varchar', '0', 1, 5, 0, 0),
(2026120400000002442, 2026120400000002105, 'description', 'description', 'd', 'varchar', '0', 1, 6, 0, 0),
(2026120400000002443, 2026120400000002105, 'status', 'status', 'q', 'tinyint', '2', 1, 7, 0, 0),
(2026120400000002444, 2026120400000002105, 'create_by', 'create_by', 'd', 'varchar', '0', 1, 8, 0, 0),
(2026120400000002445, 2026120400000002105, 'update_time', 'update_time', 'd', 'datetime', '1', 1, 9, 0, 0);
INSERT IGNORE INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`) VALUES
(2026120400000002637, 2026120400000002105, 'id', '接口ID', NULL, NULL, 0, 1, '发布接口主键雪花ID'),
(2026120400000002638, 2026120400000002105, 'name', '接口名称', NULL, NULL, 0, 1, '发布接口名称'),
(2026120400000002639, 2026120400000002105, 'dataset_id', '数据集ID', NULL, NULL, 0, 1, '发布的源数据集ID'),
(2026120400000002640, 2026120400000002105, 'dataset_name', '数据集名称', NULL, NULL, 0, 1, '发布的源数据集名称'),
(2026120400000002641, 2026120400000002105, 'api_code', '接口编码', NULL, NULL, 0, 1, '开放路径段编码'),
(2026120400000002642, 2026120400000002105, 'description', '描述', NULL, NULL, 0, 1, '接口用途说明'),
(2026120400000002643, 2026120400000002105, 'status', '状态', NULL, '{"0": "停用", "1": "启用"}', 0, 1, '接口启停状态(1=启用,0=停用)'),
(2026120400000002644, 2026120400000002105, 'create_by', '创建人', NULL, NULL, 0, 1, '创建人账号'),
(2026120400000002645, 2026120400000002105, 'update_time', '更新时间', NULL, NULL, 0, 0, '记录最后更新时间');
INSERT IGNORE INTO `dw_dataset_digest` (`id`, `dataset_id`, `summary`, `row_count_estimate`, `time_range`, `update_frequency`, `data_domain`) VALUES
(2026120400000002705, 2026120400000002105, '数据集对外发布接口清单，已剔除令牌/盐/摘要等凭据列。', 0, '全量', '300s', 'metadata');
INSERT IGNORE INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`) VALUES
(2026120400000002805, 2026120400000002105, '["name", "dataset_name", "status"]', '["status", "dataset_name"]', '[]', 'update_time');

