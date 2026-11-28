-- 演示数据（真实前后端联调基线）
-- 目的：让监控/数据仓库/BI 的空表具备最小真实数据，联调时表格与卡片有内容可验。
-- 口径：固定 id（2026112400000009xxx），WHERE NOT EXISTS 保证重复执行安全；create_by='admin' 与登录账号一致。
SET NAMES utf8mb4;

-- ---------- 监控：通知渠道 ----------
INSERT INTO `monitor_db`.`monitor_alert_channel` (`id`,`name`,`type`,`config`,`priority`,`enabled`,`test_status`,`create_by`)
SELECT 2026112400000009101,'运维邮件组','EMAIL','{"smtpHost":"smtp.example.com","smtpPort":465,"username":"alert@example.com","password":"demo-only","from":"alert@example.com","to":"ops@example.com","ssl":true}',10,1,'SUCCESS','admin'
WHERE NOT EXISTS (SELECT 1 FROM `monitor_db`.`monitor_alert_channel` WHERE `id`=2026112400000009101);

INSERT INTO `monitor_db`.`monitor_alert_channel` (`id`,`name`,`type`,`config`,`priority`,`enabled`,`test_status`,`create_by`)
SELECT 2026112400000009102,'站内右上角弹窗','SYSTEM_MESSAGE','{"position":"TOP_RIGHT","duration":8}',20,1,'SUCCESS','admin'
WHERE NOT EXISTS (SELECT 1 FROM `monitor_db`.`monitor_alert_channel` WHERE `id`=2026112400000009102);

INSERT INTO `monitor_db`.`monitor_alert_channel` (`id`,`name`,`type`,`config`,`priority`,`enabled`,`test_status`,`create_by`)
SELECT 2026112400000009103,'值班钉钉群','DINGTALK','{"webhook":"https://oapi.dingtalk.com/robot/send?access_token=demo-only","atMobiles":[]}',30,0,NULL,'admin'
WHERE NOT EXISTS (SELECT 1 FROM `monitor_db`.`monitor_alert_channel` WHERE `id`=2026112400000009103);

-- ---------- 监控：规则（表为空时补两条） ----------
INSERT INTO `monitor_db`.`monitor_rule` (`id`,`name`,`rule_code`,`system_preset`,`description`,`alert_type`,`alert_methods`,`alert_position`,`alert_level`,`cron_expression`,`enabled`,`status`,`channel_ids`,`notification_limit`,`notification_count`,`create_by`)
SELECT 2026112400000009001,'数据同步延迟监控','DEMO_SYNC_DELAY',0,'CDC 同步延迟超过 5 分钟时触发告警','SYSTEM','SITE_POPUP,EMAIL','TOP_RIGHT','HIGH','0 0/5 * * * ?',1,'1','[2026112400000009101,2026112400000009102]',0,0,'admin'
WHERE NOT EXISTS (SELECT 1 FROM `monitor_db`.`monitor_rule` WHERE `id`=2026112400000009001);

INSERT INTO `monitor_db`.`monitor_rule` (`id`,`name`,`rule_code`,`system_preset`,`description`,`alert_type`,`alert_methods`,`alert_position`,`alert_level`,`cron_expression`,`enabled`,`status`,`channel_ids`,`notification_limit`,`notification_count`,`create_by`)
SELECT 2026112400000009002,'数据集行数异常波动','DEMO_DATASET_ROW_DRIFT',0,'数据集行数环比波动超过 30% 时触发告警','DATASET','SITE_POPUP','CENTER','MEDIUM','0 0 * * * ?',1,'1','[2026112400000009102]',0,0,'admin'
WHERE NOT EXISTS (SELECT 1 FROM `monitor_db`.`monitor_rule` WHERE `id`=2026112400000009002);

-- ---------- 监控：告警事件 ----------
INSERT INTO `monitor_db`.`monitor_alert_event` (`id`,`rule_id`,`rule_name`,`alert_type`,`metric_name`,`metric_field`,`operator`,`trigger_value`,`expected_value`,`alert_methods`,`alert_position`,`alert_level`,`notification_content`,`site_read`,`trigger_time`,`create_time`)
SELECT 2026112400000009201,2026112400000009001,'数据同步延迟监控','SYSTEM','同步延迟','delay_minutes','>','12','5','SITE_POPUP,EMAIL','TOP_RIGHT','HIGH','【紧急】数据同步延迟监控触发：延迟 12 分钟，超过阈值 5 分钟',0,NOW() - INTERVAL 20 MINUTE,NOW() - INTERVAL 20 MINUTE
WHERE NOT EXISTS (SELECT 1 FROM `monitor_db`.`monitor_alert_event` WHERE `id`=2026112400000009201);

INSERT INTO `monitor_db`.`monitor_alert_event` (`id`,`rule_id`,`rule_name`,`alert_type`,`metric_name`,`metric_field`,`operator`,`trigger_value`,`expected_value`,`alert_methods`,`alert_position`,`alert_level`,`notification_content`,`site_read`,`trigger_time`,`create_time`)
SELECT 2026112400000009202,2026112400000009001,'数据同步延迟监控','SYSTEM','同步延迟','delay_minutes','>','8','5','SITE_POPUP','TOP_RIGHT','MEDIUM','【重要】数据同步延迟监控触发：延迟 8 分钟',1,NOW() - INTERVAL 3 HOUR,NOW() - INTERVAL 3 HOUR
WHERE NOT EXISTS (SELECT 1 FROM `monitor_db`.`monitor_alert_event` WHERE `id`=2026112400000009202);

INSERT INTO `monitor_db`.`monitor_alert_event` (`id`,`rule_id`,`rule_name`,`alert_type`,`metric_name`,`metric_field`,`operator`,`trigger_value`,`expected_value`,`alert_methods`,`alert_position`,`alert_level`,`notification_content`,`site_read`,`trigger_time`,`create_time`)
SELECT 2026112400000009203,2026112400000009002,'数据集行数异常波动','DATASET','行数波动率','row_drift','>','32%','30%','SITE_POPUP','CENTER','LOW','【一般】数据集行数异常波动触发：波动率 32%',0,NOW() - INTERVAL 1 DAY,NOW() - INTERVAL 1 DAY
WHERE NOT EXISTS (SELECT 1 FROM `monitor_db`.`monitor_alert_event` WHERE `id`=2026112400000009203);

INSERT INTO `monitor_db`.`monitor_alert_event` (`id`,`rule_id`,`rule_name`,`alert_type`,`metric_name`,`metric_field`,`operator`,`trigger_value`,`expected_value`,`alert_methods`,`alert_position`,`alert_level`,`notification_content`,`site_read`,`trigger_time`,`create_time`)
SELECT 2026112400000009204,2026112400000009002,'数据集行数异常波动','DATASET','行数波动率','row_drift','>','41%','30%','SITE_POPUP','CENTER','MEDIUM','【重要】数据集行数异常波动触发：波动率 41%',1,NOW() - INTERVAL 2 DAY,NOW() - INTERVAL 2 DAY
WHERE NOT EXISTS (SELECT 1 FROM `monitor_db`.`monitor_alert_event` WHERE `id`=2026112400000009204);

-- ---------- 监控：通知历史 ----------
INSERT INTO `monitor_db`.`monitor_notification_history` (`id`,`rule_id`,`rule_name`,`event_id`,`channel_type`,`channel_name`,`recipient`,`trigger_value`,`expected_value`,`metric_field`,`operator`,`notification_content`,`send_status`,`retry_count`,`sent_time`,`trigger_time`)
SELECT 2026112400000009301,2026112400000009001,'数据同步延迟监控',2026112400000009201,'EMAIL','运维邮件组','ops@example.com','12','5','delay_minutes','>','【紧急】数据同步延迟监控触发：延迟 12 分钟','SENT',0,NOW() - INTERVAL 19 MINUTE,NOW() - INTERVAL 20 MINUTE
WHERE NOT EXISTS (SELECT 1 FROM `monitor_db`.`monitor_notification_history` WHERE `id`=2026112400000009301);

INSERT INTO `monitor_db`.`monitor_notification_history` (`id`,`rule_id`,`rule_name`,`event_id`,`channel_type`,`channel_name`,`recipient`,`trigger_value`,`expected_value`,`metric_field`,`operator`,`notification_content`,`send_status`,`error_message`,`retry_count`,`trigger_time`)
SELECT 2026112400000009302,2026112400000009001,'数据同步延迟监控',2026112400000009201,'DINGTALK','值班钉钉群','值班群','12','5','delay_minutes','>','【紧急】数据同步延迟监控触发：延迟 12 分钟','FAILED','通道已停用，未投递',0,NOW() - INTERVAL 20 MINUTE
WHERE NOT EXISTS (SELECT 1 FROM `monitor_db`.`monitor_notification_history` WHERE `id`=2026112400000009302);

INSERT INTO `monitor_db`.`monitor_notification_history` (`id`,`rule_id`,`rule_name`,`event_id`,`channel_type`,`channel_name`,`recipient`,`trigger_value`,`expected_value`,`metric_field`,`operator`,`notification_content`,`send_status`,`retry_count`,`sent_time`,`trigger_time`)
SELECT 2026112400000009303,2026112400000009002,'数据集行数异常波动',2026112400000009203,'SYSTEM_MESSAGE','站内右上角弹窗','admin','32%','30%','row_drift','>','【一般】数据集行数异常波动触发：波动率 32%','SENT',0,NOW() - INTERVAL 1 DAY,NOW() - INTERVAL 1 DAY
WHERE NOT EXISTS (SELECT 1 FROM `monitor_db`.`monitor_notification_history` WHERE `id`=2026112400000009303);

-- ---------- 数据仓库：同步任务 ----------
INSERT INTO `data_warehouse`.`dw_sync_task` (`id`,`name`,`source_datasource_id`,`source_table`,`target_table`,`sync_mode`,`status`,`sync_count`,`last_sync_time`,`create_by`)
SELECT 2026112400000009401,'演示-CDC-用户表同步',382953240540479488,'sys_user','ods_sys_user','cdc','stopped',1280,NOW() - INTERVAL 2 HOUR,1
WHERE NOT EXISTS (SELECT 1 FROM `data_warehouse`.`dw_sync_task` WHERE `id`=2026112400000009401);

INSERT INTO `data_warehouse`.`dw_sync_task` (`id`,`name`,`source_datasource_id`,`source_table`,`target_table`,`sync_mode`,`cron_expression`,`status`,`sync_count`,`last_sync_time`,`create_by`)
SELECT 2026112400000009402,'演示-批量-数据集表同步',382953240540479488,'dw_dataset_table','ods_dw_dataset_table','batch','0 0 2 * * ?','stopped',420,NOW() - INTERVAL 1 DAY,1
WHERE NOT EXISTS (SELECT 1 FROM `data_warehouse`.`dw_sync_task` WHERE `id`=2026112400000009402);

-- ---------- 数据仓库：物化表 ----------
INSERT INTO `data_warehouse`.`dw_materialized_table` (`id`,`table_name`,`description`,`refresh_sql`,`sort_order`,`enabled`,`refresh_interval`)
SELECT 2026112400000009501,'mv_user_daily_active','用户日活物化表','SELECT DATE(create_time) AS dt, COUNT(DISTINCT id) AS dau FROM sys_user.sys_user WHERE deleted = 0 GROUP BY DATE(create_time)',10,1,300
WHERE NOT EXISTS (SELECT 1 FROM `data_warehouse`.`dw_materialized_table` WHERE `id`=2026112400000009501);

INSERT INTO `data_warehouse`.`dw_materialized_table` (`id`,`table_name`,`description`,`refresh_sql`,`sort_order`,`enabled`,`refresh_interval`)
SELECT 2026112400000009502,'mv_dataset_row_count','数据集行数统计物化表','SELECT dataset_id, COUNT(*) AS row_count FROM data_warehouse.dw_dataset_table WHERE deleted = 0 GROUP BY dataset_id',20,0,600
WHERE NOT EXISTS (SELECT 1 FROM `data_warehouse`.`dw_materialized_table` WHERE `id`=2026112400000009502);

-- ---------- BI：大屏（create_by=admin、publish_scope=ALL，登录账号可见） ----------
INSERT INTO `data_bi`.`bi_panel_group` (`id`,`name`,`pid`,`level`,`node_type`,`panel_style`,`panel_data`,`status`,`publish_scope`,`is_home`,`create_by`)
SELECT 2026112400000009601,'运营驾驶舱',0,1,'panel','{"width":1920,"height":1080,"background":"#0b1220","theme":"dark"}','{"charts":[]}','published','ALL',1,'admin'
WHERE NOT EXISTS (SELECT 1 FROM `data_bi`.`bi_panel_group` WHERE `id`=2026112400000009601);

INSERT INTO `data_bi`.`bi_panel_group` (`id`,`name`,`pid`,`level`,`node_type`,`panel_style`,`panel_data`,`status`,`publish_scope`,`is_home`,`create_by`)
SELECT 2026112400000009602,'数据资产总览',0,1,'panel','{"width":1920,"height":1080,"background":"#0b1220","theme":"dark"}','{"charts":[]}','published','ALL',0,'admin'
WHERE NOT EXISTS (SELECT 1 FROM `data_bi`.`bi_panel_group` WHERE `id`=2026112400000009602);

INSERT INTO `data_bi`.`bi_panel_group` (`id`,`name`,`pid`,`level`,`node_type`,`panel_style`,`panel_data`,`status`,`publish_scope`,`is_home`,`create_by`)
SELECT 2026112400000009603,'草稿-监控大盘',0,1,'panel','{"width":1920,"height":1080,"background":"#0b1220","theme":"dark"}','{"charts":[]}','draft','ALL',0,'admin'
WHERE NOT EXISTS (SELECT 1 FROM `data_bi`.`bi_panel_group` WHERE `id`=2026112400000009603);

-- ---------- BI：模板 ----------
INSERT INTO `data_bi`.`bi_panel_template` (`id`,`name`,`template_type`,`category`,`panel_style`,`panel_data`,`charts`,`create_by`)
SELECT 2026112400000009701,'深色运营大屏模板','self','overview','{"width":1920,"height":1080,"background":"#0b1220","theme":"dark"}','{"charts":[]}','[]','admin'
WHERE NOT EXISTS (SELECT 1 FROM `data_bi`.`bi_panel_template` WHERE `id`=2026112400000009701);

INSERT INTO `data_bi`.`bi_panel_template` (`id`,`name`,`template_type`,`category`,`panel_style`,`panel_data`,`charts`,`create_by`)
SELECT 2026112400000009702,'浅色数据总览模板','self','analysis','{"width":1920,"height":1080,"background":"#f8fafc","theme":"light"}','{"charts":[]}','[]','admin'
WHERE NOT EXISTS (SELECT 1 FROM `data_bi`.`bi_panel_template` WHERE `id`=2026112400000009702);

