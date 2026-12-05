-- =====================================================================
-- V8__20261205_mask_log_ip.sql
-- B6-5（G13）：日志类对象默认脱敏 IP
--
-- 机制说明：
--   IP 是通用脱敏规则编码（与 PHONE / EMAIL / ID_CARD 同级），
--   ontology-service 只在绑定配置包含该编码时执行 IP 掩码，
--   Java 侧不感知任何业务类编码，后续新增日志类只需补数据配置。
--
-- 本迁移只做数据配置：给访问审计、异常日志、操作日志三类绑定追加 IP 规则，
-- 幂等执行（已包含 IP 时不重复追加），不修改表结构。
-- =====================================================================
SET NAMES utf8mb4;

UPDATE `ont_data_binding` b
JOIN `ont_class` c
  ON c.`id` = b.`class_id`
 AND c.`tenant_id` = b.`tenant_id`
 AND c.`deleted` = 0
SET b.`mask_rule_codes_json` = JSON_ARRAY_APPEND(
        CASE
            WHEN b.`mask_rule_codes_json` IS NULL
                 OR b.`mask_rule_codes_json` = ''
                 OR JSON_VALID(b.`mask_rule_codes_json`) = 0
                 OR JSON_TYPE(b.`mask_rule_codes_json`) <> 'ARRAY'
                THEN JSON_ARRAY()
            ELSE b.`mask_rule_codes_json`
        END,
        '$', 'IP')
WHERE b.`tenant_id` = 1
  AND c.`code` IN ('AccessAuditLog', 'ExceptionLog', 'OperationLog')
  AND (CASE
           WHEN b.`mask_rule_codes_json` IS NULL
                OR b.`mask_rule_codes_json` = ''
                OR JSON_VALID(b.`mask_rule_codes_json`) = 0
                OR JSON_TYPE(b.`mask_rule_codes_json`) <> 'ARRAY'
               THEN 1
           WHEN JSON_CONTAINS(b.`mask_rule_codes_json`, '"IP"') = 1
                OR JSON_CONTAINS(b.`mask_rule_codes_json`, '"ip"') = 1
               THEN 0
           ELSE 1
       END) = 1;
