-- =====================================================================
-- 09-kb-menu-seed.sql
-- 注册 kb 微应用、知识库菜单（文档管理与审批中心拆分为独立菜单与权限），并分配给超级管理员(1)、SYS_ADMIN(202) 与 COCKPIT_USER(362805734833913857)
-- 2026-12-01 本体建模菜单收口：本体建模已迁移企业本体中枢（/ontology），kb 内仅保留本体审批流
-- 幂等：可重复执行
-- =====================================================================
SET NAMES utf8mb4;

-- 1. 注册微应用 kb
INSERT INTO `sys_micro_app` (`id`, `app_code`, `app_name`, `entry_url`, `route_prefix`, `version`, `description`, `sort_order`, `status`, `deleted`)
VALUES (2026112700000000001, 'kb', '知识库', '/micro/kb/remoteEntry.js', '/kb', '1.0.0', '知识库空间、文档切片、审批中心与知识图谱', 6, 1, 0)
ON DUPLICATE KEY UPDATE
  `app_name` = VALUES(`app_name`),
  `entry_url` = VALUES(`entry_url`),
  `route_prefix` = VALUES(`route_prefix`),
  `version` = VALUES(`version`),
  `description` = VALUES(`description`),
  `sort_order` = VALUES(`sort_order`),
  `status` = 1,
  `deleted` = 0;

-- 2. 顶级目录菜单 + 4 个子页面菜单（文档管理与审批中心拆分）
INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026112700000000200, 0, '知识库', 0, '/kb', NULL, 'Reading', 6, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026112700000000200);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026112700000000201, 2026112700000000200, '知识库空间', 1, '/kb/bases', 'kb/KbSpaceManage', 'FolderOpened', 1, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026112700000000201);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026112700000000202, 2026112700000000200, '文档管理', 1, '/kb/documents', 'kb/KbDocumentManage', 'Document', 2, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026112700000000202);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026112700000000203, 2026112700000000200, '本体建模', 1, '/kb/ontology', NULL, 'Share', 3, 0, 0, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026112700000000203);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026112700000000204, 2026112700000000200, '审批中心', 1, '/kb/approvals', 'kb/KbApprovalManage', 'Stamp', 4, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026112700000000204);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026112700000000205, 2026112700000000200, 'AI 模型配置', 1, '/kb/ai-models', 'kb/AiModelManage', 'Cpu', 5, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026112700000000205);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026112700000000206, 2026112700000000200, '知识全景洞察', 1, '/kb/insights', 'kb/KbInsights', 'DataAnalysis', 6, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026112700000000206);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026112700000000207, 2026112700000000200, 'LLM Wiki 管理', 1, '/kb/wiki', 'kb/KbWikiManage', 'Reading', 7, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026112700000000207);

-- 3. 权限点（页面查看权限 perm_type=0，按钮/审批操作权限 perm_type=1；api_path 必须为单条 AntPath，不能带逗号）
INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000301, 2026112700000000201, '知识库查看', 'kb:base:view', 0, '/api/kb/bases/**', '查看知识库与分类树', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:base:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000302, 2026112700000000201, '知识库编辑', 'kb:base:edit', 1, '/api/kb/categories/**', '维护知识库与分类树', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:base:edit');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000303, 2026112700000000202, '文档查看', 'kb:doc:view', 0, '/api/kb/documents/**', '查看文档、切片与审批历史', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:doc:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000304, 2026112700000000202, '文档编辑', 'kb:doc:edit', 1, '/api/kb/chunks/**', '维护文档、切片与提交审批', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:doc:edit');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000305, 2026112700000000204, '文档审批', 'kb:doc:approve', 1, '/api/kb/approvals/**', '文档审批通过/驳回', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:doc:approve');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000306, 2026112700000000203, '本体查看', 'kb:ontology:view', 0, '/api/kb/ontology/**', '查看本体类、属性、关系与审批历史', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:ontology:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000307, 2026112700000000203, '本体编辑', 'kb:ontology:edit', 1, '/api/kb/ontology/**', '维护本体类、属性、关系与提交审批', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:ontology:edit');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000308, 2026112700000000204, '本体审批', 'kb:ontology:approve', 1, '/api/kb/approvals/**', '本体审批通过/驳回', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:ontology:approve');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000309, 2026112700000000204, '审批中心查看', 'kb:approval:view', 0, '/api/kb/approvals/**', '查看待审批文档与本体列表', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:approval:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000310, 2026112700000000205, 'AI 模型配置查看', 'kb:ai-model:view', 0, '/api/ai-gateway/models/**', '查看动态 AI 模型配置列表', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:ai-model:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000311, 2026112700000000205, 'AI 模型配置编辑', 'kb:ai-model:edit', 1, '/api/ai-gateway/models/**', '新增、编辑、启停和删除 AI 模型配置', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:ai-model:edit');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000312, 2026112700000000206, '知识全景洞察查看', 'kb:insights:view', 0, '/api/kb/insights/**', '查看知识全景洞察统计与主题关联图', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:insights:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000313, 2026112700000000207, 'Wiki 词条查看', 'kb:wiki:view', 0, '/api/kb/wiki/**', '查看 LLM Wiki 词条列表、详情与溯源文档', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:wiki:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112700000000314, 2026112700000000207, 'Wiki 词条编辑', 'kb:wiki:edit', 1, '/api/kb/wiki/**', '人工修订 Wiki 词条、触发重新合成与提交审批', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'kb:wiki:edit');

-- 4. 授予 超级管理员(1)、SYS_ADMIN(202)、bean2 所属 COCKPIT_USER(362805734833913857)
INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY r.role_id, p.`id`),
       r.role_id, p.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_permission` p
WHERE p.`perm_code` IN (
  'kb:base:view','kb:base:edit',
  'kb:doc:view','kb:doc:edit','kb:doc:approve',
  'kb:ontology:view','kb:ontology:edit','kb:ontology:approve',
  'kb:approval:view',
  'kb:ai-model:view','kb:ai-model:edit',
  'kb:insights:view',
  'kb:wiki:view','kb:wiki:edit'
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
  2026112700000000200, 2026112700000000201, 2026112700000000202, 2026112700000000204
)
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_id` = r.role_id AND rm.`menu_id` = m.`id`
  );
