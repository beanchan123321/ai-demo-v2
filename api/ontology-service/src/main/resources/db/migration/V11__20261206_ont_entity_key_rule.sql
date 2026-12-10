-- =====================================================================
-- V11__20261206_ont_entity_key_rule.sql
-- KnowledgeEntityBinding：声明某本体类在知识库侧如何抽取/解析实体主键（商品=METADATA，人=ALIAS_RESOLVE）
-- =====================================================================
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `ont_entity_key_rule` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `class_id` bigint NOT NULL COMMENT '本体类ID',
  `id_strategy` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'METADATA/ALIAS_RESOLVE/LLM_EXTRACT',
  `metadata_field` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'METADATA 策略的文档元数据字段名',
  `sensitivity` varchar(8) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'LOW' COMMENT 'LOW/MEDIUM/HIGH；HIGH 时 KB 不落真实ID',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否启用',
  `deleted` bigint NOT NULL DEFAULT '0' COMMENT '逻辑删除: 0=正常',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ont_entity_key_rule` (`tenant_id`,`class_id`,`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='实体主键抽取规则(KnowledgeEntityBinding)';
