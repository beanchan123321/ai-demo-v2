-- =====================================================================
-- V17__kb_entity_recall.sql
-- ENTITY_RECALL_MODE：Wiki 词条实体类型 + chunk 级实体映射（不改动 Milvus/ES schema）
-- =====================================================================

ALTER TABLE kb_wiki_page
    ADD COLUMN entity_type VARCHAR(64) NULL COMMENT '实体类型(对应Ontology Class code)' AFTER entity_ids;

CREATE INDEX idx_kb_wiki_entity_type ON kb_wiki_page (tenant_id, kb_id, entity_type, deleted);

CREATE TABLE IF NOT EXISTS `kb_chunk_entity` (
  `id` BIGINT NOT NULL COMMENT '主键(雪花)',
  `tenant_id` BIGINT NOT NULL COMMENT '租户ID',
  `kb_id` BIGINT NOT NULL COMMENT '知识库ID',
  `doc_id` BIGINT NOT NULL COMMENT '文档ID',
  `chunk_id` BIGINT NOT NULL COMMENT '分块ID',
  `entity_type` VARCHAR(64) NOT NULL COMMENT '实体类型(Ontology Class code)',
  `entity_id` VARCHAR(128) NOT NULL COMMENT '实体主键或候选名(id_kind决定)',
  `id_kind` VARCHAR(16) NOT NULL DEFAULT 'PRIMARY_KEY' COMMENT 'PRIMARY_KEY/CANDIDATE_NAME/HASH',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_kb_chunk_entity` (`tenant_id`, `chunk_id`, `entity_type`, `entity_id`),
  KEY `idx_kb_chunk_entity_lookup` (`tenant_id`, `kb_id`, `entity_type`),
  KEY `idx_kb_chunk_entity_doc` (`tenant_id`, `doc_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='chunk级实体映射(ENTITY_RECALL)';
