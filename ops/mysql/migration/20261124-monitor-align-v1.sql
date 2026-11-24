-- 2026-11-24 监控库对齐 V1（monitor-service 移植配套）
-- 适用：已用旧版 05-monitor.sql 初始化过的库（monitor_rule 缺 rule_code/system_preset，
--       渠道枚举缺 SYSTEM_MESSAGE）。全新安装直接用 ops/mysql/init/05-monitor.sql，无需执行本脚本。
-- 来源：V1 mysql/migration/zz-20261027-sys-message-and-dlq-preset-rule.sql（只读参考），改为 sys_user 单库。
-- 幂等：ADD COLUMN 重复执行会报 Duplicate column，属预期；先执行 SHOW COLUMNS 判断更稳妥。

SET NAMES utf8mb4;
USE sys_user;

ALTER TABLE monitor_rule
  ADD COLUMN rule_code VARCHAR(64) NULL COMMENT '系统预置规则编码（如 DLQ_DEAD_LETTER），用户自建为 NULL' AFTER name,
  ADD COLUMN system_preset TINYINT NOT NULL DEFAULT 0 COMMENT '1=系统预置规则：禁删可改' AFTER rule_code,
  ADD UNIQUE KEY uk_rule_code (rule_code);

ALTER TABLE monitor_alert_channel
  MODIFY COLUMN type ENUM('EMAIL','SMS','DINGTALK','WECHAT','SYSTEM_MESSAGE') NOT NULL COMMENT '渠道类型';

ALTER TABLE monitor_notification_history
  MODIFY COLUMN channel_type ENUM('EMAIL','SMS','DINGTALK','WECHAT','SYSTEM_MESSAGE') COMMENT '通知渠道类型';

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
