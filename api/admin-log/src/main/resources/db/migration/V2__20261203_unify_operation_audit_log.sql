-- ============================================================================
-- V2: 合并操作日志与 AdminAuditLog（源头单写 + 数仓清洗派生审计日志）
-- 1. 为 user_operation_log 补齐等保审计最小字段超集（幂等加列 + 索引）
-- 2. 旧 admin_audit_log 表暂不物理 DROP，仅停写并标记 deprecated 保留历史数据过渡
-- ============================================================================

-- 1) is_audit
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_operation_log' AND COLUMN_NAME = 'is_audit'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE `user_operation_log` ADD COLUMN `is_audit` TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''是否属于等保审计事件(0:否,1:是)'' AFTER `request_id`',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2) risk_level
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_operation_log' AND COLUMN_NAME = 'risk_level'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE `user_operation_log` ADD COLUMN `risk_level` VARCHAR(16) NOT NULL DEFAULT ''LOW'' COMMENT ''风险等级(LOW/MEDIUM/HIGH)'' AFTER `is_audit`',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3) resource_type
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_operation_log' AND COLUMN_NAME = 'resource_type'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE `user_operation_log` ADD COLUMN `resource_type` VARCHAR(64) DEFAULT NULL COMMENT ''操作对象类型(如SYS_USER/SYS_ROLE/SYS_CONFIG)'' AFTER `risk_level`',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 4) resource_id
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_operation_log' AND COLUMN_NAME = 'resource_id'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE `user_operation_log` ADD COLUMN `resource_id` VARCHAR(64) DEFAULT NULL COMMENT ''操作对象主键或业务标识'' AFTER `resource_type`',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 5) before_value
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_operation_log' AND COLUMN_NAME = 'before_value'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE `user_operation_log` ADD COLUMN `before_value` TEXT COMMENT ''变更前关键快照(已脱敏)'' AFTER `resource_id`',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 6) after_value
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_operation_log' AND COLUMN_NAME = 'after_value'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE `user_operation_log` ADD COLUMN `after_value` TEXT COMMENT ''变更后关键快照(已脱敏)'' AFTER `before_value`',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 7) trace_id
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_operation_log' AND COLUMN_NAME = 'trace_id'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE `user_operation_log` ADD COLUMN `trace_id` VARCHAR(64) DEFAULT NULL COMMENT ''全链路追踪ID'' AFTER `after_value`',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 8) 索引：idx_is_audit_create_time / idx_risk_level / idx_resource_type_id / idx_trace_id
SET @idx_exists := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_operation_log' AND INDEX_NAME = 'idx_is_audit_create_time'
);
SET @ddl := IF(@idx_exists = 0,
    'ALTER TABLE `user_operation_log` ADD KEY `idx_is_audit_create_time` (`is_audit`, `create_time`)',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_operation_log' AND INDEX_NAME = 'idx_risk_level'
);
SET @ddl := IF(@idx_exists = 0,
    'ALTER TABLE `user_operation_log` ADD KEY `idx_risk_level` (`risk_level`)',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_operation_log' AND INDEX_NAME = 'idx_resource_type_id'
);
SET @ddl := IF(@idx_exists = 0,
    'ALTER TABLE `user_operation_log` ADD KEY `idx_resource_type_id` (`resource_type`, `resource_id`)',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_operation_log' AND INDEX_NAME = 'idx_trace_id'
);
SET @ddl := IF(@idx_exists = 0,
    'ALTER TABLE `user_operation_log` ADD KEY `idx_trace_id` (`trace_id`)',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 9) 旧 admin_audit_log 表标记 deprecated（暂不物理 DROP，保留历史数据过渡）
SET @tbl_exists := (
    SELECT COUNT(*) FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'admin_audit_log'
);
SET @ddl := IF(@tbl_exists > 0,
    'ALTER TABLE `admin_audit_log` COMMENT = ''[DEPRECATED 2026-12-03] 已下线独立写入，统一收口至 user_operation_log 并由数仓派生 dwd_admin_audit_log；保留历史数据过渡''',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
