-- ============================================================================
-- ai-demo-v2 · 数据仓库 + 数据智能 BI 库终态结构（V1.0 基线）
-- 来源：V1 真实库 mysqldump --no-data 导出（2026-11-22，.artifacts/mysql-export/dw-bi/）
--   data_warehouse：13 张 dw_* 表
--   data_bi：16 张 bi_* 表（含迁移链遗漏的 bi_panel_publish_user）
-- 拼接规则：保留 DROP TABLE IF EXISTS + CREATE TABLE 终态结构，剥离 dump 头尾注释与条件指令；
--   两库各含 sys_scheduler_job_slot（调度字典表，admin 模块已建，此处排除防重复）；
--   Doris 侧业务数据表不迁移（SeaTunnel 同步自动建表，Bean 拍板）。
-- 执行说明：按 USE 分段切换目标库；建库（CREATE DATABASE）由部署侧 init 链负责，utf8mb4。
-- ============================================================================

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- 第一部分：data_warehouse（数据仓库）
-- ---------------------------------------------------------------------------

USE data_warehouse;

-- Table structure for table `dw_dataset_digest`

DROP TABLE IF EXISTS `dw_dataset_digest`;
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

-- Table structure for table `dw_dataset_field`

DROP TABLE IF EXISTS `dw_dataset_field`;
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

-- Table structure for table `dw_dataset_field_meta`

DROP TABLE IF EXISTS `dw_dataset_field_meta`;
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

-- Table structure for table `dw_dataset_group`

DROP TABLE IF EXISTS `dw_dataset_group`;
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

-- Table structure for table `dw_dataset_join`

DROP TABLE IF EXISTS `dw_dataset_join`;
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

-- Table structure for table `dw_dataset_recommend`

DROP TABLE IF EXISTS `dw_dataset_recommend`;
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

-- Table structure for table `dw_dataset_table`

DROP TABLE IF EXISTS `dw_dataset_table`;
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

-- Table structure for table `dw_datasource`

DROP TABLE IF EXISTS `dw_datasource`;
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

-- Table structure for table `dw_materialized_table`

DROP TABLE IF EXISTS `dw_materialized_table`;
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

-- Table structure for table `dw_published_api`

DROP TABLE IF EXISTS `dw_published_api`;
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

-- Table structure for table `dw_seatunnel_job`

DROP TABLE IF EXISTS `dw_seatunnel_job`;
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

-- Table structure for table `dw_sync_restart_batch`

DROP TABLE IF EXISTS `dw_sync_restart_batch`;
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

-- Table structure for table `dw_sync_task`

DROP TABLE IF EXISTS `dw_sync_task`;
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
  `create_by` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint DEFAULT '0',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------------
-- 第二部分：data_bi（数据智能 BI）
-- ---------------------------------------------------------------------------

USE data_bi;

-- Table structure for table `bi_chart_view`

DROP TABLE IF EXISTS `bi_chart_view`;
CREATE TABLE `bi_chart_view` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `name` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '图表名称',
  `title` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '图表标题',
  `panel_id` bigint NOT NULL COMMENT '所属大屏ID',
  `table_id` bigint DEFAULT NULL COMMENT '关联数据集ID',
  `type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '图表类型',
  `render` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT 'echarts' COMMENT '渲染引擎',
  `x_axis` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT 'X轴字段(JSON)',
  `x_axis_ext` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT 'X轴扩展字段',
  `y_axis` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT 'Y轴字段(JSON)',
  `y_axis_ext` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT 'Y轴扩展字段',
  `custom_attr` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '视觉属性(JSON)',
  `custom_style` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '样式(JSON)',
  `custom_filter` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '过滤条件(JSON)',
  `result_count` int DEFAULT '1000' COMMENT '最大返回行数',
  `refresh_enable` int DEFAULT '0' COMMENT '是否自动刷新',
  `refresh_time` int DEFAULT '60' COMMENT '刷新间隔(秒)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `linkage_config` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
  `jump_config` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
  `drill_config` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
  `advanced_config` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
  PRIMARY KEY (`id`),
  KEY `idx_panel` (`panel_id`),
  KEY `idx_table` (`table_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='图表视图';

-- Table structure for table `bi_field_permission`

DROP TABLE IF EXISTS `bi_field_permission`;
CREATE TABLE `bi_field_permission` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `dataset_id` bigint NOT NULL COMMENT '数据集ID',
  `field_name` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '字段名',
  `target_type` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '目标类型: user/role',
  `target_id` bigint NOT NULL COMMENT '目标ID',
  `permission` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'hidden' COMMENT '权限: hidden(隐藏)/masked(脱敏)/visible(可见)',
  `mask_rule` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '脱敏规则: phone/email/idcard/custom',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_dataset` (`dataset_id`),
  KEY `idx_target` (`target_type`,`target_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='字段级权限';

-- Table structure for table `bi_meeting_board_setting`

DROP TABLE IF EXISTS `bi_meeting_board_setting`;
CREATE TABLE `bi_meeting_board_setting` (
  `id` bigint NOT NULL,
  `setting_key` varchar(64) NOT NULL,
  `month_dataset_id` bigint DEFAULT NULL,
  `day_dataset_id` bigint DEFAULT NULL,
  `display_mode` varchar(16) NOT NULL DEFAULT 'basic',
  `resolution_width` int NOT NULL DEFAULT '1920',
  `resolution_height` int NOT NULL DEFAULT '1080',
  `month_fields_json` text NOT NULL,
  `day_fields_json` text NOT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `basic_month_fields_json` text,
  `basic_day_fields_json` text,
  `large_month_fields_json` text,
  `large_day_fields_json` text,
  `auto_height` tinyint(1) NOT NULL DEFAULT '1',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_meeting_board_setting_key` (`setting_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table structure for table `bi_panel_design`

DROP TABLE IF EXISTS `bi_panel_design`;
CREATE TABLE `bi_panel_design` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `panel_id` bigint NOT NULL COMMENT '所属大屏ID',
  `component_id` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '组件唯一标识',
  `component_type` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'view' COMMENT 'view=图表, public=公共',
  `component_style` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '组件样式(JSON)',
  `component_position` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '组件位置(JSON)',
  `component_details` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '组件详情(JSON)',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_panel` (`panel_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='大屏组件布局';

-- Table structure for table `bi_panel_filter`

DROP TABLE IF EXISTS `bi_panel_filter`;
CREATE TABLE `bi_panel_filter` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `panel_id` bigint NOT NULL COMMENT '所属大屏ID',
  `component_id` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '组件唯一标识',
  `filter_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '过滤类型: select/daterange/text/number',
  `field_name` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '绑定的数据集字段名',
  `dataset_id` bigint DEFAULT NULL COMMENT '绑定的数据集ID',
  `label` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '显示标签',
  `default_value` varchar(256) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '默认值',
  `options_json` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '选项配置(JSON): 下拉选项/日期范围/数值范围',
  `style_json` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '样式配置(JSON): 宽度/高度/颜色',
  `required` tinyint NOT NULL DEFAULT '0' COMMENT '是否必填',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_panel` (`panel_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='大屏过滤组件';

-- Table structure for table `bi_panel_group`

DROP TABLE IF EXISTS `bi_panel_group`;
CREATE TABLE `bi_panel_group` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `name` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '大屏名称',
  `pid` bigint NOT NULL DEFAULT '0' COMMENT '父级ID',
  `level` int NOT NULL DEFAULT '1' COMMENT '层级',
  `node_type` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'panel' COMMENT 'folder=文件夹, panel=大屏',
  `panel_style` longtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '全局样式(JSON)',
  `panel_data` longtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '组件布局(JSON)',
  `snapshot` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT 'çœ‹æ¿é¢„è§ˆå¿«ç…§(base64)',
  `status` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT 'draft' COMMENT 'draft / published',
  `publish_scope` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'ALL' COMMENT 'å‘å¸ƒèŒƒå›´: ALL=å…¨éƒ¨ç™»å½•ç”¨æˆ·, SELECTED=æŒ‡å®šç”¨æˆ·',
  `is_home` tinyint NOT NULL DEFAULT '0' COMMENT '是否为系统首页驾驶舱(全局唯一, 1=是)',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '更新人',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` int NOT NULL DEFAULT '0' COMMENT '删除标记',
  `is_default` tinyint DEFAULT '0' COMMENT '默认驾驶舱标记(1=系统内置默认驾驶舱,全表唯一,不可删除)',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='大屏定义';

-- Table structure for table `bi_panel_home_scope`

DROP TABLE IF EXISTS `bi_panel_home_scope`;
CREATE TABLE `bi_panel_home_scope` (
  `id` bigint NOT NULL COMMENT '主键 ID（雪花）',
  `scope_type` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '作用域类型：ROLE_GROUP=角色组，USER=个人',
  `scope_id` bigint NOT NULL DEFAULT '0' COMMENT '作用域 ID：ROLE_GROUP=角色组ID，USER=用户ID',
  `panel_id` bigint NOT NULL COMMENT '首页大屏 ID（bi_panel_group.id）',
  `create_by` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建人',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '更新人',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scope` (`scope_type`,`scope_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='驾驶舱首页作用域绑定表';

-- Table structure for table `bi_panel_link`

DROP TABLE IF EXISTS `bi_panel_link`;
CREATE TABLE `bi_panel_link` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `panel_id` bigint NOT NULL COMMENT '大屏ID',
  `valid` int NOT NULL DEFAULT '1' COMMENT '是否有效',
  `enable_pwd` int DEFAULT '0' COMMENT '是否启用密码',
  `pwd` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '访问密码',
  `expire_time` datetime DEFAULT NULL COMMENT '链接过期时间（到期拒绝公开访问）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `token` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '公开链接不透明令牌',
  `context_snapshot` json DEFAULT NULL COMMENT '创建分享时的用户上下文快照',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_panel` (`panel_id`),
  UNIQUE KEY `uk_bi_panel_link_token` (`token`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='大屏公开链接';

-- Table structure for table `bi_panel_publish_target`

DROP TABLE IF EXISTS `bi_panel_publish_target`;
CREATE TABLE `bi_panel_publish_target` (
  `id` bigint NOT NULL COMMENT '主键（雪花ID）',
  `panel_id` bigint NOT NULL COMMENT '大屏ID',
  `target_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '目标类型：ROLE=角色 / ROLE_GROUP=角色组',
  `target_id` bigint NOT NULL COMMENT '目标ID（sys_role.id / sys_role_group.id）',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_panel_target` (`panel_id`,`target_type`,`target_id`),
  KEY `idx_panel` (`panel_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='大屏发布目标（角色/角色组）';

-- Table structure for table `bi_panel_publish_user`

DROP TABLE IF EXISTS `bi_panel_publish_user`;
CREATE TABLE `bi_panel_publish_user` (
  `panel_id` bigint NOT NULL COMMENT 'å¤§å±ID',
  `user_id` bigint NOT NULL COMMENT 'èŽ·å‡†æŸ¥çœ‹çš„ç”¨æˆ·ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'æŽˆæƒæ—¶é—´',
  PRIMARY KEY (`panel_id`,`user_id`),
  KEY `idx_user_panel` (`user_id`,`panel_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='å¤§å±å‘å¸ƒç”¨æˆ·æŽˆæƒ';

-- Table structure for table `bi_panel_published`

DROP TABLE IF EXISTS `bi_panel_published`;
CREATE TABLE `bi_panel_published` (
  `panel_id` bigint NOT NULL,
  `content` longtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `publish_scope` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT 'ALL',
  `published_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `published_time` datetime DEFAULT NULL,
  PRIMARY KEY (`panel_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='大屏发布冻结内容';

-- Table structure for table `bi_panel_share`

DROP TABLE IF EXISTS `bi_panel_share`;
CREATE TABLE `bi_panel_share` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `panel_id` bigint NOT NULL COMMENT '大屏ID',
  `target_type` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'user / role',
  `target_id` bigint NOT NULL COMMENT '目标用户/角色ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_panel` (`panel_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='大屏分享';

-- Table structure for table `bi_panel_template`

DROP TABLE IF EXISTS `bi_panel_template`;
CREATE TABLE `bi_panel_template` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `name` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '模板名称',
  `template_type` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT 'self' COMMENT 'system=系统, self=自建',
  `category` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '模板分类: ops=运营看板, overview=数据概览, monitor=监控大屏, NULL=未分类',
  `panel_style` longtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '全局样式(JSON)',
  `panel_data` longtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '组件布局(JSON)',
  `charts` longtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '图表配置(JSON数组,含原始ID与完整渲染配置)',
  `snapshot` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT '缩略图(base64)',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='大屏模板';

-- Table structure for table `bi_row_permission`

DROP TABLE IF EXISTS `bi_row_permission`;
CREATE TABLE `bi_row_permission` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `dataset_id` bigint NOT NULL COMMENT '数据集ID',
  `target_type` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '目标类型: user/role',
  `target_id` bigint NOT NULL COMMENT '目标ID(用户ID或角色ID)',
  `field_name` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '过滤字段名',
  `operator` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT '=' COMMENT '操作符: =/!=/IN/LIKE/>/<',
  `filter_value` varchar(512) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '过滤值',
  `enabled` tinyint NOT NULL DEFAULT '1' COMMENT '是否启用',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_dataset` (`dataset_id`),
  KEY `idx_target` (`target_type`,`target_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='行级权限规则';

-- Table structure for table `bi_template_usage`

DROP TABLE IF EXISTS `bi_template_usage`;
CREATE TABLE `bi_template_usage` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `template_id` bigint NOT NULL COMMENT '模板ID',
  `panel_id` bigint NOT NULL COMMENT '由模板创建的大屏ID',
  `user_id` bigint NOT NULL COMMENT '使用者用户ID',
  `username` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '使用者用户名(网关注入)',
  `real_name` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '使用者姓名(网关注入)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '使用时间',
  PRIMARY KEY (`id`),
  KEY `idx_template` (`template_id`),
  KEY `idx_panel` (`panel_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='模板使用记录';

-- Table structure for table `bi_user_favorite`

DROP TABLE IF EXISTS `bi_user_favorite`;
CREATE TABLE `bi_user_favorite` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `target_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '收藏类型: panel/dataset',
  `target_id` bigint NOT NULL COMMENT '目标ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_target` (`user_id`,`target_type`,`target_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户收藏';

-- ---------------------------------------------------------------------------
-- 第三部分：最小权限（权威口径 V1 init.sql:2486-2487）
-- ---------------------------------------------------------------------------
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP, REFERENCES, CREATE TEMPORARY TABLES ON data_bi.* TO 'ai_user'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP, REFERENCES, CREATE TEMPORARY TABLES ON data_warehouse.* TO 'ai_user'@'%';
