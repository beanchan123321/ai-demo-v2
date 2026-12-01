-- 企业本体中枢微应用注册与菜单权限种子（对齐 web/apps/ontology/src/routes.js）
SET NAMES utf8mb4;

INSERT INTO `sys_micro_app` (`id`, `app_code`, `app_name`, `entry_url`, `route_prefix`, `version`, `description`, `sort_order`, `status`, `deleted`) VALUES
  (2026113009000000008, 'ontology', '企业本体中枢', '/micro/ontology/remoteEntry.js', '/ontology', '1.0.0', '企业本体语义图谱、三绑定治理、业务对象360浏览器与血缘图', 8, 1, 0)
ON DUPLICATE KEY UPDATE
  `app_name` = VALUES(`app_name`),
  `entry_url` = VALUES(`entry_url`),
  `route_prefix` = VALUES(`route_prefix`),
  `description` = VALUES(`description`),
  `sort_order` = VALUES(`sort_order`);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113009000000100, 0, '企业本体中枢', 0, '/ontology', NULL, 'Share', 65, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `path` = '/ontology' AND `deleted` = 0);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113009000000101, 2026113009000000100, '本体类与关系图谱', 1, '/ontology/classes', 'ontology/OntClassManage', 'Connection', 1, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `path` = '/ontology/classes' AND `deleted` = 0);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113009000000102, 2026113009000000100, '绑定治理与体检中心', 1, '/ontology/bindings', 'ontology/OntBindingCenter', 'FirstAidKit', 2, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `path` = '/ontology/bindings' AND `deleted` = 0);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113009000000103, 2026113009000000100, '业务对象360°浏览器', 1, '/ontology/objects', 'ontology/OntObjectExplorer', 'View', 3, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `path` = '/ontology/objects' AND `deleted` = 0);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026113009000000104, 2026113009000000100, '全局语义血缘图', 1, '/ontology/lineage', 'ontology/OntLineageView', 'DataAnalysis', 4, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `path` = '/ontology/lineage' AND `deleted` = 0);

-- 页面权限（perm_type=0，左侧菜单可见性唯一依据）与接口权限（perm_type=2）
INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113009000000201, 2026113009000000101, '本体中枢查看', 'ontology:hub:view', 2, '/api/ontology/**', '企业本体中枢图谱、三绑定与对象浏览', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'ontology:hub:view' AND `deleted` = 0);

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113009000000202, 2026113009000000101, '本体类与关系图谱页面', 'ontology:classes:page', 0, '/api/ontology/**', '本体类与关系图谱页面权限', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'ontology:classes:page' AND `deleted` = 0);

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113009000000203, 2026113009000000102, '绑定治理与体检中心页面', 'ontology:bindings:page', 0, '/api/ontology/**', '绑定治理与体检中心页面权限', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'ontology:bindings:page' AND `deleted` = 0);

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113009000000204, 2026113009000000103, '业务对象360浏览器页面', 'ontology:objects:page', 0, '/api/ontology/**', '业务对象360浏览器页面权限', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'ontology:objects:page' AND `deleted` = 0);

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026113009000000205, 2026113009000000104, '全局语义血缘图页面', 'ontology:lineage:page', 0, '/api/ontology/**', '全局语义血缘图页面权限', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'ontology:lineage:page' AND `deleted` = 0);

INSERT INTO `sys_role_menu` (`id`, `role_id`, `menu_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_menu`) + ROW_NUMBER() OVER (ORDER BY m.`id`), r.`role_id`, m.`id`
FROM `sys_menu` m
CROSS JOIN (SELECT 1 AS role_id UNION ALL SELECT 202) r
WHERE m.`path` IN ('/ontology', '/ontology/classes', '/ontology/bindings', '/ontology/objects', '/ontology/lineage')
  AND m.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_id` = r.`role_id` AND rm.`menu_id` = m.`id`);

INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY p.`id`), r.`role_id`, p.`id`
FROM `sys_permission` p
CROSS JOIN (SELECT 1 AS role_id UNION ALL SELECT 202) r
WHERE p.`perm_code` IN ('ontology:hub:view', 'ontology:classes:page', 'ontology:bindings:page', 'ontology:objects:page', 'ontology:lineage:page')
  AND p.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_id` = r.`role_id` AND rp.`permission_id` = p.`id`);
