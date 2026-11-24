-- =====================================================================
-- 08-menu-governance.sql
-- ADV-129 数据治理：菜单/权限收口 + 数据源/数据集迁移到数据仓库 + 驾驶舱改名 BI 看板
-- Bean 2026-11-24 指令。幂等：可重复执行。
-- =====================================================================

-- 1. 数据源(852)/数据集(853) 迁到 数据仓库(850)，排在 物化表配置(856, sort=3) 之后
UPDATE sys_menu SET parent_id = 850, sort_order = 4, update_by = 202 WHERE id = 852 AND deleted = 0;
UPDATE sys_menu SET parent_id = 850, sort_order = 5, update_by = 202 WHERE id = 853 AND deleted = 0;

-- 2. 驾驶舱(857) 改名 BI 看板，顶级 path 改 /bi（二级已用 /bi/dashboard 等，不冲突）
UPDATE sys_menu SET menu_name = 'BI看板', path = '/bi', update_by = 202
  WHERE id = 857 AND deleted = 0;

-- 3. 逻辑删除菜单（画面分析设置 / 画面异常告警 / 设备指标分析 / 故障倒换 / 网关管理 / 设备管理 / 重复设备管理及其子菜单）
UPDATE sys_menu SET deleted = 1, update_by = 202
  WHERE deleted = 0 AND id IN (
    990, 991, 992, 993, 994, 995, 996, 997, 998,            -- 画面分析设置/画面异常告警及其子
    1423, 1424, 1425, 1426,                                  -- 设备指标分析、故障倒换及其子
    1428, 1429,                                              -- 指标告警配置/记录（设备指标分析剩余子菜单）
    1430, 2026111000000000201,                               -- 网关管理及其子
    1431, 1421, 1432,                                        -- 设备管理及其子
    965,                                                     -- 重复的「设备管理」顶级
    1422, 2026102700000000202, 2026102700000000203, 2026102700000000204
      -- 设备指标分析剩余子菜单：指标配置 / 质量评分配置/记录 / 告警分析
  );

-- 4. 逻辑删除对应权限：菜单归属在已删除菜单下，或代码属于待下线域
UPDATE sys_permission SET deleted = 1
  WHERE deleted = 0 AND (
    menu_id BETWEEN 1421 AND 1432
    OR menu_id IN (990,991,992,993,994,995,996,997,998,1422,1428,1429,2026102700000000202,2026102700000000203,2026102700000000204,2026111000000000201,1430)
    OR perm_code LIKE 'vqa:%'
    OR perm_code LIKE 'terminal-%'
    OR perm_code LIKE 'backup-%'
    OR perm_code LIKE 'metric-alarm-%'
    OR perm_code LIKE 'device-type:%'
    OR perm_code = 'alarm-analysis:view'
    OR perm_code LIKE 'quality-score-%'
  );

-- 5. 清理角色绑定（sys_role_permission 无 deleted 列，物理删除）
DELETE rp FROM sys_role_permission rp JOIN sys_permission p ON rp.permission_id = p.id
  WHERE p.deleted = 1;

-- 6. 清理角色-菜单绑定（sys_role_menu 无 deleted 列，物理删除）
DELETE rm FROM sys_role_menu rm JOIN sys_menu m ON rm.menu_id = m.id
  WHERE m.deleted = 1;
