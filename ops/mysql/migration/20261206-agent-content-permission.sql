-- 2026-12-06 智能体内容版本管理接口权限登记（/api/agent/contents/**）
-- 适用：已用旧版 ops/mysql/init/13-ai-agent-menu-seed.sql 初始化过的存量库。
--       全新安装直接使用当前 init 种子（13 号文件已含同款幂等片段），无需执行本脚本。
-- 背景：内容版本接口上线后，权限表缺少 api_path=/api/agent/contents/** 的登记，
--       网关经 admin-auth /check 按 api_path 精确/前缀匹配，未登记即 403。
--       本脚本只补权限点与角色授权，不修改任何业务数据。

SET NAMES utf8mb4;
USE sys_user;

-- 1. 权限点：挂在「智能体管理」菜单下，按钮/接口权限类型
INSERT INTO `sys_permission`
  (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 2026120608000000201, 2026113008000000102, '内容版本管理', 'agent:content:manage', 1,
       '/api/agent/contents/**', '提示词、技能SOP、工具说明、话术与消息的内容版本管理', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'agent:content:manage');

-- 2. 授权给 SUPER_ADMIN / SYS_ADMIN / COCKPIT_USER，与智能体中心既有权限口径一致
INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`) + ROW_NUMBER() OVER (ORDER BY r.role_id),
       r.role_id, p.`id`
FROM (SELECT 1 AS role_id UNION ALL SELECT 202 UNION ALL SELECT 362805734833913857) r
CROSS JOIN `sys_permission` p
WHERE p.`perm_code` = 'agent:content:manage'
  AND p.`deleted` = 0
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_permission` rp
    WHERE rp.`role_id` = r.role_id AND rp.`permission_id` = p.`id`
  );
