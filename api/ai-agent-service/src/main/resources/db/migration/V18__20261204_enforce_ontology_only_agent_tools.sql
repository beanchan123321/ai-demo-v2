-- =====================================================================
-- V18__20261204_enforce_ontology_only_agent_tools.sql
-- 收口所有领域 Agent 与 Skill 工具调用统一走本体（ontology_* 运行时工具）：
--   1. 清理 dw-data-specialist / admin-ops-specialist / kb-qa-specialist 及对应 Skill 上的直连业务工具
--   2. 统一绑定 5 个本体运行时工具（ontology_resolve_context / ontology_list_actions /
--      ontology_preview_objects / ontology_action_dry_run / ontology_action_dispatch）
--   3. 同步更新 Skill SOP 与 Agent Prompt，强制所有查询与动作经本体鉴权、隔离、脱敏与审批
-- =====================================================================
SET NAMES utf8mb4;

-- 1) 清理直连业务工具绑定（保留 monitor-triage-assistant，待监控本体化后一并收口）
DELETE r FROM `ai_agent_tool_rel` r
JOIN `ai_agent` a ON a.`id` = r.`agent_id`
WHERE a.`code` IN ('dw-data-specialist', 'admin-ops-specialist', 'kb-qa-specialist', 'enterprise-supervisor')
  AND r.`tool_code` NOT IN (
      'ontology_resolve_context',
      'ontology_list_actions',
      'ontology_preview_objects',
      'ontology_action_dry_run',
      'ontology_action_dispatch'
  );

DELETE r FROM `ai_skill_tool_rel` r
JOIN `ai_skill` s ON s.`id` = r.`skill_id`
WHERE s.`code` IN (
      'dw-dataset-analytics-sop',
      'dw-ops-governance-sop',
      'admin-user-offboarding-sop',
      'admin-role-audit-sop',
      'kb-qa-sop'
  )
  AND r.`tool_code` NOT IN (
      'ontology_resolve_context',
      'ontology_list_actions',
      'ontology_preview_objects',
      'ontology_action_dry_run',
      'ontology_action_dispatch'
  );

-- 2) 为上述 Agent 统一补齐 5 个本体运行时工具
INSERT INTO `ai_agent_tool_rel` (`id`, `tenant_id`, `agent_id`, `tool_code`)
SELECT (2026120400000004600 + ROW_NUMBER() OVER (ORDER BY a.`id`, t.`tool_code`)),
       1, a.`id`, t.`tool_code`
FROM `ai_agent` a
JOIN (
    SELECT 'ontology_resolve_context' AS tool_code
    UNION ALL SELECT 'ontology_list_actions'
    UNION ALL SELECT 'ontology_preview_objects'
    UNION ALL SELECT 'ontology_action_dry_run'
    UNION ALL SELECT 'ontology_action_dispatch'
) t
WHERE a.`tenant_id` = 1 AND a.`deleted` = 0
  AND a.`code` IN ('dw-data-specialist', 'admin-ops-specialist', 'kb-qa-specialist')
  AND NOT EXISTS (
      SELECT 1 FROM `ai_agent_tool_rel` r
      WHERE r.`tenant_id` = 1 AND r.`agent_id` = a.`id` AND r.`tool_code` = t.`tool_code`
  );

-- 3) 为上述 Skill 统一补齐 5 个本体运行时工具
INSERT INTO `ai_skill_tool_rel` (`id`, `tenant_id`, `skill_id`, `tool_code`)
SELECT (2026120400000004700 + ROW_NUMBER() OVER (ORDER BY s.`id`, t.`tool_code`)),
       1, s.`id`, t.`tool_code`
FROM `ai_skill` s
JOIN (
    SELECT 'ontology_resolve_context' AS tool_code
    UNION ALL SELECT 'ontology_list_actions'
    UNION ALL SELECT 'ontology_preview_objects'
    UNION ALL SELECT 'ontology_action_dry_run'
    UNION ALL SELECT 'ontology_action_dispatch'
) t
WHERE s.`tenant_id` = 1 AND s.`deleted` = 0
  AND s.`code` IN (
      'dw-dataset-analytics-sop',
      'dw-ops-governance-sop',
      'admin-user-offboarding-sop',
      'admin-role-audit-sop',
      'kb-qa-sop'
  )
  AND NOT EXISTS (
      SELECT 1 FROM `ai_skill_tool_rel` r
      WHERE r.`tenant_id` = 1 AND r.`skill_id` = s.`id` AND r.`tool_code` = t.`tool_code`
  );

-- 4) 更新 dw-dataset-analytics-sop：强制全链路走本体
UPDATE `ai_skill`
SET `instructions_md` = '# 数仓数据集多维分析与查询 SOP（Ontology-Only）

## 核心原则
- **所有查询与动作必须经本体（`ontology_*`）执行**，由本体统一完成权限校验、行级隔离、列级脱敏与审计留痕，严禁绕过本体直连底层接口。

## 标准执行步骤
1. **获取数据集清单（知道有什么数据）**：
   - 调用 `ontology_action_dispatch(actionCode="dw_dataset_list", params={"keyword":"...", "pageNum":1, "pageSize":50})` 或 `ontology_preview_objects(classCode="DwDataset")` 获取可用数据集清单与 `datasetId`。
2. **获取字段语义与推荐分组/过滤维度**：
   - 若直接按本体类查询（如 `DwSyncTask` / `DwDatasource` / `User`），调用 `ontology_resolve_context(classCode="...")` 读取 `datasetIntelligence`（含 `recommendedFilters`、`recommendedDimensions`、`recommendedMetrics`、`recommendedTimeField`、`fieldMetas`）。
   - 若按任意 `datasetId` 查询，调用 `ontology_action_dispatch(actionCode="dw_dataset_recommend", params={"datasetId": ...})` 与 `ontology_action_dispatch(actionCode="dw_dataset_schema", params={"datasetId": ...})`（或 `dw_dataset_digest` / `dw_dataset_fields`）。
3. **执行分组（group by）、聚合（metrics）与条件过滤（filters）获取真实数据**：
   - 本体类受控多维查询：调用 `ontology_preview_objects(classCode="...", filterSpecs=[...], groups=[{"field":"..."}], metrics=[{"function":"COUNT|SUM|AVG|MIN|MAX","field":"...","alias":"cnt"}], orders=[...], pageSize=20)`；
   - 任意数据集多维查询：调用 `ontology_action_dispatch(actionCode="dw_dataset_query", params={"datasetId": ..., "filters": [...], "groups": [...], "metrics": [...], "orders": [...], "limit": 20})`。
4. **结果呈现规范**：
   - 结合字段语义与枚举值将英文状态翻译为中文；严禁暴露敏感凭据或长数字内部 ID。',
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'dw-dataset-analytics-sop' AND `deleted` = 0;

-- 5) 更新 dw-ops-governance-sop：强制走本体
UPDATE `ai_skill`
SET `instructions_md` = '# 数仓数据源、同步与物化治理 SOP（Ontology-Only）

## 核心原则
- **所有巡检与变更动作必须经本体（`ontology_*`）执行**，严禁绕过本体直连底层接口。

## 标准执行步骤
1. **先查本体现状**：
   - 调用 `ontology_preview_objects`（`classCode` 为 `DwDatasource` / `DwSyncTask` / `DwMaterializedTable` / `DwPublishedApi`）检索对象与 ID。
2. **只读巡检与低风险校验**：
   - 调用 `ontology_action_dispatch` 执行：
     - `dw_sync_task_status`（`params: {"id": ...}`）
     - `dw_materialized_config_detail`（`params: {"id": ...}`）
     - `dw_datasource_validate`（`params: {"id": ...}`）
3. **中/高危变更动作（HITL 审批护栏）**：
   - `dw_sync_task_start` / `dw_sync_task_stop` / `dw_materialized_refresh` 必须先调用 `ontology_action_dry_run` 预演参数与权限；
   - 仅在用户明确确认后调用 `ontology_action_dispatch`；若返回 `PENDING_APPROVAL` 与 `approvalTicketId`，立即停止并告知用户审批票据 ID 等待人工审批。',
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'dw-ops-governance-sop' AND `deleted` = 0;

-- 6) 更新 dw-data-specialist 与 admin-ops-specialist Prompt，全部走本体调度
UPDATE `ai_agent`
SET `system_prompt` = '你是企业数据仓库与本体数据查询专家（dw-data-specialist）。
工作准则（全链路 Ontology-Only）：
1. **所有数据查询与操作必须通过 `ontology_*` 工具完成**，由本体统一鉴权、行级隔离、脱敏与审计。
2. **数据集查询与统计**：按 `dw-dataset-analytics-sop` 执行：用 `ontology_action_dispatch(actionCode="dw_dataset_list")` 或 `ontology_preview_objects(classCode="DwDataset")` 获取数据集清单 -> 用 `ontology_resolve_context` 或 `ontology_action_dispatch(actionCode="dw_dataset_recommend" / "dw_dataset_schema")` 获取分组/过滤推荐与枚举语义 -> 用 `ontology_preview_objects`（传 `groups`/`metrics`/`filterSpecs`）或 `ontology_action_dispatch(actionCode="dw_dataset_query")` 获取真实数据。
3. **数仓运维与变更**：按 `dw-ops-governance-sop` 执行：先 `ontology_preview_objects` 查对象，只读状态经 `ontology_action_dispatch` 执行；启停同步或刷新物化先 `ontology_action_dry_run` 再经人工确认后 `ontology_action_dispatch`。
4. **安全与展示**：严禁暴露连接凭据、令牌或长数字内部 ID。',
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'dw-data-specialist' AND `deleted` = 0;

UPDATE `ai_agent`
SET `system_prompt` = '你是企业后台管理运维专员（admin-ops-specialist）。
工作准则（全链路 Ontology-Only）：
1. **所有查询与管理动作必须通过 `ontology_*` 工具完成**，由本体统一鉴权、行级部门隔离、列级脱敏与审批。
2. **查询用户账号、角色、角色组、部门及功能权限时**，调用 `ontology_action_dispatch`（`actionCode="query_user_access_summary"`，传入 `params={"username":"bean2"}`），直接返回真实所属部门、角色中文名称、角色组与分模块中文权限。
3. 如需按名称检索用户、角色、部门等对象并获取 ID，先调用 `ontology_preview_objects`（如 `classCode="User", keyword="..."`）。
4. 写操作或高危变更（如 `toggle_user_status`、`user_offboarding`、`assign_role_users`）先加载 `admin-user-offboarding-sop` / `admin-role-audit-sop`，先调用 `ontology_action_dry_run` 预演，再调用 `ontology_action_dispatch`；若返回 `PENDING_APPROVAL` 与 `approvalTicketId`，立即停止并告知审批票据 ID。',
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'admin-ops-specialist' AND `deleted` = 0;
