-- =====================================================================
-- V15__kb_knowledge_gap_and_synonym.sql
-- P2 知识缺口记录、企业同义词/黑话映射与外文中文摘要索引
-- =====================================================================

CREATE TABLE IF NOT EXISTS `kb_knowledge_gap` (
  `id` BIGINT NOT NULL COMMENT '主键(雪花)',
  `tenant_id` BIGINT NOT NULL COMMENT '租户ID',
  `kb_id` BIGINT NULL COMMENT '知识空间ID',
  `query_text` VARCHAR(1024) NOT NULL COMMENT '用户原始问句',
  `rewritten_query` VARCHAR(1024) NULL COMMENT '改写后问句',
  `top_score` DECIMAL(6,4) NOT NULL DEFAULT 0.0000 COMMENT '最高Rerank分数',
  `threshold` DECIMAL(6,4) NOT NULL DEFAULT 0.3500 COMMENT '拒答阈值',
  `hit_count` INT NOT NULL DEFAULT 1 COMMENT '累计提问次数',
  `resolved` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否已补充知识: 0=未解决 1=已解决',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  INDEX `idx_kb_gap_scope` (`tenant_id`, `kb_id`, `resolved`, `updated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='RAG知识缺口记录表';

CREATE TABLE IF NOT EXISTS `kb_synonym` (
  `id` BIGINT NOT NULL COMMENT '主键(雪花)',
  `tenant_id` BIGINT NOT NULL COMMENT '租户ID',
  `kb_id` BIGINT NULL COMMENT '可选绑定空间ID(NULL=租户全局)',
  `term` VARCHAR(128) NOT NULL COMMENT '标准词/黑话词条',
  `synonyms` VARCHAR(1024) NOT NULL COMMENT '同义词/简称列表(逗号分隔)',
  `deleted` BIGINT NOT NULL DEFAULT 0,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  INDEX `idx_kb_synonym_scope` (`tenant_id`, `kb_id`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='企业同义词与黑话映射表';

ALTER TABLE `kb_document`
  ADD COLUMN `summary_zh` TEXT NULL COMMENT '外文核心文档中文摘要索引' AFTER `content_density`;
