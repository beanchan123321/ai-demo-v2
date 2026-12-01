-- =====================================================================
-- V4__backfill_ai_call_audit.sql
-- 将历史 ai_usage_log 元数据幂等回填至 ai_call_audit（严禁迁移任何 error_msg 明文）
-- =====================================================================
INSERT IGNORE INTO `ai_call_audit` (
    `id`, `trace_id`, `tenant_id`, `user_id`, `model_alias`, `call_type`,
    `prompt_tokens`, `completion_tokens`, `total_tokens`, `estimated_cost`,
    `latency_ms`, `status`, `guardrail_action`, `error_code`, `created_at`
)
SELECT
    u.`id`,
    u.`trace_id`,
    u.`tenant_id`,
    NULL,
    u.`logic_code`,
    CASE
        WHEN LOWER(CONCAT(COALESCE(u.`biz_scene`, ''), ' ', COALESCE(u.`logic_code`, ''))) LIKE '%embed%' THEN 'EMBEDDING'
        WHEN LOWER(CONCAT(COALESCE(u.`biz_scene`, ''), ' ', COALESCE(u.`logic_code`, ''))) LIKE '%rerank%' THEN 'RERANK'
        ELSE 'CHAT'
    END,
    COALESCE(u.`input_tokens`, 0),
    COALESCE(u.`output_tokens`, 0),
    COALESCE(u.`input_tokens`, 0) + COALESCE(u.`output_tokens`, 0),
    ROUND(
        CASE
            WHEN LOWER(COALESCE(u.`logic_code`, '')) LIKE '%embed%' THEN (COALESCE(u.`input_tokens`, 0) / 1000.0) * 0.0007
            WHEN LOWER(COALESCE(u.`logic_code`, '')) LIKE '%rerank%' THEN (COALESCE(u.`input_tokens`, 0) / 1000.0) * 0.0010
            WHEN LOWER(COALESCE(u.`logic_code`, '')) LIKE '%strong%' THEN (COALESCE(u.`input_tokens`, 0) / 1000.0) * 0.0200 + (COALESCE(u.`output_tokens`, 0) / 1000.0) * 0.0600
            ELSE (COALESCE(u.`input_tokens`, 0) / 1000.0) * 0.0020 + (COALESCE(u.`output_tokens`, 0) / 1000.0) * 0.0060
        END,
        6
    ),
    COALESCE(u.`latency_ms`, 0),
    CASE
        WHEN UPPER(COALESCE(u.`status`, 'SUCCESS')) = 'BLOCKED' THEN 'BLOCKED'
        WHEN UPPER(COALESCE(u.`status`, 'SUCCESS')) IN ('FAILED', 'ERROR') THEN 'ERROR'
        ELSE 'SUCCESS'
    END,
    CASE
        WHEN UPPER(COALESCE(u.`status`, 'SUCCESS')) = 'BLOCKED' THEN 'BLOCK'
        ELSE 'NONE'
    END,
    CASE
        WHEN UPPER(COALESCE(u.`status`, 'SUCCESS')) = 'SUCCESS' THEN NULL
        ELSE UPPER(COALESCE(u.`status`, 'ERROR'))
    END,
    u.`created_at`
FROM `ai_usage_log` u;
