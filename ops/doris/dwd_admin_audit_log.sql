-- ============================================================================
-- Doris ODS / DWD 等保安全审计表建表、清洗任务与权限隔离脚本
-- 满足等保 2.0 三级：独立存储、防篡改（只读隔离）、留存 >= 180 天（配置 185 天动态分区）
-- ============================================================================

CREATE DATABASE IF NOT EXISTS `datahub`;
USE `datahub`;

-- ----------------------------------------------------------------------------
-- 1. ODS 贴源层：cdc_user_operation_log（由 SeaTunnel CDC 实时同步）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `datahub`.`cdc_user_operation_log` (
    `id` BIGINT NOT NULL COMMENT '主键ID (雪花ID)',
    `message_id` VARCHAR(40) NULL COMMENT 'RocketMQ消息ID',
    `module` VARCHAR(50) NOT NULL COMMENT '模块名称',
    `operation` VARCHAR(50) NOT NULL COMMENT '操作类型',
    `description` VARCHAR(255) NULL COMMENT '操作描述',
    `http_method` VARCHAR(10) NULL COMMENT '请求方法',
    `request_uri` VARCHAR(255) NULL COMMENT '请求路径',
    `request_params` STRING NULL COMMENT '请求参数(已脱敏)',
    `execution_time` BIGINT NULL COMMENT '执行耗时(ms)',
    `status` TINYINT NULL COMMENT '操作状态(0:失败,1:成功)',
    `error_msg` STRING NULL COMMENT '错误信息',
    `operator_id` BIGINT NULL COMMENT '操作人ID',
    `operator_name` VARCHAR(50) NULL COMMENT '操作人用户名',
    `ip` VARCHAR(50) NULL COMMENT '请求IP',
    `request_id` VARCHAR(64) NULL COMMENT '网关请求ID',
    `is_audit` TINYINT NOT NULL DEFAULT "0" COMMENT '是否属于等保审计事件(0:否,1:是)',
    `risk_level` VARCHAR(16) NOT NULL DEFAULT "LOW" COMMENT '风险等级(LOW/MEDIUM/HIGH)',
    `resource_type` VARCHAR(64) NULL COMMENT '操作对象类型',
    `resource_id` VARCHAR(64) NULL COMMENT '操作对象标识',
    `before_value` STRING NULL COMMENT '变更前关键快照(已脱敏)',
    `after_value` STRING NULL COMMENT '变更后关键快照(已脱敏)',
    `trace_id` VARCHAR(64) NULL COMMENT '全链路追踪ID',
    `create_time` DATETIME NOT NULL COMMENT '创建时间'
)
UNIQUE KEY(`id`)
DISTRIBUTED BY HASH(`id`) BUCKETS 4
PROPERTIES (
    "replication_num" = "1",
    "enable_unique_key_merge_on_write" = "true"
);

-- ----------------------------------------------------------------------------
-- 2. DWD 等保审计层：dwd_admin_audit_log（独立存储、按天动态分区、留存 >= 180 天）
--    采用 DUPLICATE KEY 模型，只追加不覆盖，配合只读权限实现防篡改留存
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `datahub`.`dwd_admin_audit_log` (
    `event_time` DATETIME NOT NULL COMMENT '审计事件时间(分区列)',
    `id` BIGINT NOT NULL COMMENT '源操作日志雪花ID',
    `message_id` VARCHAR(40) NULL COMMENT '消息幂等ID',
    `trace_id` VARCHAR(64) NULL COMMENT '全链路追踪ID',
    `request_id` VARCHAR(64) NULL COMMENT '网关请求ID',
    `operator_id` BIGINT NULL COMMENT '操作人ID',
    `operator_name` VARCHAR(50) NULL COMMENT '操作人用户名',
    `dept_id` BIGINT NULL COMMENT '操作人部门ID(维度补齐)',
    `dept_name` VARCHAR(100) NULL COMMENT '操作人部门名称(维度补齐)',
    `role_names` VARCHAR(255) NULL COMMENT '操作人角色列表(维度补齐)',
    `module` VARCHAR(50) NOT NULL COMMENT '模块名称',
    `operation` VARCHAR(50) NOT NULL COMMENT '操作类型',
    `description` VARCHAR(255) NULL COMMENT '操作描述',
    `http_method` VARCHAR(10) NULL COMMENT 'HTTP方法',
    `request_uri` VARCHAR(255) NULL COMMENT '请求URI',
    `risk_level` VARCHAR(16) NOT NULL DEFAULT "LOW" COMMENT '风险等级(LOW/MEDIUM/HIGH)',
    `resource_type` VARCHAR(64) NULL COMMENT '操作对象类型',
    `resource_id` VARCHAR(64) NULL COMMENT '操作对象主键或标识',
    `before_value` STRING NULL COMMENT '变更前关键快照(已脱敏)',
    `after_value` STRING NULL COMMENT '变更后关键快照(已脱敏)',
    `request_params` STRING NULL COMMENT '脱敏请求参数',
    `status` TINYINT NOT NULL DEFAULT "1" COMMENT '结果状态(0:失败,1:成功)',
    `error_msg` STRING NULL COMMENT '错误信息',
    `execution_time` BIGINT NULL COMMENT '耗时(ms)',
    `ip` VARCHAR(50) NULL COMMENT '客户端IP',
    `create_time` DATETIME NOT NULL COMMENT '入库时间'
)
DUPLICATE KEY(`event_time`, `id`)
PARTITION BY RANGE(`event_time`) ()
DISTRIBUTED BY HASH(`id`) BUCKETS 4
PROPERTIES (
    "replication_num" = "1",
    "dynamic_partition.enable" = "true",
    "dynamic_partition.time_unit" = "DAY",
    "dynamic_partition.start" = "-185",
    "dynamic_partition.end" = "3",
    "dynamic_partition.prefix" = "p",
    "dynamic_partition.buckets" = "4",
    "dynamic_partition.create_history_partition" = "true"
);

-- ----------------------------------------------------------------------------
-- 3. DWD 清洗 SQL（增量调度写入，按 id 幂等防重，补齐操作人部门/角色维度）
--    可由数据仓库调度器定期执行或通过异步 JOB 调度
-- ----------------------------------------------------------------------------
-- INSERT INTO `datahub`.`dwd_admin_audit_log`
-- SELECT
--     o.`create_time` AS `event_time`,
--     o.`id`,
--     o.`message_id`,
--     COALESCE(NULLIF(o.`trace_id`, ''), o.`request_id`) AS `trace_id`,
--     o.`request_id`,
--     o.`operator_id`,
--     o.`operator_name`,
--     u.`dept_id`,
--     d.`dept_name`,
--     r.`role_names`,
--     o.`module`,
--     o.`operation`,
--     o.`description`,
--     o.`http_method`,
--     o.`request_uri`,
--     o.`risk_level`,
--     o.`resource_type`,
--     o.`resource_id`,
--     o.`before_value`,
--     o.`after_value`,
--     o.`request_params`,
--     COALESCE(o.`status`, 1) AS `status`,
--     o.`error_msg`,
--     o.`execution_time`,
--     o.`ip`,
--     NOW() AS `create_time`
-- FROM `datahub`.`cdc_user_operation_log` o
-- LEFT JOIN `datahub`.`sys_user_cdc_data` u
--     ON o.`operator_id` = u.`id` AND u.`deleted` = 0
-- LEFT JOIN `datahub`.`sys_department_cdc_data` d
--     ON u.`dept_id` = d.`id` AND d.`deleted` = 0
-- LEFT JOIN (
--     SELECT ur.`user_id`, GROUP_CONCAT(sr.`role_name`, ',') AS `role_names`
--     FROM `datahub`.`sys_user_role_cdc_data` ur
--     INNER JOIN `datahub`.`sys_role_cdc_data` sr ON ur.`role_id` = sr.`id` AND sr.`deleted` = 0
--     GROUP BY ur.`user_id`
-- ) r ON o.`operator_id` = r.`user_id`
-- WHERE (
--     o.`is_audit` = 1
--     OR o.`resource_type` IN ('SYS_USER','SYS_ROLE','SYS_ROLE_GROUP','SYS_PERMISSION','SYS_MENU','SYS_DEPT','SYS_CONFIG','SYS_AUTH')
-- )
-- AND o.`create_time` >= DATE_SUB(NOW(), INTERVAL 1 DAY)
-- AND NOT EXISTS (
--     SELECT 1 FROM `datahub`.`dwd_admin_audit_log` t
--     WHERE t.`id` = o.`id` AND t.`event_time` = o.`create_time`
-- );

-- ----------------------------------------------------------------------------
-- 4. 权限隔离：等保审计表仅对审计只读账号开放 SELECT，严禁业务账号 DELETE / UPDATE
-- ----------------------------------------------------------------------------
-- CREATE ROLE IF NOT EXISTS `role_audit_readonly`;
-- GRANT SELECT_PRIV ON `datahub`.`dwd_admin_audit_log` TO ROLE `role_audit_readonly`;
-- CREATE USER IF NOT EXISTS 'audit_reader'@'%' IDENTIFIED BY '${DORIS_AUDIT_READER_PASSWORD}';
-- GRANT ROLE `role_audit_readonly` TO 'audit_reader'@'%';
-- REVOKE LOAD_PRIV, ALTER_PRIV, DROP_PRIV ON `datahub`.`dwd_admin_audit_log` FROM 'ai_biz_user'@'%';
