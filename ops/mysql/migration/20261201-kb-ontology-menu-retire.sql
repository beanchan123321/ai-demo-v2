-- 2026-12-01 知识库「本体建模」菜单收口（已全量迁移企业本体中枢 /ontology）
-- 适用：已用旧版 09-kb-menu-seed.sql / 02-seed-core.sql 初始化过的存量库。
--       全新安装直接用当前 ops/mysql/init/*.sql，无需执行本脚本。
-- 说明：菜单保留原 ID 并下线；本体查看权限 ID 保留，仅把与本体重中枢重复的
--       页面权限码从 kb:ontology:view 改为 ontology:hub:view；kb 后端本体接口
--       与本体审批流仍继续使用 09 号种子的 kb:ontology:view / kb:ontology:edit / kb:ontology:approve。

SET NAMES utf8mb4;
USE sys_user;

UPDATE `sys_menu`
SET `component` = NULL,
    `status` = 0,
    `visible` = 0,
    `deleted` = 1
WHERE `id` = 2026112700000000203
  AND `deleted` = 0;

DELETE FROM `sys_role_menu`
WHERE `menu_id` = 2026112700000000203;

UPDATE `sys_permission`
SET `perm_code` = 'ontology:hub:view'
WHERE `id` = 2026113009000000201
  AND `perm_code` = 'kb:ontology:view'
  AND `deleted` = 0;
