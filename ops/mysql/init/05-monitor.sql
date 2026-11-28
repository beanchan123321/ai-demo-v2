-- 2026-11-10 [FIX] by [GLM] CHB：补 SET NAMES utf8mb4（docker-entrypoint mysql 客户端默认 latin1，中文按字节误读致乱码/超长）
SET NAMES utf8mb4;

-- AI-GEN:2026-10-23 [MOD] by [GLM] CHB
-- ============================================================
-- 监控告警服务数据库初始化脚本
-- Monitor Service Database Initialization
-- AI-GEN:2026-10-14 [NEW] by [GLM] ZR（按 192.168.1.29 monitor_db 真实结构重写：
--   修正库名漂移 monitor→monitor_db、补 trigger_time/collected_value/metric_field 等
--   代码实际写入但 DDL 缺失的列、移除不存在的 ai_agent_enabled/agent_id 遗留列，
--   并加入 5.9 需求新增的告警事件表与系统指标表）
-- ============================================================

-- v2 口径（2026-11-28 ADV-141 微服务拆库）：监控服务独立 monitor_db，与 admin-api 数据源分离。
-- 来源：V1 mysql/init/monitor-init.sql（只读参考），仅改库归属，表结构未改。
CREATE DATABASE IF NOT EXISTS monitor_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE monitor_db;

-- ============================================================
-- 1. 监控规则表 (monitor_rule)
-- ============================================================
DROP TABLE IF EXISTS monitor_rule;
CREATE TABLE monitor_rule (
    id BIGINT PRIMARY KEY COMMENT '主键 ID',
    name VARCHAR(100) NOT NULL COMMENT '规则名称',
    -- v2 追加（2026-11-24）：对齐 V1 migration/zz-20261027-sys-message-and-dlq-preset-rule.sql
    rule_code VARCHAR(64) NULL COMMENT '系统预置规则编码（如 DLQ_DEAD_LETTER），用户自建为 NULL',
    system_preset TINYINT NOT NULL DEFAULT 0 COMMENT '1=系统预置规则：禁删可改',
    description VARCHAR(500) COMMENT '任务描述/规则描述',
    datasource_id BIGINT NULL COMMENT '关联的数据集数据源 ID（SYSTEM 预置规则为 NULL）',
    datasource_type VARCHAR(20) COMMENT '数据源类型（遗留列）',
    -- @AI-GEN:2026-10-22 [NEW] 数据集 ID 是取数唯一依据；dataset_table_name 仅保存数据集名称用于展示
    dataset_id BIGINT COMMENT '关联数据集 ID（data-warehouse dw_dataset_table.id）',
    exec_user_id BIGINT COMMENT '规则执行用户 ID（数据集 SQL 系统参数注入身份）',
    dataset_table_name VARCHAR(100) NULL COMMENT '数据集名称（展示用，SYSTEM 预置规则为 NULL）',
    metric_fields JSON COMMENT '指标字段配置 [{"field":"count(*)","operator":">","threshold":100,"metricName":"订单总量"}]',
    metric_fields_json TEXT COMMENT '指标字段配置（遗留冗余列）',
    alert_type VARCHAR(32) NOT NULL DEFAULT 'DATASET' COMMENT '告警类型：DATASET=自定义数据集指标，SYSTEM=系统预置告警',
    alert_methods VARCHAR(200) COMMENT '告警方式 JSON 数组：SITE_POPUP=站内弹窗，SITE_GLOBAL=全局提示，EMAIL=邮箱',
    alert_position VARCHAR(32) DEFAULT 'TOP_RIGHT' COMMENT '站内展示位置：TOP/TOP_RIGHT/BOTTOM_RIGHT/CENTER',
    alert_level VARCHAR(32) NOT NULL DEFAULT 'MEDIUM' COMMENT '告警等级：LOW=一般，MEDIUM=重要，HIGH=紧急',
    cron_expression VARCHAR(50) NOT NULL COMMENT 'Cron 表达式，例如：0 */5 * * * ?',
    enabled TINYINT DEFAULT 0 COMMENT '是否启用：0=禁用，1=启用',
    status VARCHAR(20) DEFAULT '0' COMMENT '运行状态：0=空闲，1=执行中',
    last_run_time DATETIME COMMENT '上次执行时间',
    next_run_time DATETIME COMMENT '下次预计执行时间',
    error_count INT DEFAULT 0 COMMENT '错误次数',
    channel_ids JSON COMMENT '通知渠道 ID 列表',
    notification_limit INT DEFAULT 0 COMMENT '通知总次数上限，0 表示不限制',
    notification_count INT DEFAULT 0 COMMENT '已通知次数',
    create_by VARCHAR(100) COMMENT '创建人',
    update_by VARCHAR(100) COMMENT '更新人',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted TINYINT DEFAULT 0 COMMENT '逻辑删除标记：0=未删除，1=已删除',

    INDEX idx_ds_id (datasource_id),
    INDEX idx_dataset_id (dataset_id),
    INDEX idx_enabled (enabled),
    INDEX idx_status (status),
    UNIQUE KEY uk_name (name),
    UNIQUE KEY uk_rule_code (rule_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='监控规则表';

-- ============================================================
-- 2. 通知渠道配置表 (monitor_alert_channel)
-- ============================================================
DROP TABLE IF EXISTS monitor_alert_channel;
CREATE TABLE monitor_alert_channel (
    id BIGINT PRIMARY KEY COMMENT '主键 ID',
    name VARCHAR(100) NOT NULL COMMENT '渠道名称',
    type ENUM('EMAIL','SMS','DINGTALK','WECHAT','SYSTEM_MESSAGE') NOT NULL COMMENT '渠道类型',
    config JSON NOT NULL COMMENT '配置参数 JSON',
    priority INT DEFAULT 0 COMMENT '优先级（数字越小优先级越高）',
    enabled TINYINT DEFAULT 1 COMMENT '是否启用',
    test_status VARCHAR(20) COMMENT '测试状态：success/fail/error',
    test_error_message TEXT COMMENT '测试错误信息',
    last_test_time DATETIME COMMENT '最后测试时间',
    create_by VARCHAR(50) COMMENT '创建人',
    update_by VARCHAR(50) COMMENT '更新人',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    UNIQUE KEY uk_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='通知渠道配置表';

-- ============================================================
-- 3. 通知历史记录表 (monitor_notification_history)
-- ============================================================
DROP TABLE IF EXISTS monitor_notification_history;
CREATE TABLE monitor_notification_history (
    id BIGINT PRIMARY KEY COMMENT '主键 ID',
    rule_id BIGINT NOT NULL COMMENT '监控规则 ID',
    rule_name VARCHAR(100) COMMENT '规则名称',
    event_id BIGINT COMMENT '关联告警事件 ID',
    channel_type ENUM('EMAIL','SMS','DINGTALK','WECHAT','SYSTEM_MESSAGE') COMMENT '通知渠道类型',
    channel_name VARCHAR(100) COMMENT '渠道名称',
    recipient VARCHAR(200) COMMENT '接收者 (手机号/邮箱等)',
    trigger_value VARCHAR(200) COMMENT '触发值',
    expected_value VARCHAR(200) COMMENT '预期值/阈值',
    metric_field VARCHAR(100) COMMENT '触发指标字段',
    operator VARCHAR(10) COMMENT '比较运算符',
    notification_content TEXT COMMENT '通知内容',
    ai_analysis TEXT COMMENT 'AI 分析结果',
    send_status ENUM('PENDING','SENT','FAILED','RETRY') DEFAULT 'PENDING' COMMENT '发送状态',
    error_message TEXT COMMENT '错误信息',
    fail_reason TEXT COMMENT '失败原因（遗留列）',
    retry_count INT DEFAULT 0 COMMENT '重试次数',
    sent_time DATETIME COMMENT '发送时间',
    trigger_time DATETIME COMMENT '告警触发时间',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',

    INDEX idx_rule_id (rule_id),
    INDEX idx_event_id (event_id),
    INDEX idx_channel_type (channel_type),
    INDEX idx_send_status (send_status),
    -- //@AI-GEN:2026-11-07 [MOD] by [GLM] CHB 分页 create_time,id 稳定排序 + 规则过滤/事件关联复合索引
    INDEX idx_create_time (create_time, id),
    INDEX idx_rule_create_time (rule_id, create_time, id),
    INDEX idx_event_create_time (event_id, create_time, id),
    INDEX idx_retry_scan (send_status, channel_type, retry_count, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='通知历史记录表';

-- ============================================================
-- 4. 监控日志表 (monitor_log)
-- ============================================================
DROP TABLE IF EXISTS monitor_log;
CREATE TABLE monitor_log (
    id BIGINT PRIMARY KEY COMMENT '主键 ID',
    rule_id BIGINT NOT NULL COMMENT '监控规则 ID',
    rule_name VARCHAR(100) COMMENT '规则名称',
    run_time DATETIME NOT NULL COMMENT '执行时间',
    status ENUM('SUCCESS','TRIGGERED','NORMAL','ERROR') NOT NULL COMMENT '执行状态',
    collected_value VARCHAR(200) COMMENT '采集值/执行结果说明',
    duration_ms INT COMMENT '耗时 (毫秒)',
    error_message TEXT COMMENT '错误信息',
    ai_result TEXT COMMENT 'AI 分析结果（遗留列）',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',

    INDEX idx_rule_id (rule_id),
    INDEX idx_run_time (run_time),
    INDEX idx_status (status),
    -- //@AI-GEN:2026-11-07 [MOD] by [GLM] CHB 规则执行记录分页 run_time,id 稳定排序（消除 filesort）
    INDEX idx_rule_run_time (rule_id, run_time, id),
    INDEX idx_run_time_id (run_time, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='监控日志表';

-- ============================================================
-- 5. 告警事件表 (monitor_alert_event)
-- ============================================================
DROP TABLE IF EXISTS monitor_alert_event;
CREATE TABLE monitor_alert_event (
    id BIGINT PRIMARY KEY COMMENT '主键 ID（雪花）',
    rule_id BIGINT NOT NULL COMMENT '监控规则 ID',
    rule_name VARCHAR(100) COMMENT '规则名称快照',
    alert_type VARCHAR(32) DEFAULT 'DATASET' COMMENT '告警类型：DATASET=数据集指标，SYSTEM=系统预置',
    metric_name VARCHAR(100) COMMENT '命中指标名称',
    metric_field VARCHAR(100) COMMENT '命中指标字段（数据集字段或系统指标键）',
    operator VARCHAR(16) COMMENT '运算符',
    trigger_value VARCHAR(64) COMMENT '触发值',
    expected_value VARCHAR(64) COMMENT '阈值',
    alert_methods VARCHAR(200) COMMENT '告警方式快照 JSON：SITE_POPUP/SITE_GLOBAL/EMAIL',
    alert_position VARCHAR(32) COMMENT '站内展示位置：TOP/TOP_RIGHT/BOTTOM_RIGHT/CENTER',
    alert_level VARCHAR(16) COMMENT '告警等级快照：LOW/MEDIUM/HIGH',
    notification_content TEXT COMMENT '告警内容',
    site_read TINYINT DEFAULT 0 COMMENT '站内已读：0=未读，1=已读',
    site_read_time DATETIME COMMENT '站内已读时间',
    trigger_time DATETIME NOT NULL COMMENT '触发时间',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted TINYINT DEFAULT 0 COMMENT '逻辑删除：0=未删除，1=已删除',

    INDEX idx_rule_id (rule_id),
    INDEX idx_trigger_time (trigger_time),
    INDEX idx_site_read (site_read, deleted),
    -- //@AI-GEN:2026-11-07 [MOD] by [GLM] CHB 告警分页/未读轮询：deleted + 时间序复合索引，id 兜底稳定翻页
    INDEX idx_deleted_trigger (deleted, trigger_time, id),
    INDEX idx_unread_trigger (deleted, site_read, trigger_time, id),
    INDEX idx_type_trigger (deleted, alert_type, trigger_time, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='告警事件表';

-- ============================================================
-- 6. 系统指标时序表 (monitor_system_metric)
-- ============================================================
DROP TABLE IF EXISTS monitor_system_metric;
CREATE TABLE monitor_system_metric (
    id BIGINT PRIMARY KEY COMMENT '主键 ID（雪花）',
    metric_key VARCHAR(64) NOT NULL COMMENT '指标键：CONNECTION_FAIL/CONNECTION_TIMEOUT/CONNECTION_BROKEN/POOL_EXHAUSTED/QUERY_RESPONSE_TIME/CONN_ACQUIRE_WAIT/QUERY_EXEC_TIME/TRANSFER_RATE/AUTH_FAIL/PERMISSION_CHANGE/ABNORMAL_ACCESS/PWD_EXPIRING',
    datasource_id BIGINT COMMENT '关联数据源 ID（全局类指标为空）',
    metric_value DOUBLE NOT NULL COMMENT '指标值',
    unit VARCHAR(16) COMMENT '单位：ms/MB/s/count',
    context VARCHAR(500) COMMENT '上下文 JSON（主机、错误信息等）',
    event_time DATETIME NOT NULL COMMENT '指标发生时间',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',

    INDEX idx_key_time (metric_key, event_time),
    INDEX idx_datasource (datasource_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统指标时序表';

-- ============================================================
-- 种子数据 - 示例监控规则
-- ============================================================
INSERT INTO monitor_rule
    (id, name, description, datasource_id, dataset_table_name, metric_fields, cron_expression, enabled, status, create_by, update_by)
VALUES
    (1,
     '订单量突增监控',
     '订单总量超过 100 时告警',
     352096994170241024,
     'sales_orders',
     '[{"field":"count(*)","operator":">","threshold":100,"metricName":"订单总量"}]',
     '0 */5 * * * ?',
     0,
     '0',
     'admin',
     'admin');

-- ============================================================
-- 种子数据 - 系统消息渠道 + 日志死信队列预置规则
-- 来源：V1 mysql/migration/zz-20261027-sys-message-and-dlq-preset-rule.sql
-- ============================================================
INSERT IGNORE INTO monitor_alert_channel
    (id, name, type, config, priority, enabled, create_by, create_time)
VALUES
    (2026102700000000101, '系统消息', 'SYSTEM_MESSAGE', '{"targetUserIds":["1"]}', 0, 1, 'system', NOW());

INSERT IGNORE INTO monitor_rule
    (id, name, rule_code, system_preset, description, alert_type, alert_methods, alert_position, alert_level,
     metric_fields, channel_ids, cron_expression, enabled, status, error_count,
     notification_limit, notification_count, create_by, update_by, create_time, update_time, deleted)
VALUES
    (2026102700000000102, '日志死信队列告警', 'DLQ_DEAD_LETTER', 1,
     'admin-log 消费失败进入死信队列时触发（日志流水可能丢失，需人工核查）。系统预置规则：可配置修改，不可删除；停用后死信告警不再产生。',
     'SYSTEM', '["SITE_POPUP"]', 'TOP_RIGHT', 'HIGH',
     '[{"field":"DLQ_DEAD_LETTER","operator":">=","threshold":1,"metricName":"死信消息数"}]',
     '["2026102700000000101"]', NULL, 1, '0', 0, 0, 0, 'system', 'system', NOW(), NOW(), 0);

-- ============================================================
-- 权限授予
-- ============================================================
-- ai_user_monitor 在 04-users.sh 已获得 monitor_db 库 DML 授权，此处不再重复 GRANT。

-- ============================================================
-- 输出完成信息
-- ============================================================
SELECT '✅ 监控服务数据库初始化完成！' AS message;
-- 集群定时任务槽位（RuleExecutionLock 分布式锁，与 admin 库同名表结构一致但库内独立）
CREATE TABLE IF NOT EXISTS sys_scheduler_job_slot (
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='集群定时任务槽位（Redis 主备切换下的强一致判重，monitor_db 本地）';
SELECT CONCAT('📊 表数量：', COUNT(*)) AS table_count FROM information_schema.tables WHERE table_schema = 'monitor_db' AND table_type = 'BASE TABLE';
