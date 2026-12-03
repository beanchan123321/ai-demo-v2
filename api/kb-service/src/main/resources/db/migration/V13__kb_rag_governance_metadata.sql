-- =====================================================================
-- V13__kb_rag_governance_metadata.sql
-- P0 统一结构化元数据底座：
-- 1. kb_document / kb_chunk 补齐标签、业务实体、生效日期、文档状态、权限快照、权威度与向量版本字段
-- 2. kb_base 增加 security_level 支持高密级/强隔离空间语义缓存强制关闭
-- =====================================================================

ALTER TABLE `kb_document`
  ADD COLUMN `tags` VARCHAR(512) NULL COMMENT '文档标签(逗号分隔)' AFTER `title`,
  ADD COLUMN `biz_entity` VARCHAR(128) NULL COMMENT '业务实体/岗位标识(用于前置硬过滤与版本替换)' AFTER `tags`,
  ADD COLUMN `effective_date` DATETIME(3) NULL COMMENT '生效日期' AFTER `doc_version`,
  ADD COLUMN `doc_status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '文档检索状态: ACTIVE/DEPRECATED' AFTER `lifecycle_status`,
  ADD COLUMN `org_scope` VARCHAR(512) NULL COMMENT '组织可见范围快照(逗号分隔deptId或SELF_DEPT)' AFTER `doc_status`,
  ADD COLUMN `visible_roles` VARCHAR(512) NULL COMMENT '可见角色快照(逗号分隔)' AFTER `org_scope`,
  ADD COLUMN `authority_score` DECIMAL(4,2) NOT NULL DEFAULT 1.00 COMMENT '权威度权重(0.00~10.00)' AFTER `visible_roles`,
  ADD COLUMN `embedding_model_version` VARCHAR(64) NOT NULL DEFAULT 'v1' COMMENT 'Embedding模型版本' AFTER `authority_score`;

CREATE INDEX `idx_kb_doc_entity_status` ON `kb_document` (`tenant_id`, `kb_id`, `biz_entity`, `doc_status`, `deleted`);

ALTER TABLE `kb_chunk`
  ADD COLUMN `tags` VARCHAR(512) NULL COMMENT '标签快照' AFTER `page_no`,
  ADD COLUMN `biz_entity` VARCHAR(128) NULL COMMENT '业务实体/岗位标识快照' AFTER `tags`,
  ADD COLUMN `doc_version` INT NOT NULL DEFAULT 1 COMMENT '所属文档版本号' AFTER `biz_entity`,
  ADD COLUMN `doc_status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '切片检索状态: ACTIVE/DEPRECATED' AFTER `doc_version`,
  ADD COLUMN `org_scope` VARCHAR(512) NULL COMMENT '组织可见范围快照' AFTER `doc_status`,
  ADD COLUMN `visible_roles` VARCHAR(512) NULL COMMENT '可见角色快照' AFTER `org_scope`,
  ADD COLUMN `authority_score` DECIMAL(4,2) NOT NULL DEFAULT 1.00 COMMENT '权威度权重' AFTER `visible_roles`,
  ADD COLUMN `embedding_model_version` VARCHAR(64) NOT NULL DEFAULT 'v1' COMMENT 'Embedding模型版本' AFTER `authority_score`;

ALTER TABLE `kb_base`
  ADD COLUMN `security_level` VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT '密级/隔离级别: NORMAL/HIGH/STRICT' AFTER `acl_user_ids`;
