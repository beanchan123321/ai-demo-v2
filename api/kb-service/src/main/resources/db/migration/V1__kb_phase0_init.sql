-- kb-service Phase 0 基础表（8 张）
-- 约定：deleted 为逻辑删除标记，0=正常，删除时置为行 id（使含 deleted 的唯一键在删后可重建同名记录）；不使用外键，由 Service 校验。

CREATE TABLE IF NOT EXISTS kb_base (
  id          BIGINT       NOT NULL COMMENT '主键(雪花)',
  tenant_id   BIGINT       NOT NULL COMMENT '租户',
  name        VARCHAR(128) NOT NULL COMMENT '知识库名称',
  description VARCHAR(512) NULL COMMENT '描述',
  acl_roles   VARCHAR(512) NULL COMMENT '可访问角色，逗号分隔，空=租户内公开',
  deleted     BIGINT       NOT NULL DEFAULT 0 COMMENT '0=正常，否则=行id',
  created_by  BIGINT       NULL,
  updated_by  BIGINT       NULL,
  created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_kb_base_name (tenant_id, name, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='知识库空间';

CREATE TABLE IF NOT EXISTS kb_category (
  id          BIGINT       NOT NULL,
  tenant_id   BIGINT       NOT NULL,
  kb_id       BIGINT       NOT NULL COMMENT '所属知识库',
  parent_id   BIGINT       NOT NULL DEFAULT 0 COMMENT '父分类，0=根',
  ancestors   VARCHAR(512) NOT NULL DEFAULT '0' COMMENT '祖级路径，如 0,12,35（不含自身）',
  name        VARCHAR(128) NOT NULL,
  sort_order  INT          NOT NULL DEFAULT 0,
  deleted     BIGINT       NOT NULL DEFAULT 0,
  created_by  BIGINT       NULL,
  updated_by  BIGINT       NULL,
  created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_kb_category_name (tenant_id, kb_id, parent_id, name, deleted),
  KEY idx_kb_category_kb (tenant_id, kb_id, parent_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='文档分类(树)';

CREATE TABLE IF NOT EXISTS kb_document (
  id              BIGINT        NOT NULL,
  tenant_id       BIGINT        NOT NULL,
  kb_id           BIGINT        NOT NULL,
  category_id     BIGINT        NULL,
  title           VARCHAR(256)  NOT NULL,
  file_url        VARCHAR(1024) NULL,
  file_type       VARCHAR(32)   NULL,
  approval_status VARCHAR(16)   NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PENDING/APPROVED/REJECTED',
  sync_status     VARCHAR(16)   NOT NULL DEFAULT 'NONE' COMMENT 'NONE/PENDING/SYNCED/FAILED，Phase 0 未使用',
  deleted         BIGINT        NOT NULL DEFAULT 0,
  created_by      BIGINT        NULL,
  updated_by      BIGINT        NULL,
  created_at      DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at      DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_kb_document_cat (tenant_id, kb_id, category_id),
  KEY idx_kb_document_status (tenant_id, approval_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='文档主表';

CREATE TABLE IF NOT EXISTS kb_chunk (
  id          BIGINT      NOT NULL COMMENT '即 chunk_id，全局唯一(雪花)',
  tenant_id   BIGINT      NOT NULL,
  doc_id      BIGINT      NOT NULL,
  content     MEDIUMTEXT  NOT NULL,
  page_no     INT         NULL,
  sync_status VARCHAR(16) NOT NULL DEFAULT 'NONE',
  deleted     BIGINT      NOT NULL DEFAULT 0,
  created_by  BIGINT      NULL,
  updated_by  BIGINT      NULL,
  created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_kb_chunk_doc (tenant_id, doc_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='文档切片';

CREATE TABLE IF NOT EXISTS ont_class (
  id              BIGINT       NOT NULL,
  tenant_id       BIGINT       NOT NULL,
  parent_id       BIGINT       NOT NULL DEFAULT 0,
  code            VARCHAR(64)  NOT NULL,
  name            VARCHAR(128) NOT NULL,
  version         INT          NOT NULL DEFAULT 1,
  approval_status VARCHAR(16)  NOT NULL DEFAULT 'DRAFT',
  deleted         BIGINT       NOT NULL DEFAULT 0,
  created_by      BIGINT       NULL,
  updated_by      BIGINT       NULL,
  created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_ont_class_code (tenant_id, code, deleted),
  KEY idx_ont_class_parent (tenant_id, parent_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='本体概念类';

CREATE TABLE IF NOT EXISTS ont_property (
  id          BIGINT       NOT NULL,
  tenant_id   BIGINT       NOT NULL,
  class_id    BIGINT       NOT NULL,
  code        VARCHAR(64)  NOT NULL,
  name        VARCHAR(128) NOT NULL,
  data_type   VARCHAR(32)  NOT NULL COMMENT 'STRING/INT/DECIMAL/BOOLEAN/DATE/DATETIME/ENUM',
  is_required TINYINT      NOT NULL DEFAULT 0,
  deleted     BIGINT       NOT NULL DEFAULT 0,
  created_by  BIGINT       NULL,
  updated_by  BIGINT       NULL,
  created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_ont_property_code (tenant_id, class_id, code, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='本体属性';

CREATE TABLE IF NOT EXISTS ont_relation (
  id              BIGINT       NOT NULL,
  tenant_id       BIGINT       NOT NULL,
  source_class_id BIGINT       NOT NULL,
  target_class_id BIGINT       NOT NULL,
  code            VARCHAR(64)  NOT NULL,
  name            VARCHAR(128) NOT NULL,
  deleted         BIGINT       NOT NULL DEFAULT 0,
  created_by      BIGINT       NULL,
  updated_by      BIGINT       NULL,
  created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_ont_relation (tenant_id, source_class_id, target_class_id, code, deleted),
  KEY idx_ont_relation_target (tenant_id, target_class_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='本体关系';

CREATE TABLE IF NOT EXISTS kb_approval_record (
  id          BIGINT       NOT NULL,
  tenant_id   BIGINT       NOT NULL,
  biz_type    VARCHAR(16)  NOT NULL COMMENT 'DOC/ONTOLOGY',
  biz_id      BIGINT       NOT NULL,
  action      VARCHAR(16)  NOT NULL COMMENT 'SUBMIT/APPROVE/REJECT',
  from_status VARCHAR(16)  NOT NULL,
  to_status   VARCHAR(16)  NOT NULL,
  operator_id BIGINT       NOT NULL,
  comment     VARCHAR(512) NULL,
  deleted     BIGINT       NOT NULL DEFAULT 0,
  created_by  BIGINT       NULL,
  updated_by  BIGINT       NULL,
  created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_kb_approval_biz (tenant_id, biz_type, biz_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='通用审批记录(只追加)';
