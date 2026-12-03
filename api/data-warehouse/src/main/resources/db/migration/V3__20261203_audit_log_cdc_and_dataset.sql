-- ============================================================================
-- V3: 注册等保安全审计表 dwd_admin_audit_log 的物化清洗任务与语义数据集元数据
-- 配合 ops/seatunnel/jobs/cdc_user_operation_log.conf 与 ops/doris/dwd_admin_audit_log.sql
-- ============================================================================

-- 1) 注册 dwd_admin_audit_log 清洗调度任务
INSERT INTO `dw_materialized_table` (`id`, `table_name`, `description`, `refresh_sql`, `sort_order`, `enabled`, `refresh_interval`)
SELECT 2026120300000001010,
       'dwd_admin_audit_log',
       '等保安全审计表(DWD)：从 cdc_user_operation_log 过滤 is_audit=1 及高危资源操作，补齐部门/角色维度，185天动态分区留存',
       'INSERT INTO datahub.dwd_admin_audit_log SELECT o.create_time AS event_time, o.id, o.message_id, COALESCE(NULLIF(o.trace_id, ''''), o.request_id) AS trace_id, o.request_id, o.operator_id, o.operator_name, u.dept_id, d.dept_name, r.role_names, o.module, o.operation, o.description, o.http_method, o.request_uri, o.risk_level, o.resource_type, o.resource_id, o.before_value, o.after_value, o.request_params, COALESCE(o.status, 1) AS status, o.error_msg, o.execution_time, o.ip, NOW() AS create_time FROM datahub.cdc_user_operation_log o LEFT JOIN datahub.sys_user_cdc_data u ON o.operator_id = u.id AND u.deleted = 0 LEFT JOIN datahub.sys_department_cdc_data d ON u.dept_id = d.id AND d.deleted = 0 LEFT JOIN (SELECT ur.user_id, GROUP_CONCAT(sr.role_name, '','') AS role_names FROM datahub.sys_user_role_cdc_data ur INNER JOIN datahub.sys_role_cdc_data sr ON ur.role_id = sr.id AND sr.deleted = 0 GROUP BY ur.user_id) r ON o.operator_id = r.user_id WHERE (o.is_audit = 1 OR o.resource_type IN (''SYS_USER'',''SYS_ROLE'',''SYS_ROLE_GROUP'',''SYS_PERMISSION'',''SYS_MENU'',''SYS_DEPT'',''SYS_CONFIG'',''SYS_AUTH'')) AND o.create_time >= DATE_SUB(NOW(), INTERVAL 1 DAY) AND NOT EXISTS (SELECT 1 FROM datahub.dwd_admin_audit_log t WHERE t.id = o.id AND t.event_time = o.create_time)',
       50,
       1,
       60
WHERE NOT EXISTS (SELECT 1 FROM `dw_materialized_table` WHERE `table_name` = 'dwd_admin_audit_log');

-- 2) 注册数据集分组：04_等保安全审计域
INSERT INTO `dw_dataset_group` (`id`, `name`, `pid`, `level`, `type`, `create_by`)
SELECT 2026120300000001000, '04_等保安全审计域', 0, 1, 'group', 1
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_group` WHERE `id` = 2026120300000001000);

-- 3) 注册数据集：dwd_admin_audit_log
INSERT INTO `dw_dataset_table` (`id`, `name`, `group_id`, `datasource_id`, `type`, `info`, `doris_sync`, `doris_table`, `deleted`, `create_by`)
SELECT 2026120300000001001,
       '等保安全审计日志 (dwd_admin_audit_log)',
       2026120300000001000,
       NULL,
       'doris',
       '{"table":"dwd_admin_audit_log","database":"datahub","retentionDays":185}',
       1,
       'dwd_admin_audit_log',
       0,
       'system'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_table` WHERE `id` = 2026120300000001001);

-- 4) 注册数据集字段 (dw_dataset_field)
INSERT IGNORE INTO `dw_dataset_field` (`id`, `table_id`, `origin_name`, `name`, `group_type`, `type`, `de_type`, `checked`, `column_index`, `ext_field`, `is_primary`) VALUES
(2026120300000001101, 2026120300000001001, 'id', '日志ID', 'd', 'BIGINT', '2', 1, 1, 0, 1),
(2026120300000001102, 2026120300000001001, 'event_time', '审计时间', 'd', 'DATETIME', '1', 1, 2, 0, 0),
(2026120300000001103, 2026120300000001001, 'trace_id', '全链路TraceId', 'd', 'VARCHAR', '0', 1, 3, 0, 0),
(2026120300000001104, 2026120300000001001, 'operator_name', '操作人', 'd', 'VARCHAR', '0', 1, 4, 0, 0),
(2026120300000001105, 2026120300000001001, 'dept_name', '所属部门', 'd', 'VARCHAR', '0', 1, 5, 0, 0),
(2026120300000001106, 2026120300000001001, 'role_names', '操作人角色', 'd', 'VARCHAR', '0', 1, 6, 0, 0),
(2026120300000001107, 2026120300000001001, 'module', '业务模块', 'd', 'VARCHAR', '0', 1, 7, 0, 0),
(2026120300000001108, 2026120300000001001, 'operation', '操作类型', 'd', 'VARCHAR', '0', 1, 8, 0, 0),
(2026120300000001109, 2026120300000001001, 'risk_level', '风险等级', 'd', 'VARCHAR', '0', 1, 9, 0, 0),
(2026120300000001110, 2026120300000001001, 'resource_type', '资源类型', 'd', 'VARCHAR', '0', 1, 10, 0, 0),
(2026120300000001111, 2026120300000001001, 'resource_id', '资源标识', 'd', 'VARCHAR', '0', 1, 11, 0, 0),
(2026120300000001112, 2026120300000001001, 'status', '结果状态', 'd', 'TINYINT', '2', 1, 12, 0, 0),
(2026120300000001113, 2026120300000001001, 'before_value', '变更前快照', 'd', 'STRING', '0', 1, 13, 0, 0),
(2026120300000001114, 2026120300000001001, 'after_value', '变更后快照', 'd', 'STRING', '0', 1, 14, 0, 0),
(2026120300000001115, 2026120300000001001, 'ip', '客户端IP', 'd', 'VARCHAR', '0', 1, 15, 0, 0),
(2026120300000001116, 2026120300000001001, 'execution_time', '耗时(ms)', 'q', 'BIGINT', '2', 1, 16, 0, 0);

-- 5) 注册字段语义、枚举说明与脱敏标注 (dw_dataset_field_meta)
INSERT IGNORE INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`) VALUES
(2026120300000001201, 2026120300000001001, 'event_time', '审计时间', 'auditTime', NULL, 0, 1, '事件发生时间（按天动态分区，留存>=185天）'),
(2026120300000001202, 2026120300000001001, 'operator_name', '操作人', 'operator', NULL, 0, 1, '操作人用户名'),
(2026120300000001203, 2026120300000001001, 'risk_level', '风险等级', 'riskLevel', '["LOW","MEDIUM","HIGH"]', 0, 1, '操作风险等级：LOW=低风险, MEDIUM=中风险, HIGH=高危'),
(2026120300000001204, 2026120300000001001, 'resource_type', '资源类型', 'resourceType', '["SYS_USER","SYS_ROLE","SYS_ROLE_GROUP","SYS_PERMISSION","SYS_MENU","SYS_DEPT","SYS_CONFIG","SYS_AUTH"]', 0, 1, '被操作的安全资源对象类型'),
(2026120300000001205, 2026120300000001001, 'status', '结果状态', 'resultStatus', '[{"value":1,"label":"成功"},{"value":0,"label":"失败"}]', 0, 1, '操作执行结果状态'),
(2026120300000001206, 2026120300000001001, 'trace_id', '全链路TraceId', 'traceId', NULL, 0, 1, '全链路追踪标识（兼容网关 X-Request-Id）'),
(2026120300000001207, 2026120300000001001, 'before_value', '变更前快照', 'beforeValue', NULL, 1, 0, '变更前关键状态快照（已统一脱敏密码/TOTP/Token/手机号）'),
(2026120300000001208, 2026120300000001001, 'after_value', '变更后快照', 'afterValue', NULL, 1, 0, '变更后关键状态快照（已统一脱敏密码/TOTP/Token/手机号）'),
(2026120300000001209, 2026120300000001001, 'ip', '客户端IP', 'clientIp', NULL, 1, 0, '请求来源IP地址');

-- 6) 注册数据集摘要与查询推荐
INSERT IGNORE INTO `dw_dataset_digest` (`id`, `dataset_id`, `summary`, `row_count_estimate`, `time_range`, `update_frequency`, `data_domain`) VALUES
(2026120300000001301, 2026120300000001001, '等保2.0三级安全审计数据集，由操作日志经 SeaTunnel CDC 同步至 Doris 并在 DWD 层清洗派生，覆盖认证、权限/角色、系统配置、密码重置及批量导入导出等高危事件，只读隔离且留存>=180天。', 0, '最近185天', '60s', 'log');

INSERT IGNORE INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`) VALUES
(2026120300000001401, 2026120300000001001, '["event_time","operator_name","risk_level","resource_type","status","trace_id"]', '["risk_level","resource_type","module","operator_name","dept_name"]', '["execution_time"]', 'event_time');
