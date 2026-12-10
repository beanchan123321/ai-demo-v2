-- =====================================================================
-- V19__kb_rag_schema_unification.sql
-- Step 1: 统一数据底座 Schema 定稿（多变体 topic_key/scope_key、ACL 模式、租约锁、缺口聚合）
-- =====================================================================

-- 1. kb_document：同族多变体键、ACL 模式与补偿扫描联合索引
ALTER TABLE `kb_document`
  ADD COLUMN `topic_key` VARCHAR(128) NULL COMMENT '同族多变体共性主题键' AFTER `biz_entity`,
  ADD COLUMN `scope_key` VARCHAR(128) NULL COMMENT '同族多变体限定维度键' AFTER `topic_key`,
  ADD COLUMN `acl_mode` VARCHAR(32) NOT NULL DEFAULT 'SPACE_INHERIT' COMMENT '权限模式: SPACE_INHERIT/CUSTOM' AFTER `share_type`;

CREATE INDEX `idx_kb_doc_variant` ON `kb_document` (`tenant_id`, `topic_key`, `scope_key`);
CREATE INDEX `idx_kb_doc_comp_scan` ON `kb_document` (`tenant_id`, `approval_status`, `sync_status`, `deleted`, `updated_at`);

-- 2. kb_chunk：章节路径与同族多变体键
ALTER TABLE `kb_chunk`
  ADD COLUMN `section_path` VARCHAR(512) NULL COMMENT '结构化章节路径' AFTER `page_no`,
  ADD COLUMN `topic_key` VARCHAR(128) NULL COMMENT '同族多变体共性主题键' AFTER `biz_entity`,
  ADD COLUMN `scope_key` VARCHAR(128) NULL COMMENT '同族多变体限定维度键' AFTER `topic_key`;

CREATE INDEX `idx_kb_chunk_variant` ON `kb_chunk` (`tenant_id`, `topic_key`, `scope_key`);

-- 3. kb_wiki_page：同族多变体键
ALTER TABLE `kb_wiki_page`
  ADD COLUMN `topic_key` VARCHAR(128) NULL COMMENT '同族多变体共性主题键' AFTER `entity_type`,
  ADD COLUMN `scope_key` VARCHAR(128) NULL COMMENT '同族多变体限定维度键' AFTER `topic_key`;

CREATE INDEX `idx_kb_wiki_variant` ON `kb_wiki_page` (`tenant_id`, `topic_key`, `scope_key`);

-- 4. kb_async_task：RUNNING 租约到期与抢占实例标识
ALTER TABLE `kb_async_task`
  ADD COLUMN `lease_expire_at` DATETIME(3) NULL COMMENT 'RUNNING 租约到期时间' AFTER `next_retry_at`,
  ADD COLUMN `locked_by` VARCHAR(128) NULL COMMENT '当前抢占实例标识' AFTER `lease_expire_at`;

CREATE INDEX `idx_kb_task_lease` ON `kb_async_task` (`status`, `lane`, `lease_expire_at`);

-- 5. kb_knowledge_gap：标准化问句哈希、最近命中时间与安全去重唯一索引
ALTER TABLE `kb_knowledge_gap`
  ADD COLUMN `query_hash` CHAR(64) NULL COMMENT '标准化问句 SHA-256' AFTER `query_text`,
  ADD COLUMN `last_hit_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '最近一次命中时间' AFTER `hit_count`;

UPDATE `kb_knowledge_gap`
SET `query_hash` = SHA2(LOWER(TRIM(COALESCE(`query_text`, ''))), 256),
    `last_hit_at` = COALESCE(`updated_at`, `created_at`, CURRENT_TIMESTAMP(3))
WHERE `query_hash` IS NULL;

CREATE TEMPORARY TABLE `tmp_kb_gap_dedup` AS
SELECT MAX(`id`) AS `keep_id`,
       `tenant_id`,
       `kb_id`,
       `query_hash`,
       SUM(`hit_count`) AS `total_hits`,
       MAX(`last_hit_at`) AS `max_hit_at`
FROM `kb_knowledge_gap`
GROUP BY `tenant_id`, `kb_id`, `query_hash`;

UPDATE `kb_knowledge_gap` g
INNER JOIN `tmp_kb_gap_dedup` t ON g.`id` = t.`keep_id`
SET g.`hit_count` = t.`total_hits`,
    g.`last_hit_at` = t.`max_hit_at`;

DELETE g FROM `kb_knowledge_gap` g
LEFT JOIN `tmp_kb_gap_dedup` t ON g.`id` = t.`keep_id`
WHERE t.`keep_id` IS NULL;

DROP TEMPORARY TABLE `tmp_kb_gap_dedup`;

ALTER TABLE `kb_knowledge_gap`
  MODIFY COLUMN `query_hash` CHAR(64) NOT NULL DEFAULT '' COMMENT '标准化问句 SHA-256',
  ADD UNIQUE INDEX `uk_kb_gap_tenant_kb_hash` (`tenant_id`, `kb_id`, `query_hash`);
