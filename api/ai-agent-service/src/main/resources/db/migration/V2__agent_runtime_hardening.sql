-- =====================================================================
-- V2__agent_runtime_hardening.sql
-- Phase 2.5 生产级加固与性能优化增量表结构
-- =====================================================================
SET NAMES utf8mb4;

-- 1. ai_agent 增量扩列：快慢模型分离 + 单次任务 Token 预算
ALTER TABLE `ai_agent`
  ADD COLUMN `router_model_alias` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'intent-fast' COMMENT '路由与Skill匹配快模型别名' AFTER `model_alias`,
  ADD COLUMN `token_budget` int NOT NULL DEFAULT 32000 COMMENT '单次任务Token预算上限' AFTER `max_steps`;

-- 2. ai_agent_run 增量扩列：Checkpoint 断点快照与最新已完成步号
ALTER TABLE `ai_agent_run`
  ADD COLUMN `checkpoint_json` mediumtext COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '最新已完成步骤的裁剪上下文快照(JSON)' AFTER `messages_json`,
  ADD COLUMN `last_step_no` int NOT NULL DEFAULT 0 COMMENT '最新已完成步骤号(用于断点续跑与Replay)' AFTER `step_count`;

-- 3. ai_agent_step 增量扩列：同参死循环检测、幂等键、起止时间、护栏动作
ALTER TABLE `ai_agent_step`
  ADD COLUMN `args_hash` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '入参SHA-256摘要(防同参死循环)' AFTER `tool_args_json`,
  ADD COLUMN `idempotency_key` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '写操作唯一幂等键(runId:stepNo)' AFTER `args_hash`,
  ADD COLUMN `started_at` datetime(3) DEFAULT NULL COMMENT '步骤开始时间' AFTER `latency_ms`,
  ADD COLUMN `finished_at` datetime(3) DEFAULT NULL COMMENT '步骤结束时间' AFTER `started_at`,
  ADD COLUMN `guardrail_action` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'NONE' COMMENT '护栏/裁剪动作标记(NONE/TRIMMED/MASKED/BLOCKED)' AFTER `finished_at`,
  ADD UNIQUE KEY `uk_step_idempotency` (`idempotency_key`);

-- 4. MCP Server 配置表
CREATE TABLE IF NOT EXISTS `ai_mcp_server` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'MCP Server 唯一编码',
  `name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'MCP Server 名称',
  `endpoint_url` varchar(512) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'MCP 服务端点URL',
  `transport` varchar(24) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'STREAMABLE_HTTP' COMMENT '传输协议: SSE/STREAMABLE_HTTP',
  `auth_config_enc` text COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'AES-GCM加密的鉴权Header配置(绝不明文回显)',
  `enabled` tinyint(1) NOT NULL DEFAULT 1 COMMENT '是否启用: 1=启用 0=停用',
  `last_synced_at` datetime(3) DEFAULT NULL COMMENT '最近一次同步tools/list时间',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mcp_tenant_code` (`tenant_id`, `code`),
  KEY `idx_mcp_tenant_enabled` (`tenant_id`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='租户标准MCP Server配置';

-- 5. ai_tool_registry 增量扩列：工具来源与关联 MCP Server
ALTER TABLE `ai_tool_registry`
  ADD COLUMN `source_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'REST' COMMENT '工具来源: REST/MCP' AFTER `ontology_class_code`,
  ADD COLUMN `mcp_server_id` bigint DEFAULT NULL COMMENT '关联MCP Server ID(source_type=MCP时非空)' AFTER `source_type`,
  ADD KEY `idx_tool_mcp_server` (`mcp_server_id`);

-- 6. Agent / Skill 路由回归评测用例与运行记录表
CREATE TABLE IF NOT EXISTS `ai_route_eval_case` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `question` varchar(512) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '标准测试问句',
  `expected_agent_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '期望命中的Agent编码',
  `expected_skill_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '期望命中的Skill编码(可选)',
  `expected_tool_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '期望命中的Tool编码(可选)',
  `enabled` tinyint(1) NOT NULL DEFAULT 1 COMMENT '是否启用: 1=启用 0=停用',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_route_eval_case_tenant` (`tenant_id`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Agent/Skill路由回归评测用例';

CREATE TABLE IF NOT EXISTS `ai_route_eval_run` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `total_cases` int NOT NULL DEFAULT 0 COMMENT '总用例数',
  `agent_accuracy` decimal(6,4) NOT NULL DEFAULT 0.0000 COMMENT 'Agent命中准确率(0~1)',
  `skill_accuracy` decimal(6,4) NOT NULL DEFAULT 0.0000 COMMENT 'Skill命中准确率(0~1)',
  `avg_latency_ms` bigint NOT NULL DEFAULT 0 COMMENT '平均路由耗时(毫秒)',
  `detail_json` mediumtext COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '逐条评测详情(JSON)',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '执行时间',
  PRIMARY KEY (`id`),
  KEY `idx_route_eval_run_tenant_time` (`tenant_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Agent/Skill路由回归评测运行记录';

-- 预置初始路由评测用例
INSERT INTO `ai_route_eval_case` (`id`, `tenant_id`, `question`, `expected_agent_code`, `expected_skill_code`, `expected_tool_code`, `enabled`) VALUES
  (2026113009000000001, 1, '企业知识库中关于安全编码基线的规范要求是什么？', 'kb-qa-specialist', 'kb-qa-sop', 'kb_hybrid_search', 1),
  (2026113009000000002, 1, '帮我排查今天为什么出现多条 CRITICAL 监控告警？', 'monitor-triage-assistant', 'monitor-triage-sop', 'monitor_alert_query', 1)
ON DUPLICATE KEY UPDATE
  `expected_agent_code` = VALUES(`expected_agent_code`),
  `expected_skill_code` = VALUES(`expected_skill_code`);
