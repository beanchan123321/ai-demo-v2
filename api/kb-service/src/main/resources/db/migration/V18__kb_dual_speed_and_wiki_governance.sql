-- =====================================================================
-- V18__kb_dual_speed_and_wiki_governance.sql
-- 一次审批 + 异步双速入库 + Wiki 三道防线治理（权限同桶/分级免审/STALE级联）
-- =====================================================================

ALTER TABLE `kb_document`
  ADD COLUMN `perm_bucket_hash` VARCHAR(64) NULL COMMENT '权限桶指纹SHA256(tenantId+orgScope+aclRoles)' AFTER `visible_roles`,
  ADD COLUMN `graph_status` VARCHAR(16) NOT NULL DEFAULT 'NONE' COMMENT 'Neo4j图谱状态: NONE/RUNNING/SYNCED/FAILED/SKIPPED' AFTER `sync_status`,
  ADD COLUMN `wiki_status` VARCHAR(16) NOT NULL DEFAULT 'NONE' COMMENT 'Wiki加工状态: NONE/RUNNING/SYNCED/DRAFT_CONFLICT/FAILED/SKIPPED' AFTER `graph_status`,
  ADD COLUMN `wiki_error_msg` VARCHAR(1000) NULL COMMENT '慢通道语义加工失败原因' AFTER `error_msg`,
  ADD COLUMN `wiki_retry_count` INT NOT NULL DEFAULT 0 COMMENT '慢通道重试次数' AFTER `retry_count`;

ALTER TABLE `kb_wiki_page`
  ADD COLUMN `perm_bucket_hash` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '权限桶指纹SHA256(tenantId+orgScope+aclRoles)' AFTER `kb_id`,
  ADD COLUMN `org_scope` VARCHAR(512) NULL COMMENT '组织可见范围快照' AFTER `perm_bucket_hash`,
  ADD COLUMN `acl_roles` VARCHAR(512) NULL COMMENT '可见角色快照' AFTER `org_scope`,
  ADD COLUMN `governance_status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '治理状态: ACTIVE/DRAFT/STALE/ARCHIVED' AFTER `approval_status`,
  ADD COLUMN `source_mode` VARCHAR(16) NOT NULL DEFAULT 'AI_AUTO' COMMENT '来源锁定: AI_AUTO/HUMAN_LOCKED' AFTER `governance_status`,
  ADD COLUMN `draft_title` VARCHAR(256) NULL COMMENT '冲突/锁定待复核草稿标题' AFTER `last_change_log`,
  ADD COLUMN `draft_summary` MEDIUMTEXT NULL COMMENT '冲突/锁定待复核草稿正文' AFTER `draft_title`,
  ADD COLUMN `conflict_detail` TEXT NULL COMMENT '结构化冲突说明JSON' AFTER `draft_summary`;

UPDATE `kb_wiki_page`
SET `governance_status` = CASE
    WHEN `approval_status` = 'APPROVED' THEN 'ACTIVE'
    WHEN `approval_status` = 'REJECTED' THEN 'ARCHIVED'
    ELSE 'DRAFT'
END;

CREATE INDEX `idx_wiki_bucket_gov`
  ON `kb_wiki_page` (`tenant_id`, `kb_id`, `perm_bucket_hash`, `governance_status`, `deleted`);

CREATE TABLE IF NOT EXISTS `kb_doc_wiki_rel` (
  `id`            BIGINT      NOT NULL COMMENT '主键(雪花)',
  `tenant_id`     BIGINT      NOT NULL COMMENT '租户ID',
  `doc_id`        BIGINT      NOT NULL COMMENT '源文档ID',
  `doc_version`   INT         NOT NULL DEFAULT 1 COMMENT '源文档版本号',
  `wiki_page_id`  BIGINT      NOT NULL COMMENT 'Wiki词条ID',
  `rel_status`    VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '关系状态: ACTIVE/INVALIDATED',
  `created_at`    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_doc_wiki_ver` (`tenant_id`, `doc_id`, `doc_version`, `wiki_page_id`),
  KEY `idx_wiki_rel_lookup` (`tenant_id`, `wiki_page_id`, `rel_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='源文档与Wiki词条多对多关联表';

CREATE TABLE IF NOT EXISTS `kb_async_task` (
  `id`            BIGINT        NOT NULL COMMENT '主键(雪花)',
  `tenant_id`     BIGINT        NOT NULL COMMENT '租户ID',
  `doc_id`        BIGINT        NOT NULL DEFAULT 0 COMMENT '源文档ID',
  `doc_version`   INT           NOT NULL DEFAULT 0 COMMENT '源文档版本号',
  `wiki_page_id`  BIGINT        NOT NULL DEFAULT 0 COMMENT 'Wiki词条ID(WIKI_REBUILD用)',
  `lane`          VARCHAR(24)   NOT NULL COMMENT '通道: FAST_INDEX/SLOW_SEMANTIC',
  `task_type`     VARCHAR(24)   NOT NULL COMMENT '任务类型: DOC_INGEST/DOC_CLEANUP/WIKI_REBUILD',
  `status`        VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT '状态: PENDING/RUNNING/SUCCEEDED/FAILED',
  `retry_count`   INT           NOT NULL DEFAULT 0 COMMENT '重试次数',
  `next_retry_at` DATETIME(3)   NULL COMMENT '下次退避重试时间',
  `error_msg`     VARCHAR(1000) NULL COMMENT '失败原因',
  `created_at`    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_kb_task_idem` (`tenant_id`, `lane`, `task_type`, `doc_id`, `doc_version`, `wiki_page_id`),
  KEY `idx_kb_task_poll` (`status`, `lane`, `next_retry_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='知识库快慢双通道异步幂等任务表';
