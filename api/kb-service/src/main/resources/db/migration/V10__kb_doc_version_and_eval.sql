-- =====================================================================
-- V10__kb_doc_version_and_eval.sql
-- 1. kb_document 增加文档版本替换与生命周期治理字段
-- 2. 新增 RAG 黄金评测集表 kb_eval_case 与运行历史表 kb_eval_run
-- =====================================================================
ALTER TABLE `kb_document`
  ADD COLUMN `doc_version` INT NOT NULL DEFAULT 1 COMMENT '文档版本号(从1递增)' AFTER `error_msg`,
  ADD COLUMN `superseded_by` BIGINT NULL COMMENT '替代本版本的新版文档ID' AFTER `doc_version`,
  ADD COLUMN `effective_until` DATETIME(3) NULL COMMENT '可选有效期截止时间' AFTER `superseded_by`,
  ADD COLUMN `lifecycle_status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '生命周期状态: ACTIVE/ARCHIVED/EXPIRED' AFTER `effective_until`;

CREATE INDEX `idx_kb_doc_lifecycle` ON `kb_document` (`tenant_id`, `kb_id`, `lifecycle_status`, `deleted`);

CREATE TABLE IF NOT EXISTS `kb_eval_case` (
  `id` BIGINT NOT NULL COMMENT '主键(雪花)',
  `tenant_id` BIGINT NOT NULL COMMENT '租户ID',
  `kb_id` BIGINT NOT NULL COMMENT '知识库空间ID',
  `question` VARCHAR(1024) NOT NULL COMMENT '评测问题',
  `expected_doc_ids` TEXT NULL COMMENT '期望命中文档ID列表(JSON数组)',
  `expected_keywords` TEXT NULL COMMENT '期望命中关键词列表(JSON数组)',
  `enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用: 1=启用 0=停用',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  INDEX `idx_kb_eval_case_scope` (`tenant_id`, `kb_id`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='RAG黄金评测用例表';

CREATE TABLE IF NOT EXISTS `kb_eval_run` (
  `id` BIGINT NOT NULL COMMENT '主键(雪花)',
  `tenant_id` BIGINT NOT NULL COMMENT '租户ID',
  `kb_id` BIGINT NOT NULL COMMENT '知识库空间ID',
  `config_snapshot_json` TEXT NULL COMMENT '当次评测空间RAG参数快照(JSON)',
  `total_cases` INT NOT NULL DEFAULT 0 COMMENT '总用例数',
  `hit_rate_at_5` DECIMAL(6,4) NOT NULL DEFAULT 0.0000 COMMENT 'Hit Rate@5 (0~1)',
  `keyword_hit_rate` DECIMAL(6,4) NOT NULL DEFAULT 0.0000 COMMENT '关键词命中率 (0~1)',
  `avg_latency_ms` BIGINT NOT NULL DEFAULT 0 COMMENT '平均检索耗时(毫秒)',
  `detail_json` MEDIUMTEXT NULL COMMENT '逐条评测详情(JSON)',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '执行时间',
  PRIMARY KEY (`id`),
  INDEX `idx_kb_eval_run_scope` (`tenant_id`, `kb_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='RAG黄金评测运行记录表';
