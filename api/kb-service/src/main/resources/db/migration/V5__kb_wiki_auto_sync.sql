-- Phase 1 补充：LLM Wiki 自动生成与增量更新
ALTER TABLE kb_base
    ADD COLUMN auto_publish_wiki TINYINT(1) NOT NULL DEFAULT 0 COMMENT 'Wiki 自动发布开关(1=直接发布 0=待审批)' AFTER acl_roles;

CREATE TABLE IF NOT EXISTS kb_wiki_page (
    id              BIGINT       NOT NULL COMMENT '主键(雪花)',
    tenant_id       BIGINT       NOT NULL COMMENT '租户ID',
    kb_id           BIGINT       NOT NULL COMMENT '所属知识库ID',
    title           VARCHAR(256) NOT NULL COMMENT '词条标准标题',
    aliases         TEXT         NULL COMMENT '别名列表(JSON数组)',
    summary         MEDIUMTEXT   NOT NULL COMMENT '结构化Markdown百科正文',
    source_doc_ids  TEXT         NOT NULL COMMENT '关联源文档ID列表(JSON数组)',
    entity_ids      TEXT         NULL COMMENT '关联核心实体ID/名称列表(JSON数组)',
    approval_status VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
    version         INT          NOT NULL DEFAULT 1 COMMENT '乐观锁版本号',
    last_change_log TEXT         NULL COMMENT '大模型本次增量更新摘要与冲突说明',
    need_review     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '关联源文档删除/回退时置为1',
    created_by      BIGINT       NOT NULL DEFAULT 0,
    updated_by      BIGINT       NOT NULL DEFAULT 0,
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    deleted         BIGINT       NOT NULL DEFAULT 0 COMMENT '0=正常，软删置为行id',
    PRIMARY KEY (id),
    KEY idx_wiki_tenant_kb (tenant_id, kb_id, deleted),
    KEY idx_wiki_status (tenant_id, approval_status, need_review, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='LLM自动生成百科词条';
