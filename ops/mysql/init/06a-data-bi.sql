-- =============================================================================
-- ai-demo-v2 · data_bi 建库脚本（ADV-143，2026-11-28）
-- 来源：运行库 ai-v2-mysql mysqldump 只读导出（13 张 bi_* + Flyway 历史 + job_slot）。
-- 说明：MySQL 官方镜像 docker-entrypoint 按文件名字典序执行；
--       本脚本必须先于 07-demo-data.sql 的 data_bi 跨库种子执行（见 DICTIONARY 初始化序列注记）。
-- =============================================================================
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `data_bi` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE `data_bi`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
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
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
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
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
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
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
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
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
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
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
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
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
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
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `bi_panel_publish_user` (
  `panel_id` bigint NOT NULL COMMENT 'å¤§å±ID',
  `user_id` bigint NOT NULL COMMENT 'èŽ·å‡†æŸ¥çœ‹çš„ç”¨æˆ·ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'æŽˆæƒæ—¶é—´',
  PRIMARY KEY (`panel_id`,`user_id`),
  KEY `idx_user_panel` (`user_id`,`panel_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='å¤§å±å‘å¸ƒç”¨æˆ·æŽˆæƒ';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `bi_panel_published` (
  `panel_id` bigint NOT NULL,
  `content` longtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `publish_scope` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT 'ALL',
  `published_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `published_time` datetime DEFAULT NULL,
  PRIMARY KEY (`panel_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='大屏发布冻结内容';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `bi_panel_share` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `panel_id` bigint NOT NULL COMMENT '大屏ID',
  `target_type` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'user / role',
  `target_id` bigint NOT NULL COMMENT '目标用户/角色ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_panel` (`panel_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='大屏分享';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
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
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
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
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `bi_user_favorite` (
  `id` bigint NOT NULL COMMENT '雪花ID',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `target_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '收藏类型: panel/dataset',
  `target_id` bigint NOT NULL COMMENT '目标ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_target` (`user_id`,`target_type`,`target_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户收藏';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `flyway_schema_history_data_bi` (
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
  KEY `flyway_schema_history_data_bi_s_idx` (`success`)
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='集群定时任务槽位（Redis 主备切换下的强一致判重）';
/*!40101 SET character_set_client = @saved_cs_client */;
