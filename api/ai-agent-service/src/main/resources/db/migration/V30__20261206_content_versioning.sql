-- =====================================================================
-- V30__20261206_content_versioning.sql
-- ADV-244：内容型配置（提示词 / 技能 SOP / 工具说明 / 话术模板 / 消息）DB 版本化。
--
-- 设计要点：
--   1) 一张通用表承载全部内容类型，新增类型不需要改表结构；
--   2) 同一 (tenant, content_type, content_code, version) 唯一；
--   3) 同一编码最多一个 PUBLISHED —— 由生成列 + 唯一索引在数据库层保证，
--      不依赖服务层的「先查再改」，并发发布也不会出现两个生效版本；
--   4) 发布/回滚/归档写独立变更流水表，满足审计要求；
--   5) 种子数据把现有 ai_agent / ai_skill / ai_tool_registry 的正文
--      快照为 v1 PUBLISHED，保证上线后行为与改造前完全一致；
--   6) ANSWER_TEMPLATE / MESSAGE 不做 SQL 种子，由管理接口从当前绑定配置
--      导入为草稿，避免把 YAML 正文复制进迁移脚本形成第二事实源。
-- =====================================================================
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `ai_content_version` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL DEFAULT 1 COMMENT '租户ID',
  `content_type` varchar(32) NOT NULL COMMENT '内容类型: AGENT_PROMPT/SKILL_INSTRUCTION/TOOL_DESCRIPTION/ANSWER_TEMPLATE/MESSAGE',
  `content_code` varchar(128) NOT NULL COMMENT '内容编码: Agent编码/Skill编码/工具编码/模板键/消息键',
  `version` int NOT NULL COMMENT '版本号，同一编码从1递增',
  `body` mediumtext NOT NULL COMMENT '内容正文',
  `checksum` char(64) NOT NULL COMMENT '正文 SHA-256，用于变更比对与防篡改',
  `status` varchar(16) NOT NULL DEFAULT 'DRAFT' COMMENT '状态: DRAFT/PUBLISHED/ARCHIVED',
  `change_note` varchar(500) DEFAULT NULL COMMENT '变更说明',
  `created_by` varchar(64) NOT NULL COMMENT '创建人',
  `published_by` varchar(64) DEFAULT NULL COMMENT '发布人',
  `published_at` datetime DEFAULT NULL COMMENT '发布时间',
  `archived_at` datetime DEFAULT NULL COMMENT '归档时间',
  `rolled_back_from` int DEFAULT NULL COMMENT '回滚来源版本',
  `deleted` tinyint NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `published_guard` varchar(200) GENERATED ALWAYS AS (
      CASE WHEN `status` = 'PUBLISHED' AND `deleted` = 0
           THEN CONCAT(`content_type`, ':', `content_code`)
           ELSE NULL END) STORED COMMENT '生效版本唯一性守卫',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_content_version` (`tenant_id`, `content_type`, `content_code`, `version`),
  UNIQUE KEY `uk_content_published` (`tenant_id`, `published_guard`),
  KEY `idx_content_status` (`tenant_id`, `content_type`, `content_code`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='内容型配置版本表（提示词/技能SOP/工具说明/话术/消息）';

CREATE TABLE IF NOT EXISTS `ai_content_change_log` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL DEFAULT 1 COMMENT '租户ID',
  `content_type` varchar(32) NOT NULL COMMENT '内容类型',
  `content_code` varchar(128) NOT NULL COMMENT '内容编码',
  `action` varchar(24) NOT NULL COMMENT '动作: SAVE_DRAFT/PUBLISH/ROLLBACK/ARCHIVE/IMPORT',
  `from_version` int DEFAULT NULL COMMENT '变更前生效版本',
  `to_version` int DEFAULT NULL COMMENT '变更后目标版本',
  `operator` varchar(64) NOT NULL COMMENT '操作人',
  `reason` varchar(500) DEFAULT NULL COMMENT '变更原因',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
  PRIMARY KEY (`id`),
  KEY `idx_content_log_target` (`tenant_id`, `content_type`, `content_code`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='内容型配置变更审计流水';

-- ---------------------------------------------------------------------
-- 种子 1/3：Agent 系统提示词 -> AGENT_PROMPT
-- ---------------------------------------------------------------------
INSERT INTO `ai_content_version`
  (`id`, `tenant_id`, `content_type`, `content_code`, `version`, `body`, `checksum`,
   `status`, `change_note`, `created_by`, `published_by`, `published_at`)
SELECT 910000000000000000 + ROW_NUMBER() OVER (ORDER BY a.`code`),
       a.`tenant_id`, 'AGENT_PROMPT', a.`code`, 1, a.`system_prompt`,
       SHA2(a.`system_prompt`, 256), 'PUBLISHED',
       'V30 初始化：由 ai_agent.system_prompt 快照', 'migration', 'migration', NOW()
FROM `ai_agent` a
WHERE a.`deleted` = 0
  AND a.`system_prompt` IS NOT NULL
  AND a.`system_prompt` <> ''
  AND NOT EXISTS (
      SELECT 1 FROM `ai_content_version` v
      WHERE v.`tenant_id` = a.`tenant_id`
        AND v.`content_type` = 'AGENT_PROMPT'
        AND v.`content_code` = a.`code`);

-- ---------------------------------------------------------------------
-- 种子 2/3：Skill SOP -> SKILL_INSTRUCTION
-- ---------------------------------------------------------------------
INSERT INTO `ai_content_version`
  (`id`, `tenant_id`, `content_type`, `content_code`, `version`, `body`, `checksum`,
   `status`, `change_note`, `created_by`, `published_by`, `published_at`)
SELECT 920000000000000000 + ROW_NUMBER() OVER (ORDER BY s.`code`),
       s.`tenant_id`, 'SKILL_INSTRUCTION', s.`code`, 1, s.`instructions_md`,
       SHA2(s.`instructions_md`, 256), 'PUBLISHED',
       'V30 初始化：由 ai_skill.instructions_md 快照', 'migration', 'migration', NOW()
FROM `ai_skill` s
WHERE s.`deleted` = 0
  AND s.`instructions_md` IS NOT NULL
  AND s.`instructions_md` <> ''
  AND NOT EXISTS (
      SELECT 1 FROM `ai_content_version` v
      WHERE v.`tenant_id` = s.`tenant_id`
        AND v.`content_type` = 'SKILL_INSTRUCTION'
        AND v.`content_code` = s.`code`);

-- ---------------------------------------------------------------------
-- 种子 3/3：工具说明 -> TOOL_DESCRIPTION
-- ---------------------------------------------------------------------
INSERT INTO `ai_content_version`
  (`id`, `tenant_id`, `content_type`, `content_code`, `version`, `body`, `checksum`,
   `status`, `change_note`, `created_by`, `published_by`, `published_at`)
SELECT 930000000000000000 + ROW_NUMBER() OVER (ORDER BY t.`code`),
       1, 'TOOL_DESCRIPTION', t.`code`, 1, t.`description`,
       SHA2(t.`description`, 256), 'PUBLISHED',
       'V30 初始化：由 ai_tool_registry.description 快照', 'migration', 'migration', NOW()
FROM `ai_tool_registry` t
WHERE t.`description` IS NOT NULL
  AND t.`description` <> ''
  AND NOT EXISTS (
      SELECT 1 FROM `ai_content_version` v
      WHERE v.`tenant_id` = 1
        AND v.`content_type` = 'TOOL_DESCRIPTION'
        AND v.`content_code` = t.`code`);
