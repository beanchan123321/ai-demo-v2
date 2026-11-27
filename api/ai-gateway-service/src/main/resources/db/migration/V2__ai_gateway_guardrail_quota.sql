-- 租户 QPS 与每日 Token 配额 + ai_usage_log 链路 TraceId
CREATE TABLE IF NOT EXISTS ai_tenant_quota (
    id                BIGINT      NOT NULL COMMENT '主键(雪花)',
    tenant_id         BIGINT      NOT NULL,
    qps_limit         INT         NOT NULL DEFAULT 20 COMMENT '每秒请求上限',
    daily_token_limit BIGINT      NOT NULL DEFAULT 1000000 COMMENT '每日Token上限',
    is_enabled        TINYINT     NOT NULL DEFAULT 1 COMMENT '1=启用 0=停用',
    created_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_quota_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI网关租户QPS与日Token配额';

ALTER TABLE ai_usage_log
    ADD COLUMN trace_id VARCHAR(64) NULL COMMENT '调用链路TraceId' AFTER tenant_id,
    ADD KEY idx_ai_usage_trace (trace_id);
