-- =====================================================================
-- V1__init_ai_agent_schema.sql
-- ai-agent-service 初始化建表与种子数据（Flyway 历史表: flyway_schema_history_ai_agent_service）
-- =====================================================================
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `ai_agent` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '智能体唯一编码',
  `name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '智能体名称',
  `role_type` varchar(24) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'SPECIALIST' COMMENT '角色类型: SUPERVISOR/SPECIALIST',
  `description` varchar(512) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '能力描述(供Supervisor路由识别)',
  `system_prompt` text COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '系统人设与执行约束Prompt',
  `model_alias` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'chat-default' COMMENT '逻辑模型别名(走ai-gateway-service)',
  `kb_ids_json` varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT '[]' COMMENT '关联知识空间ID列表(JSON数组)',
  `max_steps` int NOT NULL DEFAULT 12 COMMENT '最大执行步数(1~20)',
  `enabled` tinyint(1) NOT NULL DEFAULT 1 COMMENT '是否启用: 1=启用 0=停用',
  `deleted` bigint NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0=正常, 删除时置为行ID',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_agent_tenant_code` (`tenant_id`, `code`, `deleted`),
  KEY `idx_agent_tenant_role` (`tenant_id`, `role_type`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='业务级智能体定义';

CREATE TABLE IF NOT EXISTS `ai_skill` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '技能唯一编码',
  `name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '技能名称',
  `description` varchar(512) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '核心触发描述(首轮注入轻目录)',
  `instructions_md` mediumtext COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '声明式SOP正文(Markdown)',
  `version` int NOT NULL DEFAULT 1 COMMENT '版本号',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'DRAFT' COMMENT '状态: DRAFT/PUBLISHED',
  `visibility` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'TENANT' COMMENT '可见范围: TENANT/PUBLIC',
  `deleted` bigint NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0=正常, 删除时置为行ID',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_skill_tenant_code` (`tenant_id`, `code`, `deleted`),
  KEY `idx_skill_tenant_status` (`tenant_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='业务技能定义(渐进式加载)';

CREATE TABLE IF NOT EXISTS `ai_tool_registry` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '工具唯一编码',
  `name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '工具名称',
  `description` varchar(512) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '工具功能说明',
  `target_service` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '目标微服务标识(kb-service/monitor-service)',
  `http_method` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'POST' COMMENT 'HTTP请求方法',
  `endpoint_path` varchar(256) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '目标服务相对路径',
  `input_schema_json` text COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '入参JSON Schema定义',
  `risk_level` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'READ' COMMENT '风险等级: READ(自动)/WRITE(需人工确认)',
  `required_perm` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '所需用户权限编码(用于权限交集校验)',
  `ontology_class_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '预留关联本体类编码',
  `enabled` tinyint(1) NOT NULL DEFAULT 1 COMMENT '是否启用: 1=启用 0=停用',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tool_code` (`code`),
  KEY `idx_tool_service_risk` (`target_service`, `risk_level`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='平台工具注册表';

CREATE TABLE IF NOT EXISTS `ai_agent_skill_rel` (
  `id` bigint NOT NULL COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `agent_id` bigint NOT NULL COMMENT '智能体ID',
  `skill_id` bigint NOT NULL COMMENT '技能ID',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '绑定时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_agent_skill` (`agent_id`, `skill_id`),
  KEY `idx_rel_tenant_agent` (`tenant_id`, `agent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='智能体与技能关联表';

CREATE TABLE IF NOT EXISTS `ai_skill_tool_rel` (
  `id` bigint NOT NULL COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `skill_id` bigint NOT NULL COMMENT '技能ID',
  `tool_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '工具编码',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '绑定时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_skill_tool` (`skill_id`, `tool_code`),
  KEY `idx_rel_tenant_skill` (`tenant_id`, `skill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='技能与工具关联表';

CREATE TABLE IF NOT EXISTS `ai_agent_tool_rel` (
  `id` bigint NOT NULL COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `agent_id` bigint NOT NULL COMMENT '智能体ID',
  `tool_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '工具编码',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '绑定时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_agent_tool` (`agent_id`, `tool_code`),
  KEY `idx_rel_tenant_agent_tool` (`tenant_id`, `agent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='智能体直挂工具白名单';

CREATE TABLE IF NOT EXISTS `ai_agent_run` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `user_id` bigint NOT NULL COMMENT '发起用户ID',
  `trace_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '链路TraceId',
  `agent_id` bigint NOT NULL COMMENT '入口智能体ID',
  `agent_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '入口智能体编码',
  `agent_name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '入口智能体名称',
  `user_message` text COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '用户原始问题',
  `final_answer` mediumtext COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '最终回复内容',
  `status` varchar(24) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'RUNNING' COMMENT '状态: RUNNING/WAITING_APPROVAL/COMPLETED/ABORTED/FAILED',
  `step_count` int NOT NULL DEFAULT 0 COMMENT '已执行步数',
  `total_tokens` int NOT NULL DEFAULT 0 COMMENT '累计消耗Token数',
  `latency_ms` bigint NOT NULL DEFAULT 0 COMMENT '总耗时(毫秒)',
  `messages_json` mediumtext COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '断点恢复用对话消息快照(JSON)',
  `error_message` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '异常或熔断原因',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_run_tenant_user_time` (`tenant_id`, `user_id`, `created_at`),
  KEY `idx_run_trace` (`trace_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='智能体运行会话记录';

CREATE TABLE IF NOT EXISTS `ai_agent_step` (
  `id` bigint NOT NULL COMMENT '主键(雪花)',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `run_id` bigint NOT NULL COMMENT '运行ID',
  `step_no` int NOT NULL COMMENT '步骤序号(从1开始)',
  `agent_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '当前执行Agent编码',
  `step_type` varchar(24) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '步骤类型: THINKING/SKILL_LOAD/TOOL_CALL/DELEGATE/FINAL',
  `skill_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '加载的Skill编码',
  `tool_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '调用的Tool编码',
  `tool_args_json` text COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '工具入参摘要(JSON)',
  `tool_result_summary` mediumtext COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '工具出参摘要',
  `approval_status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'NONE' COMMENT '审批状态: NONE/PENDING/APPROVED/REJECTED',
  `approval_comment` varchar(256) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '人工审批意见',
  `tokens_used` int NOT NULL DEFAULT 0 COMMENT '本步消耗Token',
  `latency_ms` bigint NOT NULL DEFAULT 0 COMMENT '本步耗时(毫秒)',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_step_run_no` (`run_id`, `step_no`),
  KEY `idx_step_tenant_time` (`tenant_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='智能体执行步骤轨迹';

-- =====================================================================
-- 种子数据：平台工具、示例 Skill、示例 Agent
-- =====================================================================
INSERT INTO `ai_tool_registry` (`id`, `code`, `name`, `description`, `target_service`, `http_method`, `endpoint_path`, `input_schema_json`, `risk_level`, `required_perm`, `ontology_class_code`, `enabled`) VALUES
  (2026113001000000001, 'kb_hybrid_search', '知识库混合检索', '在指定知识库空间内执行向量+全文混合检索与重排，返回最相关文档切片摘要', 'kb-service', 'POST', '/api/kb/retrieval/debug', '{"type":"object","properties":{"kbId":{"type":"integer","description":"知识库ID"},"query":{"type":"string","description":"检索问题"},"topK":{"type":"integer","default":5}},"required":["kbId","query"]}', 'READ', 'kb:retrieval:debug', 'Document', 1),
  (2026113001000000002, 'kb_wiki_lookup', 'Wiki 知识词条查询', '分页检索已审批通过的企业 LLM Wiki 词条摘要，快速获取结构化沉淀知识', 'kb-service', 'POST', '/api/kb/wiki/pages/list', '{"type":"object","properties":{"kbId":{"type":"integer","description":"知识库ID"},"keyword":{"type":"string","description":"检索关键词"},"approvalStatus":{"type":"string","default":"APPROVED"},"pageNum":{"type":"integer","default":1},"pageSize":{"type":"integer","default":5}},"required":["keyword"]}', 'READ', NULL, 'WikiPage', 1),
  (2026113001000000003, 'monitor_alert_query', '监控告警事件查询', '查询企业监控告警事件列表，支持按关键词或级别筛选以辅助故障定位', 'monitor-service', 'POST', '/api/monitor/alert-event/page', '{"type":"object","properties":{"keyword":{"type":"string","description":"告警关键词"},"alertLevel":{"type":"string","description":"告警级别(INFO/WARN/CRITICAL)"},"page":{"type":"integer","default":1},"size":{"type":"integer","default":10}}}', 'READ', NULL, 'AlertEvent', 1),
  (2026113001000000004, 'ontology_class_list', '本体概念类树查询', '读取企业知识本体概念类树形目录，帮助理解业务实体与领域术语关系', 'kb-service', 'POST', '/api/kb/ontology/classes/tree', '{"type":"object","properties":{}}', 'READ', NULL, 'OntologyClass', 1),
  (2026113001000000005, 'kb_wiki_resynthesize', 'Wiki 词条增量重合成', '高危写操作：基于最新溯源文档触发指定 Wiki 词条重新合成，执行前需人工确认', 'kb-service', 'POST', '/api/kb/wiki/pages/{id}/resynthesize', '{"type":"object","properties":{"id":{"type":"integer","description":"Wiki词条ID"}},"required":["id"]}', 'WRITE', 'kb:wiki:edit', 'WikiPage', 1)
ON DUPLICATE KEY UPDATE
  `name` = VALUES(`name`),
  `description` = VALUES(`description`),
  `endpoint_path` = VALUES(`endpoint_path`),
  `input_schema_json` = VALUES(`input_schema_json`),
  `risk_level` = VALUES(`risk_level`),
  `enabled` = VALUES(`enabled`);

INSERT INTO `ai_skill` (`id`, `tenant_id`, `code`, `name`, `description`, `instructions_md`, `version`, `status`, `visibility`, `deleted`) VALUES
  (2026113002000000001, 1, 'kb-qa-sop', '企业知识严谨问答 SOP', '当用户询问制度规范、架构方案、操作手册或需要引用知识库/Wiki事实时触发此技能。', '# 企业知识严谨问答 SOP\n\n1. **优先查 Wiki 词条**：调用 `kb_wiki_lookup` 检索已沉淀的结构化词条，确认标准口径。\n2. **混合检索补充细节**：若需要原文细节或明确空间，调用 `kb_hybrid_search` 获取切片证据。\n3. **回答规范**：必须基于检索证据作答，标注引用来源；若未命中明确证据，如实告知「知识库暂未收录相关内容」，严禁臆测。\n4. **写操作护栏**：若需要重合成词条（`kb_wiki_resynthesize`），需先向用户说明原因并触发人工确认卡片。', 1, 'PUBLISHED', 'TENANT', 0),
  (2026113002000000002, 1, 'monitor-triage-sop', '监控告警排障 SOP', '当用户询问系统告警、线上异常、服务健康或故障排查建议时触发此技能。', '# 监控告警排障 SOP\n\n1. **拉取告警现场**：调用 `monitor_alert_query` 检索近期相关告警事件。\n2. **对照本体与知识**：必要时结合 `ontology_class_list` 梳理实体关联，并检索排障手册。\n3. **输出排障结论**：按「现象摘要 → 根因推测 → 止血建议」三段结构输出，优先给出可执行的核查步骤。', 1, 'PUBLISHED', 'TENANT', 0)
ON DUPLICATE KEY UPDATE
  `name` = VALUES(`name`),
  `description` = VALUES(`description`),
  `instructions_md` = VALUES(`instructions_md`),
  `status` = VALUES(`status`);

INSERT INTO `ai_agent` (`id`, `tenant_id`, `code`, `name`, `role_type`, `description`, `system_prompt`, `model_alias`, `kb_ids_json`, `max_steps`, `enabled`, `deleted`) VALUES
  (2026113003000000001, 1, 'enterprise-supervisor', '企业智能中枢主控', 'SUPERVISOR', '统筹多智能体协作的主控 Agent，负责理解复杂意图、读取企业本体概念并路由委派给专职智能体汇总答复。', '你是企业智能中枢的主控编排专家（Supervisor）。\n面对用户提问：\n1. 可先调用 ontology_class_list 了解企业业务本体概念，或直接判断问题归属；\n2. 涉及知识制度/文档问答时委派给 kb-qa-specialist；\n3. 涉及系统告警/故障排查时委派给 monitor-triage-assistant；\n4. 综合子智能体返回结果，输出结构清晰、无幻觉的最终答复。', 'chat-default', '[]', 12, 1, 0),
  (2026113003000000002, 1, 'kb-qa-specialist', '知识问答专家', 'SPECIALIST', '专注于企业知识库检索、LLM Wiki 查阅与文档溯源问答的专职智能体。', '你是企业知识问答专家。遇到知识类问题时，请先加载 kb-qa-sop 技能获取标准操作规范，再按规范调用检索工具给出带依据的回答。', 'chat-default', '[]', 10, 1, 0),
  (2026113003000000003, 1, 'monitor-triage-assistant', '监控排障助手', 'SPECIALIST', '专注于查询平台监控告警事件并结合排障 SOP 定位故障根因的专职智能体。', '你是监控排障助手。遇到告警与运维排障问题时，请先加载 monitor-triage-sop 技能，再调用监控工具查询真实告警数据并给出可落地的排查建议。', 'chat-default', '[]', 10, 1, 0)
ON DUPLICATE KEY UPDATE
  `name` = VALUES(`name`),
  `description` = VALUES(`description`),
  `system_prompt` = VALUES(`system_prompt`),
  `enabled` = VALUES(`enabled`);

INSERT INTO `ai_skill_tool_rel` (`id`, `tenant_id`, `skill_id`, `tool_code`) VALUES
  (2026113004000000001, 1, 2026113002000000001, 'kb_hybrid_search'),
  (2026113004000000002, 1, 2026113002000000001, 'kb_wiki_lookup'),
  (2026113004000000003, 1, 2026113002000000001, 'kb_wiki_resynthesize'),
  (2026113004000000004, 1, 2026113002000000002, 'monitor_alert_query'),
  (2026113004000000005, 1, 2026113002000000002, 'ontology_class_list')
ON DUPLICATE KEY UPDATE `tool_code` = VALUES(`tool_code`);

INSERT INTO `ai_agent_skill_rel` (`id`, `tenant_id`, `agent_id`, `skill_id`) VALUES
  (2026113005000000001, 1, 2026113003000000002, 2026113002000000001),
  (2026113005000000002, 1, 2026113003000000003, 2026113002000000002)
ON DUPLICATE KEY UPDATE `skill_id` = VALUES(`skill_id`);

INSERT INTO `ai_agent_tool_rel` (`id`, `tenant_id`, `agent_id`, `tool_code`) VALUES
  (2026113006000000001, 1, 2026113003000000001, 'ontology_class_list'),
  (2026113006000000002, 1, 2026113003000000002, 'kb_wiki_lookup'),
  (2026113006000000003, 1, 2026113003000000003, 'monitor_alert_query')
ON DUPLICATE KEY UPDATE `tool_code` = VALUES(`tool_code`);
