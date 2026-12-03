-- ADV: dw_sync_task 新增排除同步列配置（逗号分隔），用于过滤密码/TOTP 等敏感凭据列
ALTER TABLE `dw_sync_task`
    ADD COLUMN `exclude_columns` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '排除同步列名(逗号分隔)' AFTER `last_watermark`;
