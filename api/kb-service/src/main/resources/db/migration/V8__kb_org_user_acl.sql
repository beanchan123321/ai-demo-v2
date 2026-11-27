-- 知识库空间组织/人员可见性与文档所属组织数据隔离

ALTER TABLE kb_base
    ADD COLUMN acl_dept_ids VARCHAR(1024) NULL COMMENT '可见组织ID列表(逗号分隔)' AFTER acl_roles,
    ADD COLUMN acl_user_ids VARCHAR(1024) NULL COMMENT '可见用户ID列表(逗号分隔)' AFTER acl_dept_ids;

ALTER TABLE kb_document
    ADD COLUMN dept_id BIGINT NULL COMMENT '所属组织(部门)ID' AFTER category_id;

CREATE INDEX idx_kb_doc_dept ON kb_document (tenant_id, dept_id, deleted);
