-- 微应用注册中心（微服务管理）+ 系统管理菜单/权限
-- 2026-11-24 主控：前端 MicroAppManage 页面与 shell 微应用清单依赖此表与接口
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `sys_micro_app` (
  `id` bigint NOT NULL COMMENT '主键',
  `app_code` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '微应用唯一标识，与 vite base 一致',
  `app_name` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '应用名称',
  `entry_url` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '远程入口 /micro/<appCode>/remoteEntry.js',
  `route_prefix` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '路由前缀，如 /bi',
  `version` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT '1.0.0' COMMENT '语义化版本',
  `description` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '能力描述',
  `sort_order` int NOT NULL DEFAULT 0 COMMENT '排序，越小越前',
  `status` tinyint(1) NOT NULL DEFAULT 1 COMMENT '状态 1 启用 0 停用',
  `deleted` tinyint(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除 0 正常 1 已删',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `create_by` bigint DEFAULT NULL COMMENT '创建人',
  `update_by` bigint DEFAULT NULL COMMENT '更新人',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_app_code` (`app_code`),
  KEY `idx_status_sort` (`status`, `sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='微应用注册中心';

INSERT INTO `sys_micro_app` (`id`, `app_code`, `app_name`, `entry_url`, `route_prefix`, `version`, `description`, `sort_order`, `status`, `deleted`) VALUES
  (2026112400000000001, 'admin-api', '系统管理', '/micro/admin-api/remoteEntry.js', '/system', '1.0.0', '用户、角色、菜单、权限、组织、系统配置与微服务管理', 1, 1, 0),
  (2026112400000000002, 'admin-log', '日志管理', '/micro/admin-log/remoteEntry.js', '/log', '1.0.0', '操作日志、异常日志与访问审计', 2, 1, 0),
  (2026112400000000003, 'data-warehouse', '数据仓库', '/micro/data-warehouse/remoteEntry.js', '/warehouse', '1.0.0', '数据源、数据集、同步任务与物化表', 3, 1, 0),
  (2026112400000000004, 'data-bi', 'BI看板', '/micro/data-bi/remoteEntry.js', '/bi', '1.0.0', 'BI 看板与模板管理', 4, 1, 0),
  (2026112400000000005, 'monitor', '监控管理', '/micro/monitor/remoteEntry.js', '/monitor', '1.0.0', '监控规则、通知渠道、告警事件、通知历史与监控日志', 5, 1, 0)
ON DUPLICATE KEY UPDATE `app_name` = VALUES(`app_name`), `entry_url` = VALUES(`entry_url`), `route_prefix` = VALUES(`route_prefix`), `version` = VALUES(`version`), `description` = VALUES(`description`), `sort_order` = VALUES(`sort_order`);

-- 系统管理 > 微服务管理 菜单
INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026112400000000201, 100, '微服务管理', 1, '/system/micro-app', 'views/system/MicroAppManage', 'Tools', 10, 1, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `id` = 2026112400000000201);

-- 权限点
INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112400000000301, 2026112400000000201, '微服务查看', 'micro:view', 2, '/api/admin/micro-app/**', '微服务管理列表与详情', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'micro:view');

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112400000000302, 2026112400000000201, '微服务编辑', 'micro:edit', 2, '/api/admin/micro-app/**', '微服务注册、编辑、启停与删除', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'micro:edit');

-- 首页概览聚合接口权限：shell 首页 KPI 与驾驶舱卡片（GET /api/overview 不属 /api/admin 前缀，需单独授权）
INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026112400000000303, NULL, '首页概览查看', 'overview:view', 2, '/api/overview', '首页 KPI 与驾驶舱概览聚合', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'overview:view');

-- 授予超级管理员角色（role_id=1）；sys_role_permission.id 无自增，用当前 MAX(id) 递增派生，保证可重复执行
INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY p.`id`), 1, p.`id`
FROM `sys_permission` p
WHERE p.`perm_code` IN ('micro:view', 'micro:edit', 'overview:view')
  AND NOT EXISTS (SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_id` = 1 AND rp.`permission_id` = p.`id`);

-- 同步授予系统管理员角色 SYS_ADMIN（role_id=202，sysadmin 账号所属角色），否则前端路由 meta.perm=micro:view 拦截回首页
INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY p.`id`), 202, p.`id`
FROM `sys_permission` p
WHERE p.`perm_code` IN ('micro:view', 'micro:edit')
  AND NOT EXISTS (SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_id` = 202 AND rp.`permission_id` = p.`id`);

-- 授予超级管理员角色（role_id=1）微服务管理菜单可见性；id 用当前 MAX(id) 递增派生，保证可重复执行
INSERT INTO `sys_role_menu` (`id`, `role_id`, `menu_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_menu`) + ROW_NUMBER() OVER (ORDER BY m.`id`), 1, m.`id`
FROM `sys_menu` m
WHERE m.`id` = 2026112400000000201
  AND NOT EXISTS (SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_id` = 1 AND rm.`menu_id` = m.`id`);

-- SYS_ADMIN 同步绑定微服务管理菜单可见性
INSERT INTO `sys_role_menu` (`id`, `role_id`, `menu_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_menu`) + ROW_NUMBER() OVER (ORDER BY m.`id`), 202, m.`id`
FROM `sys_menu` m
WHERE m.`id` = 2026112400000000201
  AND NOT EXISTS (SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_id` = 202 AND rm.`menu_id` = m.`id`);

-- COCKPIT_USER（role_id=362805734833913857，冒烟账号 bean2 所属）同步授予
-- micro:view/micro:edit/overview:view 与微服务管理菜单可见性；
-- 该角色持有系统管理其余全部权限，缺这三项会导致冒烟时被前端路由守卫拦截
INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY p.`id`), 362805734833913857, p.`id`
FROM `sys_permission` p
WHERE p.`perm_code` IN ('micro:view', 'micro:edit', 'overview:view')
  AND NOT EXISTS (SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_id` = 362805734833913857 AND rp.`permission_id` = p.`id`);

INSERT INTO `sys_role_menu` (`id`, `role_id`, `menu_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_menu`) + ROW_NUMBER() OVER (ORDER BY m.`id`), 362805734833913857, m.`id`
FROM `sys_menu` m
WHERE m.`id` = 2026112400000000201
  AND NOT EXISTS (SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_id` = 362805734833913857 AND rm.`menu_id` = m.`id`);
