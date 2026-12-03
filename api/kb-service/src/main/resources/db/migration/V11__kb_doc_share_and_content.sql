-- 文档分享范围与手工录入正文支持
ALTER TABLE kb_document
    ADD COLUMN share_type VARCHAR(32) NOT NULL DEFAULT 'SELF_DEPT' COMMENT '分享类型: SELF_DEPT=仅本单位, SELECTED_DEPTS=选择单位' AFTER dept_id,
    ADD COLUMN acl_dept_ids VARCHAR(1024) NULL COMMENT '分享可见组织ID列表(逗号分隔，需为所属知识空间acl_dept_ids子集)' AFTER share_type,
    ADD COLUMN content_text MEDIUMTEXT NULL COMMENT '手工录入正文内容（非附件上传时保存，供自动切片与详情查看）' AFTER file_hash;
