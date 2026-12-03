-- =====================================================================
-- V2__20261202_ont_action_disambiguation_metadata.sql
-- 为 ont_action 补充意图消歧与高危二次确认元数据字段，并初始化高危/易混动作
-- =====================================================================
SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS `sp_ont_add_col_if_missing`;
DELIMITER //
CREATE PROCEDURE `sp_ont_add_col_if_missing`(
  IN p_table VARCHAR(64),
  IN p_col VARCHAR(64),
  IN p_def VARCHAR(512)
)
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = p_table AND COLUMN_NAME = p_col
  ) THEN
    SET @sql = CONCAT('ALTER TABLE `', p_table, '` ADD COLUMN `', p_col, '` ', p_def);
    PREPARE stmt FROM @sql;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;
  END IF;
END//
DELIMITER ;

CALL `sp_ont_add_col_if_missing`('ont_action', 'risk_level', 'varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT ''LOW'' COMMENT ''风险等级: LOW/MEDIUM/HIGH''');
CALL `sp_ont_add_col_if_missing`('ont_action', 'requires_confirmation', 'tinyint(1) NOT NULL DEFAULT 0 COMMENT ''是否需要执行前二次确认: 1=需要 0=不需要''');
CALL `sp_ont_add_col_if_missing`('ont_action', 'confusable_with', 'varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT ''易混淆动作action_code列表(JSON数组)''');
CALL `sp_ont_add_col_if_missing`('ont_action', 'required_slots', 'varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT ''必填参数槽位名列表(JSON数组)''');

DROP PROCEDURE IF EXISTS `sp_ont_add_col_if_missing`;

-- 1. 现有高危/需要审批的写操作统一标记 risk_level='HIGH', requires_confirmation=1
UPDATE `ont_action`
SET `risk_level` = 'HIGH',
    `requires_confirmation` = 1
WHERE `require_approval` = 1
   OR (
       LOWER(`action_code`) NOT LIKE '%query%'
       AND LOWER(`action_code`) NOT LIKE '%list%'
       AND LOWER(`action_code`) NOT LIKE '%detail%'
       AND LOWER(`action_code`) NOT LIKE '%preview%'
       AND LOWER(`action_code`) NOT LIKE '%audit%'
       AND LOWER(`action_code`) NOT LIKE '%view%'
       AND LOWER(`action_code`) NOT LIKE '%get%'
       AND (
           LOWER(`action_code`) LIKE '%delete%'
           OR LOWER(`action_code`) LIKE '%disable%'
           OR LOWER(`action_code`) LIKE '%toggle%'
           OR LOWER(`action_code`) LIKE '%offboarding%'
           OR LOWER(`action_code`) LIKE '%update%'
           OR LOWER(`action_code`) LIKE '%create%'
           OR LOWER(`action_code`) LIKE '%assign%'
           OR LOWER(`action_code`) LIKE '%revoke%'
       )
   );

-- 2. 「停用账号」与「离职回收」互配 confusable_with 与必填槽位
UPDATE `ont_action`
SET `risk_level` = 'HIGH',
    `requires_confirmation` = 1,
    `confusable_with` = '["user_offboarding"]',
    `required_slots` = COALESCE(`required_slots`, '["userId","status"]')
WHERE `action_code` IN ('admin_user_toggle_status', 'user_toggle_status', 'disable_user')
   OR `target_code` = 'admin_user_toggle_status'
   OR `action_name` LIKE '%停用账号%';

UPDATE `ont_action`
SET `risk_level` = 'HIGH',
    `requires_confirmation` = 1,
    `confusable_with` = '["admin_user_toggle_status"]',
    `required_slots` = COALESCE(`required_slots`, '["userId"]')
WHERE `action_code` IN ('user_offboarding', 'admin_user_offboarding')
   OR `target_code` = 'admin-user-offboarding-sop'
   OR `action_name` LIKE '%离职回收%';
