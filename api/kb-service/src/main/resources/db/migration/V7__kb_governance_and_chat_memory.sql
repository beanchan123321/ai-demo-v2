-- Phase 3/Governance: Document deduplication/retry, multi-turn chat memory, trace_id & feedback loop

ALTER TABLE kb_document
    ADD COLUMN file_hash VARCHAR(64) NULL COMMENT '文件 SHA-256 哈希' AFTER file_type,
    ADD COLUMN retry_count INT NOT NULL DEFAULT 0 COMMENT '四库同步失败补偿重试次数' AFTER sync_status,
    ADD COLUMN error_msg VARCHAR(1000) NULL COMMENT '同步异常信息' AFTER retry_count;

CREATE INDEX idx_kb_doc_hash ON kb_document (tenant_id, kb_id, file_hash, deleted);

CREATE TABLE kb_chat_session (
    id          BIGINT       NOT NULL PRIMARY KEY,
    tenant_id   BIGINT       NOT NULL,
    kb_id       BIGINT       NULL,
    user_id     BIGINT       NOT NULL,
    title       VARCHAR(200) NOT NULL DEFAULT '新对话',
    deleted     BIGINT       NOT NULL DEFAULT 0,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_chat_session_tenant_user (tenant_id, user_id, deleted, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识库多轮对话会话';

CREATE TABLE kb_chat_message (
    id             BIGINT      NOT NULL PRIMARY KEY,
    tenant_id      BIGINT      NOT NULL,
    session_id     BIGINT      NOT NULL,
    role           VARCHAR(16) NOT NULL COMMENT 'USER / ASSISTANT',
    content        MEDIUMTEXT  NOT NULL,
    citations_json MEDIUMTEXT  NULL,
    trace_id       VARCHAR(64) NULL,
    feedback       VARCHAR(16) NOT NULL DEFAULT 'NONE' COMMENT 'NONE / LIKE / DISLIKE',
    feedback_note  VARCHAR(500) NULL,
    converted_wiki_id BIGINT   NULL,
    created_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_chat_msg_session (tenant_id, session_id, id),
    INDEX idx_chat_msg_feedback (tenant_id, feedback, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识库多轮对话消息与反馈';
