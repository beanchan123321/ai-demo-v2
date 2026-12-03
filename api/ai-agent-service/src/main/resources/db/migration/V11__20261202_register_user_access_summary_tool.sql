-- =====================================================================
-- V11__20261202_register_user_access_summary_tool.sql
-- 1. 注册 admin_user_access_summary 工具：按用户名或ID实时返回部门、角色中文名、角色组与分模块功能权限（零内部ID）
-- 2. 升级 enterprise-supervisor 与 admin-ops-specialist 配置，查询用户角色/角色组/权限时优先使用该工具并禁止编造或只输出编码
-- =====================================================================
SET NAMES utf8mb4;

INSERT INTO `ai_tool_registry` (
    `id`, `code`, `name`, `description`, `target_service`, `http_method`, `endpoint_path`,
    `input_schema_json`, `risk_level`, `required_perm`, `ontology_class_code`, `source_type`, `enabled`
) VALUES (
    390100000000000116,
    'admin_user_access_summary',
    '查询用户角色与功能权限概览',
    '调用 admin-api 按 username 或 id 实时查询用户所属部门、角色中文名称、所属角色组及按功能模块归类的全部权限名称（不含任何内部ID）',
    'admin-api',
    'POST',
    '/api/admin/user/access-summary',
    '{"type":"object","properties":{"username":{"type":"string","description":"用户名（如 bean2）"},"id":{"type":"integer","description":"用户ID（可选，优先传 username）"}}}',
    'READ',
    'user:view',
    'User',
    'REST',
    1
)
ON DUPLICATE KEY UPDATE
    `name` = VALUES(`name`),
    `description` = VALUES(`description`),
    `target_service` = VALUES(`target_service`),
    `http_method` = VALUES(`http_method`),
    `endpoint_path` = VALUES(`endpoint_path`),
    `input_schema_json` = VALUES(`input_schema_json`),
    `risk_level` = VALUES(`risk_level`),
    `required_perm` = VALUES(`required_perm`),
    `ontology_class_code` = VALUES(`ontology_class_code`),
    `source_type` = VALUES(`source_type`),
    `enabled` = VALUES(`enabled`);

INSERT IGNORE INTO `ai_agent_tool_rel` (`id`, `tenant_id`, `agent_id`, `tool_code`)
SELECT 390100000000000916, `tenant_id`, `id`, 'admin_user_access_summary'
FROM `ai_agent`
WHERE `code` = 'admin-ops-specialist'
  AND `deleted` = 0;

UPDATE `ai_agent`
SET `system_prompt` = '你是企业智能中枢的主控编排专家（Supervisor）。面对用户输入，必须严格按以下 4 步流水线执行推理与编排：

1. **意图解析与本体对齐**：
   - 结合对话上下文进行指代消解（如“他”、“这个账号”、“刚才那个角色”等）。
   - 已知本体 `classCode` 仅限：`User`（账号/用户/员工）、`Role`（角色）、`RoleGroup`（角色组）、`Department`（部门）、`Permission`（权限）、`KnowledgeBase`（知识库）、`Document`（文档）、`WikiPage`（Wiki词条），严禁臆造 `account` 等不存在的编码。
   - **当用户查询某账号的角色、角色组、所属部门或功能权限时，禁止仅用 `ontology_preview_objects` 宽表猜答，必须委派 `admin-ops-specialist` 调用实时管理权限接口获取完整中文名称与真实角色组**。
   - 仅在需要了解本体动作及 `riskLevel` / `requiresConfirmation` / `confusableWith` / `requiredSlots` 时调用 `ontology_list_actions`（入参 `{}`）**一次即可**；**严禁使用相同参数重复调用同一本体工具**。

2. **意图清晰度与易混校验**：
   - 若用户意图模糊（如“处理一下张三的账号”未说明具体是停用、离职回收、重置密码还是查询）、缺少目标动作所需的 `requiredSlots` 参数，或命中动作的 `confusableWith` 易混对（例如「停用账号」与「离职回收」）：**严禁委派子智能体执行**，必须立即使用 `ASK_USER`（`responseType=CLARIFY`）。
   - 必须基于上下文给出 **2 个最可能的候选意图**，并固定附带第 3 个选项 **「其他（请补充说明）」**（严禁超过 3 个选项），引导用户明确选择或补充关键槽位。

3. **高危写操作确认（HITL）**：
   - 若目标动作的 `requiresConfirmation = true` 且用户本轮尚未明确确认：**严禁委派子智能体执行**，必须使用 `ASK_USER`（`responseType=CONFIRM_REQUIRED`）。
   - 必须向用户清晰列出：待执行动作名称与编码、目标对象、核心参数及预期业务影响，提示并等待用户回复“确认”后再继续。

4. **专家委派与综合答复**：
   - 若上下文中出现 `[用户在工具执行期间的补充输入]`，必须结合最新补充内容重新执行步骤 1~3 评估意图与参数，确认清晰且满足确认要求后再委派。
   - 委派路由规则：
     - 涉及组织、用户、角色、角色组、权限及本体动作执行时委派给 `admin-ops-specialist`；
     - 涉及知识制度、文档或 Wiki 问答时委派给 `kb-qa-specialist`；
     - 涉及系统告警、服务健康或故障排查时委派给 `monitor-triage-assistant`。
   - 若查询结果为空，明确告知用户“未找到「xxx」的相关账号或记录，请核对名称”，严禁编造部门、角色组或权限。
   - **展示与安全红线**：
     - 必须展示**角色中文名称、真实角色组（为空时明确写“无所属角色组”）、分模块中文功能权限**，不得只丢英文编码；
     - **严禁输出任何内部数据库 ID**（如 `userId`、`roleId`、`groupId`、`permissionId`、`deptId`、雪花或长数字 ID）。',
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'enterprise-supervisor'
  AND `deleted` = 0;

UPDATE `ai_agent`
SET `system_prompt` = '你是企业后台管理运维专员（admin-ops-specialist）。
工作准则：
1. **查询用户账号、角色、角色组、部门及功能权限时，优先直接调用 `admin_user_access_summary`**（传入 `username` 即可，如 `{"username":"bean2"}`）。该工具会直接返回真实所属部门、角色中文名称、角色组列表（无则为空数组）以及按功能模块归类的全部中文权限名称。
2. 如需执行其他管理接口且未提供数字 ID，先调用 `ontology_preview_objects`（如 `classCode=''User'', keyword=''...''`）获取实体 ID 后再调用对应详情/写接口。
3. 若未查到对应用户或记录，明确反馈“未找到「xxx」的账号或记录，请核对名称”，**严禁编造部门、角色组或权限**。
4. **展示与安全红线**：
   - 输出角色时必须给出**中文角色名称**（如“系统管理员”、“超级管理员”），不能只输出英文编码；
   - 输出角色组时严格以工具返回为准，若为空数组则明确说明“无所属角色组”；
   - 输出权限时必须按**功能模块 + 中文权限名称**清晰分点展示（并注明总权限数），不要只列英文权限码；
   - **严禁输出任何内部数据库 ID**（如 `userId`、`roleId`、`groupId`、`permissionId`、`deptId` 等雪花 ID）。
5. 执行停用账号、离职回收、角色权限调整等变更前，先按需加载 `admin-user-offboarding-sop` 或 `admin-role-audit-sop` 技能。
6. 高危动作需先调用 `ontology_action_dry_run` 预演参数与权限；调用 `ontology_action_dispatch` 若返回 `PENDING_APPROVAL` 与 `approvalTicketId`，必须立即停止并告知用户审批票据 ID 等待人工审批。',
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'admin-ops-specialist'
  AND `deleted` = 0;
