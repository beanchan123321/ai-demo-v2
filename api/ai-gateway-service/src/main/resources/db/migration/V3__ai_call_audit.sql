-- =====================================================================
-- V3__ai_call_audit.sql
-- AI 调用审计与成本统计表（严禁落盘原始明文 Prompt 与响应正文）
-- =====================================================================
CREATE TABLE IF NOT EXISTS `ai_call_audit` (
  `id` BIGINT NOT NULL COMMENT '主键(雪花)',
  `trace_id` VARCHAR(64) NULL COMMENT '调用链路 TraceId',
  `tenant_id` BIGINT NOT NULL COMMENT '租户ID',
  `user_id` BIGINT NULL COMMENT '调用用户ID',
  `model_alias` VARCHAR(64) NOT NULL COMMENT '逻辑模型别名',
  `call_type` VARCHAR(16) NOT NULL DEFAULT 'CHAT' COMMENT '调用类型: CHAT/EMBEDDING/RERANK',
  `prompt_tokens` INT NOT NULL DEFAULT 0 COMMENT '输入 Token 数',
  `completion_tokens` INT NOT NULL DEFAULT 0 COMMENT '输出 Token 数',
  `total_tokens` INT NOT NULL DEFAULT 0 COMMENT '总 Token 数',
  `estimated_cost` DECIMAL(12,6) NOT NULL DEFAULT 0.000000 COMMENT '估算费用(元)',
  `latency_ms` BIGINT NOT NULL DEFAULT 0 COMMENT '调用耗时(毫秒)',
  `status` VARCHAR(16) NOT NULL DEFAULT 'SUCCESS' COMMENT '状态: SUCCESS/ERROR/BLOCKED',
  `guardrail_action` VARCHAR(16) NOT NULL DEFAULT 'NONE' COMMENT '护栏动作: NONE/MASK/PLACEHOLDER/BLOCK',
  `error_code` VARCHAR(64) NULL COMMENT '脱敏错误码',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '调用时间',
  PRIMARY KEY (`id`),
  INDEX `idx_ai_call_audit_tenant_created` (`tenant_id`, `created_at`),
  INDEX `idx_ai_call_audit_trace` (`trace_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI调用审计与成本统计(无明文正文)';
