-- =====================================================================
-- V27__20261205_seed_admin_ops_expert.sql
-- B6-7b（G18）：把只存在于运行库的 admin 专家与两个 admin Skill 补成幂等种子。
--
-- 背景：把 V1~V25 重放到空库后只有 4 个 Agent、4 个 Skill。`admin-ops-specialist` 与
-- `admin-role-audit-sop` / `admin-user-offboarding-sop` 从未进过任何迁移，只存在于某套运行库。
-- 而 `application.yaml` 的 capability-routes.account_permission、user-access-specialist-code、
-- ontology-dispatch-specialist-codes 以及主管提示词都硬指向 `admin-ops-specialist`：
-- 新环境一旦起库，账号/角色/权限类问题必然命中「目标专职智能体不可用」。
-- V26 对这两个 Skill 的修复是 UPDATE，在新库上等于空操作。
--
-- 原则：
--   1. 只补缺，不覆盖。每个 INSERT 都用 NOT EXISTS 守住 (tenant_id, code, deleted=0)，
--      已存在的行（可能被运维在界面上改过）保持原样。
--   2. 绑定只补缺。按 (tenant_id, subject_id, tool_code) 判断，重复执行不产生重复行。
--   3. 提示词全文内联，不依赖运行时拼接。
-- =====================================================================
SET NAMES utf8mb4;

-- 1) 组织权限治理专家（与运行库同名同角色，提示词沿用运行态文案）
INSERT INTO `ai_agent` (`id`, `tenant_id`, `code`, `name`, `role_type`, `description`,
                        `system_prompt`, `model_alias`, `max_steps`, `enabled`, `deleted`)
SELECT 2026120500000008001, 1, 'admin-ops-specialist', '组织权限治理专家', 'SPECIALIST',
       '负责组织架构查询、角色三权分立合规巡检与员工离职权限回收等受控治理流程',
       '你是企业后台管理运维专员（admin-ops-specialist）。
工作准则（全链路 Ontology-Only）：
1. **所有查询与管理动作必须通过 `ontology_*` 工具完成**，由本体统一鉴权、行级部门隔离、列级脱敏与审批。
2. **查询用户账号、角色、角色组、部门及功能权限时**，调用 `ontology_action_dispatch`（`actionCode="query_user_access_summary"`，传入 `params={"username":"<用户名>"}`），直接返回真实所属部门、角色中文名称、角色组与分模块中文权限。
3. 如需按名称检索用户、角色、部门等对象并获取 ID，先调用 `ontology_preview_objects`（如 `classCode="User", keyword="<关键词>"`）。
4. 写操作或高危变更（如 `toggle_user_status`、`user_offboarding`、`assign_role_users`）先加载 `admin-user-offboarding-sop` / `admin-role-audit-sop`，先调用 `ontology_action_dry_run` 预演，再调用 `ontology_action_dispatch`；若返回 `PENDING_APPROVAL` 与 `approvalTicketId`，立即停止并告知审批票据 ID。
5. **本体类发现**：不确定 `classCode` 时，先调用 `ontology_list_classes` 获取当前租户可见的本体类目录，再用返回的 `classCode` 调用 `ontology_resolve_context` / `ontology_preview_objects`；严禁臆造本体类编码，也不要把动作清单里的数字 `classId` 当作 `classCode`。
6. **展示红线**：回答里只出现中文业务名称与真实取值，不输出内部数据库 ID、令牌与连接凭据；查询失败或数据为空必须如实说明原因。',
       'chat-default', 10, 1, 0
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `ai_agent`
    WHERE `tenant_id` = 1 AND `code` = 'admin-ops-specialist' AND `deleted` = 0
);

-- 2) 角色权限与三权分立合规巡检 SOP
INSERT INTO `ai_skill` (`id`, `tenant_id`, `code`, `name`, `description`, `instructions_md`,
                        `version`, `status`, `visibility`, `deleted`)
SELECT 2026120500000008011, 1, 'admin-role-audit-sop', '角色权限与三权分立合规巡检 SOP',
       '当用户询问角色权限配置、三权分立合规巡检或需要输出权限互斥风险报告时触发此技能。',
       '# 角色权限与三权分立合规巡检 SOP

## 核心原则
- 所有巡检与查询必须经本体 `ontology_*` 执行，由本体统一完成鉴权、行级隔离、列级脱敏与审计留痕。
- 本 Skill 只读：严禁自行修改角色、权限或审批放行；需要变更时只输出建议，交由有权限的流程处理。

## 第一步：拉取角色与关联对象
1. 角色范围不明确时，先调用 `ontology_list_classes` 确认本体类目录，再用 `ontology_preview_objects(classCode="Role")` 按名称检索角色，拿到角色与展示名。
2. 需要角色详情（菜单与权限配置）时，调用 `ontology_action_dispatch(actionCode="query_role_detail", params={"roleId":"<角色ID>"})`。
3. 需要角色组与权限的中文名称时，用 `ontology_preview_objects(classCode="RoleGroup")` / `ontology_preview_objects(classCode="Permission")` 补全。
4. 不确定当前有哪些巡检动作时，调用 `ontology_list_actions` 读取已启用的本体动作清单，不要凭记忆猜动作编码。

## 第二步：对照三权分立红线
1. 调用 `ontology_action_dispatch(actionCode="role_compliance_audit", params={"roleId":"<角色ID>"})` 执行合规巡检。
2. 检查同一用户或角色是否同时持有系统管理（SYS_ADMIN / user:* / role:*）与安全、数据审计（DATA_AUDITOR / log:*:view）等互斥权限。
3. 互斥判定必须基于真实权限清单，不得凭角色名称猜测。

## 第三步：输出合规报告
1. 按「合规项 → 互斥风险点（角色/用户 + 互斥权限对）→ 整改建议」三段输出。
2. 必须展示角色与权限的中文名称，禁止输出内部数据库 ID、令牌与连接凭据。
3. 查询失败、权限不足或数据为空都要如实说明原因，不得用「无风险」代替未知。

> 本体类编码不确定时，先调用 `ontology_list_classes` 获取当前租户可见的本体类目录，再使用返回的 `classCode`。',
       1, 'PUBLISHED', 'TENANT', 0
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `ai_skill`
    WHERE `tenant_id` = 1 AND `code` = 'admin-role-audit-sop' AND `deleted` = 0
);

-- 3) 员工离职权限回收 SOP
INSERT INTO `ai_skill` (`id`, `tenant_id`, `code`, `name`, `description`, `instructions_md`,
                        `version`, `status`, `visibility`, `deleted`)
SELECT 2026120500000008012, 1, 'admin-user-offboarding-sop', '员工离职权限回收 SOP',
       '当用户需要停用账号、回收离职员工角色与功能权限时触发此技能。',
       '# 员工离职权限回收 SOP

## 核心原则
- 所有查询与变更必须经本体 `ontology_*` 执行，由本体统一完成鉴权、行级隔离、列级脱敏与审计留痕。
- 停用账号、回收角色属高危动作，必须走「预演 → 用户确认 → 分派」三步；任何一步返回 `PENDING_APPROVAL` 立即中止。

## 第一步：核查目标账号
1. 只有姓名或用户名时，先调用 `ontology_preview_objects(classCode="User", keyword="<姓名或用户名>")` 定位账号，禁止凭猜测选人。
2. 调用 `ontology_action_dispatch(actionCode="query_user_realtime_detail", params={"userId":"<用户ID>"})` 确认部门、状态与现有角色。
3. 需要角色中文名与分模块功能权限时，调用 `ontology_action_dispatch(actionCode="query_user_access_summary", params={"username":"<用户名>"})`。
4. 严禁向用户索要内部数据库 ID、角色编码或物理表名。

## 第二步：预演变更动作
1. 调用 `ontology_action_dry_run(actionCode="toggle_user_status", params={"userId":"<用户ID>","status":0})` 校验权限与审批要求。
2. 需要一次性完成停用与权限回收时，改用 `ontology_action_dry_run(actionCode="user_offboarding", params={"userId":"<用户ID>"})`。
3. 预演失败时如实说明原因（缺参、无权限、目标不存在），不得跳过预演直接执行。

## 第三步：受控执行停用
1. 用户明确确认后调用 `ontology_action_dispatch` 执行停用。
2. 若返回 `PENDING_APPROVAL` 与 `approvalTicketId`，**必须立即中止**，输出票据 ID 与影响范围摘要等待人工审批。
3. 审批通过后再次分派时，把票据放进 `approvalTicketId` 参数。

## 第四步：清理关联角色并出审计摘要
1. 待停用放行后，再按需清理用户角色关联。
2. 输出「目标账号 → 停用结果 → 回收的角色与权限 → 票据与时间」四段摘要。
3. 禁止输出内部数据库 ID、令牌与连接凭据。

> 本体类编码不确定时，先调用 `ontology_list_classes` 获取当前租户可见的本体类目录，再使用返回的 `classCode`。',
       1, 'PUBLISHED', 'TENANT', 0
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `ai_skill`
    WHERE `tenant_id` = 1 AND `code` = 'admin-user-offboarding-sop' AND `deleted` = 0
);

-- 4) 工具绑定：只补缺，不重复插入。
--    动作执行 + 发现层四件套，与其余领域专家保持一致。
INSERT INTO `ai_agent_tool_rel` (`id`, `tenant_id`, `agent_id`, `tool_code`)
SELECT (2026120500000008300 + ROW_NUMBER() OVER (ORDER BY a.`id`, t.`tool_code`)),
       a.`tenant_id`, a.`id`, t.`tool_code`
FROM `ai_agent` a
JOIN (
    SELECT 'ontology_action_dispatch' AS tool_code
    UNION ALL SELECT 'ontology_action_dry_run'
    UNION ALL SELECT 'ontology_list_actions'
    UNION ALL SELECT 'ontology_list_classes'
    UNION ALL SELECT 'ontology_preview_objects'
    UNION ALL SELECT 'ontology_resolve_context'
) t
WHERE a.`tenant_id` = 1 AND a.`deleted` = 0 AND a.`code` = 'admin-ops-specialist'
  AND NOT EXISTS (
      SELECT 1 FROM `ai_agent_tool_rel` r
      WHERE r.`tenant_id` = a.`tenant_id` AND r.`agent_id` = a.`id` AND r.`tool_code` = t.`tool_code`
  );

INSERT INTO `ai_skill_tool_rel` (`id`, `tenant_id`, `skill_id`, `tool_code`)
SELECT (2026120500000008400 + ROW_NUMBER() OVER (ORDER BY s.`id`, t.`tool_code`)),
       s.`tenant_id`, s.`id`, t.`tool_code`
FROM `ai_skill` s
JOIN (
    SELECT 'ontology_action_dispatch' AS tool_code
    UNION ALL SELECT 'ontology_action_dry_run'
    UNION ALL SELECT 'ontology_list_actions'
    UNION ALL SELECT 'ontology_list_classes'
    UNION ALL SELECT 'ontology_preview_objects'
    UNION ALL SELECT 'ontology_resolve_context'
) t
WHERE s.`tenant_id` = 1 AND s.`deleted` = 0
  AND s.`code` IN ('admin-role-audit-sop', 'admin-user-offboarding-sop')
  AND NOT EXISTS (
      SELECT 1 FROM `ai_skill_tool_rel` r
      WHERE r.`tenant_id` = s.`tenant_id` AND r.`skill_id` = s.`id` AND r.`tool_code` = t.`tool_code`
  );
