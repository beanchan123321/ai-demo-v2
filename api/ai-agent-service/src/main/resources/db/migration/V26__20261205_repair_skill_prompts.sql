-- =====================================================================
-- V26__20261205_repair_skill_prompts.sql
-- B6-7（G10 / G11）：Skill 提示词数据修复。
--
-- 背景：早期迁移脚本里用了 SQL 字符串转义写法，`\a` 被 MySQL 解释成 BEL(0x07)、
-- `\r` 被解释成 CR(0x0D)，把紧随其后的字母一起吞掉，出现 `dmin_role_list`、
-- `ole:*`、`pprovalTicketId` 这类残词；另有 3 个 Skill 仍以裸工具名调用 V19 已停用的
-- 直连业务工具，1 个 Skill 引用了已停用的 ontology_class_list。
--
-- 处理原则：
--   1. 不做机械删除控制字符——那只会留下残词。按原文语义把被吞掉的字母补回去，
--      再以完整干净文本重写 instructions_md。
--   2. 已停用的直连业务工具统一改写为本体统一入口：
--      查询/巡检 -> ontology_action_dispatch(actionCode=...)，
--      发现层   -> ontology_list_classes / ontology_list_actions / ontology_preview_objects。
--   3. 提示词全文内联在本脚本，不依赖运行时拼接，保证同一版本在任何环境得到同一份文本。
-- =====================================================================
SET NAMES utf8mb4;

-- 1) 角色权限与三权分立合规巡检 SOP
--    修复：BEL 吞掉的 admin_role_list / admin_role_detail，CR 吞掉的 role:*；
--    并把两个已停用工具改写为 query_role_detail / role_compliance_audit 本体动作。
UPDATE `ai_skill`
SET `instructions_md` = '# 角色权限与三权分立合规巡检 SOP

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
    `version` = `version` + 1,
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'admin-role-audit-sop' AND `deleted` = 0;

-- 2) 员工离职权限回收 SOP
--    修复：BEL 吞掉的 admin_user_detail / approvalTicketId；
--    并把 admin_user_detail 改写为 query_user_realtime_detail 本体动作。
UPDATE `ai_skill`
SET `instructions_md` = '# 员工离职权限回收 SOP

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
    `version` = `version` + 1,
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'admin-user-offboarding-sop' AND `deleted` = 0;

-- 3) 企业知识严谨问答 SOP
--    修复：kb_wiki_lookup / kb_hybrid_search / kb_wiki_resynthesize 三个直连工具已在 V19 停用，
--    改为同名的本体动作，经 ontology_action_dispatch 调用。
UPDATE `ai_skill`
SET `instructions_md` = '# 企业知识严谨问答 SOP

## 核心原则
- 所有检索必须经本体 `ontology_action_dispatch` 执行，由本体统一完成鉴权、空间隔离与审计留痕。
- 回答必须有证据；没有命中证据就如实说明没有，严禁臆测或补造条款。

## 检索步骤
1. **优先查 Wiki 词条**：调用 `ontology_action_dispatch(actionCode="kb_wiki_lookup", params={"keyword":"<问题关键词>","pageSize":5})` 检索已审批的结构化词条，确认标准口径。
2. **混合检索补充细节**：需要原文细节或指定知识空间时，调用 `ontology_action_dispatch(actionCode="kb_hybrid_search", params={"kbId":<知识库ID>,"query":"<问题>","topK":5})` 获取切片证据。
3. **不确定可见知识空间时**：先调用 `ontology_preview_objects(classCode="KnowledgeBase")` 查看可访问的知识库，再执行检索；不要向用户索要内部 ID。
4. **不确定动作编码时**：调用 `ontology_list_actions` 读取已启用动作清单，不要凭记忆猜编码。

## 回答规范
1. 必须基于检索证据作答，并标注引用来源（文档标题 + 词条名）。
2. 若未命中明确证据，如实告知「知识库暂未收录相关内容」，并说明检索范围。
3. 检索失败（权限不足、空间不存在、服务异常）要如实说明失败原因，不得包装成「请补充信息」。

## 写操作护栏
1. 需要重合成词条时，先调用 `ontology_action_dry_run(actionCode="kb_wiki_resynthesize", params={"wikiId":"<词条ID>"})` 预演。
2. 向用户说明原因并取得明确确认后，再调用 `ontology_action_dispatch` 执行。
3. 返回 `PENDING_APPROVAL` 时立即停止，输出 `approvalTicketId` 等待人工审批。

> 本体类编码不确定时，先调用 `ontology_list_classes` 获取当前租户可见的本体类目录，再使用返回的 `classCode`。',
    `version` = `version` + 1,
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'kb-qa-sop' AND `deleted` = 0;

-- 4) 数仓数据集分析与取数 SOP
--    修复：`dw_dataset_recommend` 直连工具已停用，改写为同名本体动作。
UPDATE `ai_skill`
SET `instructions_md` = REPLACE(
        `instructions_md`,
        '缺失时先调用 `dw_dataset_recommend` 获取。',
        '缺失时先调用 `ontology_action_dispatch(actionCode="dw_dataset_recommend", params={"datasetId":"<datasetId>"})` 获取。'
    ),
    `version` = `version` + 1,
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'dw-dataset-analytics-sop' AND `deleted` = 0
  AND `instructions_md` LIKE '%缺失时先调用 `dw_dataset_recommend` 获取。%';

-- 5) 监控告警排障 SOP
--    修复：ontology_class_list 已在 V6/V19 停用，改为 ontology_list_classes + ontology_preview_objects。
UPDATE `ai_skill`
SET `instructions_md` = '# 监控告警排障 SOP

## 核心原则
- 告警现场优先取真实数据，结论必须能追溯到证据。
- 涉及本体对象时统一经 `ontology_*` 读取，不绕过本体直连业务接口。

## 执行步骤
1. **拉取告警现场**：调用 `monitor_alert_query` 检索近期相关告警事件，可用 `keyword` 与 `alertLevel`（INFO/WARN/CRITICAL）过滤。
2. **对照本体**：需要梳理实体关联时，先调用 `ontology_list_classes` 确认可用本体类，再用 `ontology_preview_objects(classCode="<类编码>")` 查看对象；不确定类编码时不要臆造。
3. **补充知识**：需要排障手册或历史处置经验时，按 `kb-qa-sop` 的检索口径获取证据。
4. **输出排障结论**：按「现象摘要 → 根因推测 → 止血建议」三段输出，优先给出可执行的核查步骤。

## 边界
1. 告警查询失败或无数据时如实说明，不得编造告警条目。
2. 不得输出内部数据库 ID、令牌与连接凭据。',
    `version` = `version` + 1,
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'monitor-triage-sop' AND `deleted` = 0;

-- 6) 绑定修正：monitor-triage-sop / monitor-triage-assistant 不再引用已停用的 ontology_class_list，
--    改为绑定启用中的本体发现工具。绑定口径按「主体已绑定 monitor_alert_query」判定，不枚举编码。
DELETE r FROM `ai_skill_tool_rel` r
JOIN `ai_skill` s ON s.`id` = r.`skill_id`
LEFT JOIN `ai_tool_registry` t ON t.`code` = r.`tool_code`
WHERE s.`tenant_id` = 1 AND s.`deleted` = 0
  AND (t.`code` IS NULL OR t.`enabled` = 0);

DELETE r FROM `ai_agent_tool_rel` r
JOIN `ai_agent` a ON a.`id` = r.`agent_id`
LEFT JOIN `ai_tool_registry` t ON t.`code` = r.`tool_code`
WHERE a.`tenant_id` = 1 AND a.`deleted` = 0
  AND (t.`code` IS NULL OR t.`enabled` = 0);

INSERT INTO `ai_skill_tool_rel` (`id`, `tenant_id`, `skill_id`, `tool_code`)
SELECT (2026120500000006000 + ROW_NUMBER() OVER (ORDER BY s.`id`, t.`tool_code`)),
       s.`tenant_id`, s.`id`, t.`tool_code`
FROM `ai_skill` s
JOIN `ai_skill_tool_rel` base ON base.`skill_id` = s.`id` AND base.`tenant_id` = s.`tenant_id`
     AND base.`tool_code` = 'monitor_alert_query'
JOIN (
    SELECT 'ontology_list_classes' AS tool_code
    UNION ALL SELECT 'ontology_list_actions'
    UNION ALL SELECT 'ontology_preview_objects'
    UNION ALL SELECT 'ontology_resolve_context'
) t
WHERE s.`tenant_id` = 1 AND s.`deleted` = 0
  AND NOT EXISTS (
      SELECT 1 FROM `ai_skill_tool_rel` r
      WHERE r.`tenant_id` = s.`tenant_id` AND r.`skill_id` = s.`id` AND r.`tool_code` = t.`tool_code`
  );

INSERT INTO `ai_agent_tool_rel` (`id`, `tenant_id`, `agent_id`, `tool_code`)
SELECT (2026120500000006100 + ROW_NUMBER() OVER (ORDER BY a.`id`, t.`tool_code`)),
       a.`tenant_id`, a.`id`, t.`tool_code`
FROM `ai_agent` a
JOIN `ai_agent_tool_rel` base ON base.`agent_id` = a.`id` AND base.`tenant_id` = a.`tenant_id`
     AND base.`tool_code` = 'monitor_alert_query'
JOIN (
    SELECT 'ontology_list_classes' AS tool_code
    UNION ALL SELECT 'ontology_list_actions'
    UNION ALL SELECT 'ontology_preview_objects'
    UNION ALL SELECT 'ontology_resolve_context'
) t
WHERE a.`tenant_id` = 1 AND a.`deleted` = 0
  AND NOT EXISTS (
      SELECT 1 FROM `ai_agent_tool_rel` r
      WHERE r.`tenant_id` = a.`tenant_id` AND r.`agent_id` = a.`id` AND r.`tool_code` = t.`tool_code`
  );
