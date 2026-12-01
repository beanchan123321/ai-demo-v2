-- =====================================================================
-- 10-ai-settings-menu-seed.sql
-- 一级菜单「AI 设置」与「知识库」边界分家：
--   1. 新增顶级目录「AI 设置」(/ai-settings) 及子菜单「模型管理」(/ai-settings/models)、「护栏与配额」(/ai-settings/guardrails)
--   2. 隐藏旧菜单 /kb/ai-models (id=2026112700000000205, visible=0)，保留兼容路由重定向
--   3. 知识库菜单下新增「RAG 检索调试」(/kb/rag-debug)
--   4. 授权给超级管理员(1)、SYS_ADMIN(202) 与 COCKPIT_USER(362805734833913857)
-- 幂等：可重复执行
-- =====================================================================
SET NAMES utf8mb4;

-- 1. 顶级目录「AI 设置」+ 子菜单
INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113000000000100, 0, 'AI 设置', 0, '/ai-settings', NULL, 'Setting', 7, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026113000000000100);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113000000000101, 2026113000000000100, '模型管理', 1, '/ai-settings/models', 'kb/AiModelManage', 'Cpu', 1, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026113000000000101);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113000000000102, 2026113000000000100, '护栏与配额', 1, '/ai-settings/guardrails', 'kb/AiGuardrailAndQuota', 'Lock', 2, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026113000000000102);

-- 2. 隐藏知识库下旧「AI 模型配置」菜单项（保留路由重定向 /kb/ai-models -> /ai-settings/models）
UPDATE `sys_menu`
SET `visible` = 0, `sort_order` = 99
WHERE `id` = 2026112700000000205;

-- 3. 知识库下新增「RAG 检索调试」
INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113000000000103, 2026112700000000200, 'RAG 检索调试', 1, '/kb/rag-debug', 'kb/KbRagDebug', 'Search', 8, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026113000000000103);

-- 4. 权限点
INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113000000000201, 2026113000000000101, 'AI 模型查看', 'ai:model:view', 0, '/api/ai-gateway/models/**', '查看模型与供应商配置、执行连通性测试', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'ai:model:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113000000000202, 2026113000000000101, 'AI 模型编辑', 'ai:model:edit', 1, '/api/ai-gateway/models/**', '新增、编辑、启停和删除模型供应商配置', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'ai:model:edit');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113000000000203, 2026113000000000102, '安全护栏与配额查看', 'ai:guardrail:view', 0, '/api/ai-gateway/settings/**', '查看全局安全护栏策略与租户配额统计', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'ai:guardrail:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113000000000204, 2026113000000000102, '安全护栏与配额编辑', 'ai:guardrail:edit', 1, '/api/ai-gateway/settings/**', '更新安全护栏策略与租户 QPS/日限额', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'ai:guardrail:edit');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113000000000205, 2026113000000000103, 'RAG 检索调试', 'kb:retrieval:debug', 0, '/api/kb/retrieval/debug', '在知识空间内执行 RAG 多路召回与重排调试', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:retrieval:debug');

-- 5. 角色授权
INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY r.role_id, p.`id`),
       r.role_id, p.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_permission` p
WHERE p.`perm_code` IN (
  'ai:model:view', 'ai:model:edit',
  'ai:guardrail:view', 'ai:guardrail:edit',
  'kb:retrieval:debug'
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
  2026113000000000100, 2026113000000000101, 2026113000000000102, 2026113000000000103
)
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_id` = r.role_id AND rm.`menu_id` = m.`id`
  );

-- 6. AI 调用审计与成本看板 + RAG 评测集菜单与权限
INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113000000000104, 2026113000000000100, '调用审计与成本', 1, '/ai-settings/audit', 'kb/AiAuditDashboard', 'DataLine', 3, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026113000000000104);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113000000000105, 2026112700000000200, 'RAG 评测集', 1, '/kb/eval', 'kb/KbEvalManage', 'Aim', 9, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026113000000000105);

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113000000000206, 2026113000000000104, 'AI调用审计查看', 'ai:audit:view', 0, '/api/ai-gateway/audit/**', '查看AI调用审计与成本看板', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'ai:audit:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113000000000207, 2026113000000000105, 'RAG评测集管理', 'kb:eval:view', 0, '/api/kb/eval/**', '管理黄金评测用例与回归对比', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:eval:view');

INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY r.role_id, p.`id`),
       r.role_id, p.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_permission` p
WHERE p.`perm_code` IN ('ai:audit:view', 'kb:eval:view')
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_id` = r.role_id AND rp.`permission_id` = p.`id`
  );

INSERT INTO `sys_role_menu` (`id`, `role_id`, `menu_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_menu`) + ROW_NUMBER() OVER (ORDER BY r.role_id, m.`id`),
       r.role_id, m.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_menu` m
WHERE m.`id` IN (2026113000000000104, 2026113000000000105)
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_id` = r.role_id AND rm.`menu_id` = m.`id`
  );
