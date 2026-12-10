-- ADV-271 / ADV-272: CDC 同步任务字段级同步与脱敏策略 & 数据集字段敏感脱敏元数据透传
ALTER TABLE `dw_sync_task`
    ADD COLUMN `column_policies` longtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '字段级同步与脱敏策略(JSON数组)' AFTER `exclude_columns`,
    ADD COLUMN `schema_change_policy` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'WHITELIST' COMMENT '源表新增列策略: WHITELIST=忽略新增列, BLACKLIST=自动同步新增列' AFTER `column_policies`;

ALTER TABLE `dw_dataset_field_meta`
    ADD COLUMN `sensitive_level` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '敏感级别: NONE/PII/CREDENTIAL' AFTER `is_sensitive`,
    ADD COLUMN `is_masked` tinyint(1) NOT NULL DEFAULT 0 COMMENT '同步时是否已脱敏: 0=原值, 1=已脱敏' AFTER `sensitive_level`,
    ADD COLUMN `mask_rule` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '脱敏规则: PHONE_MASK/EMAIL_MASK/ID_CARD_MASK/NAME_MASK/HASH_SHA256' AFTER `is_masked`;
