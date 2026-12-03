-- =====================================================================
-- V14__kb_simhash_and_density.sql
-- P1 近似文档去重与内容密度分级：
-- kb_document 增加 simhash（64位指纹）与 content_density（HIGH/NORMAL/LOW）
-- =====================================================================

ALTER TABLE `kb_document`
  ADD COLUMN `simhash` BIGINT NULL COMMENT '正文64位SimHash指纹(用于近似去重)' AFTER `file_hash`,
  ADD COLUMN `content_density` VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT '信息密度级别: HIGH/NORMAL/LOW' AFTER `embedding_model_version`;

CREATE INDEX `idx_kb_doc_simhash` ON `kb_document` (`tenant_id`, `kb_id`, `simhash`, `deleted`);
