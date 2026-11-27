-- ai-gateway-service 初始化表：动态模型配置 + 调用审计日志

CREATE TABLE IF NOT EXISTS ai_model_config (
  id                BIGINT       NOT NULL COMMENT '主键(雪花)',
  tenant_id         BIGINT       NOT NULL COMMENT '租户ID',
  logic_code        VARCHAR(64)  NOT NULL COMMENT '逻辑模型编码(chat-default/embed-default/extract-json)',
  model_type        VARCHAR(16)  NOT NULL COMMENT 'CHAT/EMBEDDING/RERANK',
  provider          VARCHAR(32)  NOT NULL COMMENT 'OPENAI_COMPATIBLE/OLLAMA',
  base_url          VARCHAR(512) NOT NULL COMMENT 'OpenAI 兼容基础地址',
  api_key_encrypted TEXT         NOT NULL COMMENT 'AES-256-GCM 密文(IV+Cipher Base64)',
  actual_model_name VARCHAR(128) NOT NULL COMMENT '实际模型名(deepseek-chat/text-embedding-v3)',
  timeout_ms        INT          NOT NULL DEFAULT 30000 COMMENT '超时毫秒',
  is_enabled        TINYINT      NOT NULL DEFAULT 1 COMMENT '1=启用 0=停用',
  is_deleted        BIGINT       NOT NULL DEFAULT 0 COMMENT '0=正常，软删置为行id',
  created_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_model_logic (tenant_id, logic_code, is_deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='动态AI模型配置';

CREATE TABLE IF NOT EXISTS ai_usage_log (
  id                BIGINT       NOT NULL COMMENT '主键(雪花)',
  tenant_id         BIGINT       NOT NULL,
  caller_service    VARCHAR(64)  NOT NULL COMMENT '调用方服务',
  biz_scene         VARCHAR(64)  NOT NULL COMMENT '业务场景',
  logic_code        VARCHAR(64)  NOT NULL,
  actual_model_name VARCHAR(128) NULL,
  input_tokens      INT          NOT NULL DEFAULT 0,
  output_tokens     INT          NOT NULL DEFAULT 0,
  latency_ms        BIGINT       NOT NULL DEFAULT 0,
  status            VARCHAR(16)  NOT NULL COMMENT 'SUCCESS/FAILED',
  error_msg         VARCHAR(512) NULL,
  created_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_ai_usage_tenant_time (tenant_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI调用审计日志';
