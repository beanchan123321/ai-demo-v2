-- =====================================================================
-- 15-entity-graph-menu-seed.sql
-- 注册数据仓库「数据图谱」菜单（/warehouse/entity）与权限点（warehouse:entity:manage），
-- 并授权给超级管理员(1)、SYS_ADMIN(202) 与 COCKPIT_USER(362805734833913857)。
-- 幂等：可重复执行。存量库增量迁移见 ops/mysql/migration/20261212-dw-entity-graph.sql。
-- =====================================================================
SET NAMES utf8mb4;
USE `sys_user`;

-- 1. 菜单：挂在「数据仓库」(id=850) 下，排在 数据集(853, sort_order=5) 之后
INSERT INTO `sys_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 2026121200000000101, 850, '数据图谱', 1, '/warehouse/entity', 'warehouse/EntityGraph', 'Share', 6, 1, 1, 0
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `id` = 2026121200000000101 OR (`path` = '/warehouse/entity' AND `deleted` = 0)
);

-- 2. 权限点：登记 api_path=/api/warehouse/entity/**（网关 admin-auth /api/auth/check 鉴权依赖）
INSERT INTO `sys_permission`
  (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026121200000000201,
       (SELECT `id` FROM `sys_menu` WHERE `path` = '/warehouse/entity' AND `deleted` = 0 LIMIT 1),
       '数据图谱管理', 'warehouse:entity:manage', 1,
       '/api/warehouse/entity/**', '实体类型、标准实体、别名确认、字段绑定、扫描与数据图谱管理', 1, 0
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'warehouse:entity:manage'
);

-- 3. 授权菜单可见性：SUPER_ADMIN(1)、SYS_ADMIN(202)、COCKPIT_USER(362805734833913857)
INSERT INTO `sys_role_menu` (`id`, `role_id`, `menu_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_menu`) + ROW_NUMBER() OVER (ORDER BY r.role_id, m.`id`),
       r.role_id, m.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_menu` m
WHERE m.`path` = '/warehouse/entity'
  AND m.`deleted` = 0
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_id` = r.role_id AND rm.`menu_id` = m.`id`
  );

-- 4. 授权接口权限：SUPER_ADMIN(1)、SYS_ADMIN(202)、COCKPIT_USER(362805734833913857)
INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY r.role_id, p.`id`),
       r.role_id, p.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_permission` p
WHERE p.`perm_code` = 'warehouse:entity:manage'
  AND p.`deleted` = 0
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_id` = r.role_id AND rp.`permission_id` = p.`id`
  );
