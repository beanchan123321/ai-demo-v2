-- =====================================================================
-- V16__kb_rag_trace_and_eval_25.sql
-- P3 全链路 RAG Trace 可观测性与 25 类标准回归评测闭环
-- =====================================================================

CREATE TABLE IF NOT EXISTS `kb_rag_trace` (
  `id` BIGINT NOT NULL COMMENT '主键(雪花)',
  `tenant_id` BIGINT NOT NULL COMMENT '租户ID',
  `trace_id` VARCHAR(64) NOT NULL COMMENT '全链路Trace ID',
  `session_id` BIGINT NULL COMMENT '会话ID',
  `kb_id` BIGINT NULL COMMENT '知识空间ID',
  `user_id` BIGINT NULL COMMENT '用户ID',
  `raw_query` VARCHAR(1024) NOT NULL COMMENT '原始问句',
  `rewritten_query` VARCHAR(1024) NULL COMMENT '改写后问句',
  `pre_filter_json` TEXT NULL COMMENT '前置硬过滤条件',
  `recall_detail_json` MEDIUMTEXT NULL COMMENT '多路召回Top-K及分数',
  `rerank_detail_json` MEDIUMTEXT NULL COMMENT 'Rerank后列表与阈值判定',
  `prompt_summary` TEXT NULL COMMENT '最终Prompt摘要',
  `route_target` VARCHAR(32) NOT NULL DEFAULT 'KB' COMMENT '路由目标',
  `path_mode` VARCHAR(32) NOT NULL DEFAULT 'AGENTIC_PARALLEL' COMMENT '快慢路径模式',
  `latency_ms` BIGINT NOT NULL DEFAULT 0 COMMENT '检索耗时(毫秒)',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_kb_rag_trace_id` (`tenant_id`, `trace_id`),
  INDEX `idx_kb_rag_trace_kb` (`tenant_id`, `kb_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='RAG全链路可观测Trace表';

ALTER TABLE `kb_eval_case`
  ADD COLUMN `scenario_code` VARCHAR(64) NULL COMMENT '25类回归场景编码' AFTER `kb_id`,
  ADD COLUMN `source_trace_id` VARCHAR(64) NULL COMMENT '来源Trace ID(点踩沉淀)' AFTER `scenario_code`;
