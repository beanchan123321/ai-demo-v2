-- =====================================================================
-- 13-ai-agent-menu-seed.sql
-- 智能体中心微应用（web/apps/agent）注册、菜单与权限种子
-- 幂等：可重复执行
-- =====================================================================
SET NAMES utf8mb4;

-- 1. 微应用注册
INSERT INTO `sys_micro_app` (`id`, `app_code`, `app_name`, `entry_url`, `route_prefix`, `version`, `description`, `sort_order`, `status`, `deleted`) VALUES
  (2026113007000000001, 'agent', '智能体中心', '/micro/agent/remoteEntry.js', '/agent', '1.0.0', '多智能体编排、声明式 Skill 中心与对话轨迹工作台', 7, 1, 0)
ON DUPLICATE KEY UPDATE
  `app_name` = VALUES(`app_name`),
  `entry_url` = VALUES(`entry_url`),
  `route_prefix` = VALUES(`route_prefix`),
  `description` = VALUES(`description`),
  `sort_order` = VALUES(`sort_order`);

-- 2. 一级目录「智能体中心」+ 3 个子菜单
INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113008000000100, 0, '智能体中心', 0, '/agent', NULL, 'MagicStick', 6, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026113008000000100);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113008000000101, 2026113008000000100, '多 Agent 工作台', 1, '/agent/workbench', 'agent/AgentWorkbench', 'ChatDotRound', 1, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026113008000000101);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113008000000102, 2026113008000000100, '智能体管理', 1, '/agent/manage', 'agent/AgentManage', 'Cpu', 2, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026113008000000102);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113008000000103, 2026113008000000100, '技能中心', 1, '/agent/skills', 'agent/SkillManage', 'Collection', 3, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026113008000000103);

-- 3. 权限点
INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113008000000201, 2026113008000000101, '智能体对话与轨迹', 'agent:run:view', 0, '/api/agent/runs/**', '发起多Agent流式对话、审批确认及回放步骤轨迹', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'agent:run:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113008000000202, 2026113008000000102, '智能体查看', 'agent:manage:view', 0, '/api/agent/agents/**', '查看智能体列表与工具白名单配置', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'agent:manage:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113008000000203, 2026113008000000102, '智能体编辑', 'agent:manage:edit', 1, '/api/agent/agents/**', '创建、更新、启停与删除智能体', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'agent:manage:edit');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113008000000204, 2026113008000000103, '技能中心查看', 'agent:skill:view', 0, '/api/agent/skills/**', '查看技能SOP与导出SKILL.md', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'agent:skill:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113008000000205, 2026113008000000103, '技能中心编辑', 'agent:skill:edit', 1, '/api/agent/skills/**', '创建、发布、导入与删除业务技能', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'agent:skill:edit');

-- 4. 授权给角色 1 (SUPER_ADMIN)、202 (SYS_ADMIN)、362805734833913857 (COCKPIT_USER)
INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY r.role_id, p.`id`),
       r.role_id, p.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_permission` p
WHERE p.`perm_code` IN (
  'agent:run:view', 'agent:manage:view', 'agent:manage:edit',
  'agent:skill:view', 'agent:skill:edit'
)
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_id` = r.role_id AND rp.`permission_id` = p.`id`
  );

INSERT INTO `sys_role_menu` (`id`, `role_id`, `menu_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_menu`) + ROW_NUMBER() OVER (ORDER BY r.role_id, m.`id`),
       r.role_id, m.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_menu` m
WHERE m.`id` IN (
  2026113008000000100, 2026113008000000101, 2026113008000000102, 2026113008000000103
)
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_id` = r.role_id AND rm.`menu_id` = m.`id`
  );

-- 5. Phase 2.5 新增菜单：MCP与路由评测
INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113008000000104, 2026113008000000100, 'MCP与路由评测', 1, '/agent/mcp-eval', 'agent/McpAndRouteEval', 'Connection', 4, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026113008000000104);

INSERT INTO `sys_role_menu` (`id`, `role_id`, `menu_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_menu`) + ROW_NUMBER() OVER (ORDER BY r.role_id, m.`id`),
       r.role_id, m.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_menu` m
WHERE m.`id` = 2026113008000000104
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_id` = r.role_id AND rm.`menu_id` = m.`id`
  );

-- 6. 补充 tools / mcp-servers / eval 接口权限点并授权
INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113008000000206, 2026113008000000102, '平台工具查看与启停', 'agent:tool:manage', 1, '/api/agent/tools/**', '查询并启停平台Tool注册表', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'agent:tool:manage');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113008000000207, 2026113008000000104, 'MCP 工具源管理', 'agent:mcp:manage', 1, '/api/agent/mcp-servers/**', '注册MCP Server并同步工具', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'agent:mcp:manage');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113008000000208, 2026113008000000104, '路由回归评测', 'agent:eval:manage', 1, '/api/agent/eval/**', '管理并执行Agent/Skill路由回归评测', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'agent:eval:manage');

INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY r.role_id, p.`id`),
       r.role_id, p.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_permission` p
WHERE p.`perm_code` IN ('agent:tool:manage', 'agent:mcp:manage', 'agent:eval:manage')
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_id` = r.role_id AND rp.`permission_id` = p.`id`
  );

-- 7. MCP与路由评测 页面权限（perm_type=0，决定左侧菜单可见性）
INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113008000000209, 2026113008000000104, 'MCP与路由评测页面', 'agent:mcp-eval:view', 0, '/api/agent/mcp-servers/**', '访问MCP工具源与路由评测页面', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'agent:mcp-eval:view');

INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY r.role_id, p.`id`),
       r.role_id, p.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_permission` p
WHERE p.`perm_code` = 'agent:mcp-eval:view'
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_id` = r.role_id AND rp.`permission_id` = p.`id`
  );

-- 8. 内容版本管理接口权限（提示词/技能SOP/工具说明/话术/消息）
INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026120608000000201, 2026113008000000102, '内容版本管理', 'agent:content:manage', 1, '/api/agent/contents/**', '提示词、技能SOP、工具说明、话术与消息的内容版本管理', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'agent:content:manage');

INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY r.role_id),
       r.role_id, p.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_permission` p
WHERE p.`perm_code` = 'agent:content:manage'
  AND p.`deleted` = 0
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_id` = r.role_id AND rp.`permission_id` = p.`id`
  );
