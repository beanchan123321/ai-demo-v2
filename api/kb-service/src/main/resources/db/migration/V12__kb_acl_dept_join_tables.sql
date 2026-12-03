-- 知识空间与文档的组织权限中间表（支持数千级组织规模，替代逗号拼接字符串列）
CREATE TABLE IF NOT EXISTS kb_base_acl_dept (
    id BIGINT NOT NULL COMMENT '主键(雪花ID)',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    kb_id BIGINT NOT NULL COMMENT '知识空间ID',
    dept_id BIGINT NOT NULL COMMENT '可见组织ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_kb_dept (tenant_id, kb_id, dept_id),
    KEY idx_kb_acl_dept (tenant_id, dept_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='知识空间可见组织关联表';

CREATE TABLE IF NOT EXISTS kb_document_acl_dept (
    id BIGINT NOT NULL COMMENT '主键(雪花ID)',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    doc_id BIGINT NOT NULL COMMENT '文档ID',
    dept_id BIGINT NOT NULL COMMENT '分享可见组织ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_doc_dept (tenant_id, doc_id, dept_id),
    KEY idx_doc_acl_dept (tenant_id, dept_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='知识文档分享组织关联表';

-- 迁移存量 kb_base.acl_dept_ids 到中间表
INSERT IGNORE INTO kb_base_acl_dept (id, tenant_id, kb_id, dept_id)
SELECT ((b.id ^ jt.dept_id) & 9223372036854775807), b.tenant_id, b.id, jt.dept_id
FROM kb_base b
JOIN JSON_TABLE(
    CONCAT('[', TRIM(BOTH ',' FROM REPLACE(b.acl_dept_ids, ' ', '')), ']'),
    '$[*]' COLUMNS (dept_id BIGINT PATH '$')
) jt
WHERE b.deleted = 0
  AND b.acl_dept_ids IS NOT NULL
  AND TRIM(b.acl_dept_ids) <> ''
  AND jt.dept_id IS NOT NULL
  AND jt.dept_id > 0;

-- 迁移存量 kb_document.acl_dept_ids 到中间表
INSERT IGNORE INTO kb_document_acl_dept (id, tenant_id, doc_id, dept_id)
SELECT ((d.id ^ jt.dept_id) & 9223372036854775807), d.tenant_id, d.id, jt.dept_id
FROM kb_document d
JOIN JSON_TABLE(
    CONCAT('[', TRIM(BOTH ',' FROM REPLACE(d.acl_dept_ids, ' ', '')), ']'),
    '$[*]' COLUMNS (dept_id BIGINT PATH '$')
) jt
WHERE d.deleted = 0
  AND d.acl_dept_ids IS NOT NULL
  AND TRIM(d.acl_dept_ids) <> ''
  AND jt.dept_id IS NOT NULL
  AND jt.dept_id > 0;
