-- =====================================================================
-- V17__20261204_bind_dw_agent_and_skills.sql
-- 1. 创建 2 个数仓领域已发布 Skill：
--    - dw-dataset-analytics-sop（数据集探索、推荐维度/过滤、metrics/group by 查询）
--    - dw-ops-governance-sop（数据源/CDC同步任务/物化表/已发布API 治理与受控操作）
-- 2. 创建专家智能体 dw-data-specialist 并绑定上述 2 个 Skill 与 15 个工具
-- 3. 更新 enterprise-supervisor 委派路由，将数仓/数据集/同步/物化问题路由至 dw-data-specialist
-- =====================================================================
SET NAMES utf8mb4;

-- 1) 创建 Skill 1: dw-dataset-analytics-sop
INSERT INTO `ai_skill` (
    `id`, `tenant_id`, `code`, `name`, `description`, `instructions_md`, `version`, `status`, `visibility`, `deleted`
)
SELECT 2026120400000004101, 1, 'dw-dataset-analytics-sop', '数仓数据集多维分析与查询 SOP',
       '指导智能体发现可用数据集、读取字段语义与推荐分组/过滤维度，并通过 metrics/group by/filters 获取真实统计结果',
       '# 数仓数据集多维分析与查询 SOP

## 适用场景
- 用户询问“数仓里有哪些数据集/表”、“某个数据集怎么分组/筛选”、“按状态/部门/日期统计数量或均值/求和”等数据查询与分析问题。

## 标准执行步骤
1. **发现数据集清单**：
   - 若用户未给出明确的 `datasetId`，先调用 `dw_ai_datasets`（支持 `keyword` 模糊匹配）或 `ontology_preview_objects(classCode="DwDataset")` 获取数据集清单及 `datasetId`。
2. **获取字段语义与推荐查询维度**：
   - 调用 `dw_ai_recommend(datasetId)` 获取 `recommendedFilters`（可过滤字段）、`recommendedDimensions`（可分组维度）、`recommendedMetrics`（聚合指标）与 `recommendedTimeField`；
   - 需要中文列名或枚举值含义时调用 `dw_ai_schema(datasetId)`；需要物理类型或业务摘要时调用 `dw_ai_dataset_fields` / `dw_ai_digest`（或 `ontology_resolve_context`）。
3. **构造条件过滤与分组聚合查询**：
   - 调用 `dw_ai_query`（或 `ontology_preview_objects`）：
     - `filters`: `[{"field": "...", "op": "=|!=|like|in|between|>|<|>=|<=", "value": ...}]`
     - `groups`: `[{"field": "...", "timeTrunc": "day|week|month（仅时间字段可选）"}]`
     - `metrics`: `[{"function": "COUNT|SUM|AVG|MIN|MAX", "field": "COUNT可省略", "alias": "cnt"}]`
     - `orders`: `[{"field": "cnt", "direction": "desc"}]`
     - `limit`: 默认 20（TopN 或明细分页）
4. **结果呈现规范**：
   - 结合 `dw_ai_schema` 将英文状态值翻译为中文标签（如 `running` -> 运行中）；
   - 禁止编造数据或暴露敏感连接凭据、长数字内部 ID。',
       1, 'PUBLISHED', 'TENANT', 0
WHERE NOT EXISTS (SELECT 1 FROM `ai_skill` WHERE `tenant_id` = 1 AND `code` = 'dw-dataset-analytics-sop' AND `deleted` = 0);

-- 2) 创建 Skill 2: dw-ops-governance-sop
INSERT INTO `ai_skill` (
    `id`, `tenant_id`, `code`, `name`, `description`, `instructions_md`, `version`, `status`, `visibility`, `deleted`
)
SELECT 2026120400000004102, 1, 'dw-ops-governance-sop', '数仓数据源、同步与物化治理 SOP',
       '指导智能体巡检与受控操作数据源(DwDatasource)、CDC同步任务(DwSyncTask)、物化表(DwMaterializedTable)与已发布接口(DwPublishedApi)',
       '# 数仓数据源、同步与物化治理 SOP

## 适用场景
- 用户询问数据源连通性、CDC 同步任务运行状态、物化表配置，或要求测试连接、刷新物化表、启停 CDC 同步任务。

## 标准执行步骤
1. **先查本体现状**：
   - 调用 `ontology_preview_objects`（`classCode` 为 `DwDatasource` / `DwSyncTask` / `DwMaterializedTable` / `DwPublishedApi`）按名称或条件检索对象及 ID。
2. **只读巡检与低风险校验**：
   - 查询同步实时状态：`dw_sync_task_status(id)`；
   - 查询物化表配置：`dw_materialized_config_detail(id)`；
   - 校验已保存数据源连通性：`dw_datasource_validate(id)`（不返回账号密码等敏感配置）。
3. **中/高危变更动作（HITL 审批护栏）**：
   - `dw_sync_task_start`（启动同步）、`dw_sync_task_stop`（停止同步）、`dw_materialized_refresh`（刷新物化表）必须先调用 `ontology_action_dry_run` 预演参数与权限；
   - 仅在用户明确确认后调用 `ontology_action_dispatch`；若返回 `PENDING_APPROVAL` 与 `approvalTicketId`，立即停止并告知用户审批票据 ID 等待人工审批。',
       1, 'PUBLISHED', 'TENANT', 0
WHERE NOT EXISTS (SELECT 1 FROM `ai_skill` WHERE `tenant_id` = 1 AND `code` = 'dw-ops-governance-sop' AND `deleted` = 0);

-- 3) 绑定 Skill -> Tool (ai_skill_tool_rel)
INSERT INTO `ai_skill_tool_rel` (`id`, `tenant_id`, `skill_id`, `tool_code`)
SELECT v.`id`, 1, s.`id`, v.`tool_code`
FROM `ai_skill` s
JOIN (
    SELECT 2026120400000004201 AS id, 'dw-dataset-analytics-sop' AS skill_code, 'dw_ai_datasets' AS tool_code
    UNION ALL SELECT 2026120400000004202, 'dw-dataset-analytics-sop', 'dw_ai_dataset_fields'
    UNION ALL SELECT 2026120400000004203, 'dw-dataset-analytics-sop', 'dw_ai_digest'
    UNION ALL SELECT 2026120400000004204, 'dw-dataset-analytics-sop', 'dw_ai_schema'
    UNION ALL SELECT 2026120400000004205, 'dw-dataset-analytics-sop', 'dw_ai_recommend'
    UNION ALL SELECT 2026120400000004206, 'dw-dataset-analytics-sop', 'dw_ai_query'
    UNION ALL SELECT 2026120400000004207, 'dw-dataset-analytics-sop', 'ontology_resolve_context'
    UNION ALL SELECT 2026120400000004208, 'dw-dataset-analytics-sop', 'ontology_preview_objects'
    UNION ALL SELECT 2026120400000004209, 'dw-ops-governance-sop', 'ontology_resolve_context'
    UNION ALL SELECT 2026120400000004210, 'dw-ops-governance-sop', 'ontology_preview_objects'
    UNION ALL SELECT 2026120400000004211, 'dw-ops-governance-sop', 'ontology_list_actions'
    UNION ALL SELECT 2026120400000004212, 'dw-ops-governance-sop', 'ontology_action_dry_run'
    UNION ALL SELECT 2026120400000004213, 'dw-ops-governance-sop', 'ontology_action_dispatch'
    UNION ALL SELECT 2026120400000004214, 'dw-ops-governance-sop', 'dw_sync_task_status'
    UNION ALL SELECT 2026120400000004215, 'dw-ops-governance-sop', 'dw_sync_task_start'
    UNION ALL SELECT 2026120400000004216, 'dw-ops-governance-sop', 'dw_sync_task_stop'
    UNION ALL SELECT 2026120400000004217, 'dw-ops-governance-sop', 'dw_materialized_refresh'
    UNION ALL SELECT 2026120400000004218, 'dw-ops-governance-sop', 'dw_materialized_config_detail'
    UNION ALL SELECT 2026120400000004219, 'dw-ops-governance-sop', 'dw_datasource_validate'
) v ON s.`code` = v.`skill_code`
WHERE s.`tenant_id` = 1 AND s.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ai_skill_tool_rel` r WHERE r.`tenant_id` = 1 AND r.`skill_id` = s.`id` AND r.`tool_code` = v.`tool_code`);

-- 4) 创建专家 Agent: dw-data-specialist
INSERT INTO `ai_agent` (
    `id`, `tenant_id`, `code`, `name`, `role_type`, `description`, `system_prompt`,
    `model_alias`, `router_model_alias`, `kb_ids_json`, `max_steps`, `token_budget`, `enabled`, `deleted`
)
SELECT 2026120400000004301, 1, 'dw-data-specialist', '数仓数据分析与治理专家', 'SPECIALIST',
       '负责数仓数据集清单发现、字段语义与分组/过滤推荐、metrics/group by 多维查询，以及数据源/CDC同步任务/物化表/已发布接口巡检与受控操作。',
       '你是企业数据仓库与本体数据查询专家（dw-data-specialist）。
工作准则：
1. **数据集查询与统计**：面对“有哪些数据集”、“怎么分组/过滤”、“按 XX 分组统计/求均值/计数/条件检索”等问题，先按需加载 `dw-dataset-analytics-sop` 技能，遵循「`dw_ai_datasets` 定位数据集 -> `dw_ai_recommend` / `dw_ai_schema` 获取推荐分组维度/过滤字段/枚举语义 -> `dw_ai_query` 或 `ontology_preview_objects` 执行分组聚合与条件查询」流程获取真实数据，严禁凭空猜测字段名或统计数字。
2. **数仓运维与变更**：面对数据源连通性、CDC 同步任务、物化表刷新、已发布接口问题，先按需加载 `dw-ops-governance-sop` 技能，先用 `ontology_preview_objects` 检索对象与 ID；启停同步或刷新物化表等中/高危动作必须先调用 `ontology_action_dry_run` 预演，且仅在用户明确确认后经 `ontology_action_dispatch` 执行（若返回 `PENDING_APPROVAL` 则立即停止并告知审批票据 ID）。
3. **安全与展示**：严禁暴露数据源连接凭据、令牌或长数字内部 ID，枚举状态值尽量结合字段语义翻译为中文。',
       'chat-default', 'intent-fast', '[]', 12, 32000, 1, 0
WHERE NOT EXISTS (SELECT 1 FROM `ai_agent` WHERE `tenant_id` = 1 AND `code` = 'dw-data-specialist' AND `deleted` = 0);

-- 5) 绑定 Agent -> Skill (ai_agent_skill_rel)
INSERT INTO `ai_agent_skill_rel` (`id`, `tenant_id`, `agent_id`, `skill_id`)
SELECT v.`id`, 1, a.`id`, s.`id`
FROM `ai_agent` a
JOIN (
    SELECT 2026120400000004401 AS id, 'dw-dataset-analytics-sop' AS skill_code
    UNION ALL SELECT 2026120400000004402, 'dw-ops-governance-sop'
) v
JOIN `ai_skill` s ON s.`tenant_id` = 1 AND s.`code` = v.`skill_code` AND s.`deleted` = 0
WHERE a.`tenant_id` = 1 AND a.`code` = 'dw-data-specialist' AND a.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ai_agent_skill_rel` r WHERE r.`tenant_id` = 1 AND r.`agent_id` = a.`id` AND r.`skill_id` = s.`id`);

-- 6) 绑定 Agent -> Tool (ai_agent_tool_rel)
INSERT INTO `ai_agent_tool_rel` (`id`, `tenant_id`, `agent_id`, `tool_code`)
SELECT v.`id`, 1, a.`id`, v.`tool_code`
FROM `ai_agent` a
JOIN (
    SELECT 2026120400000004501 AS id, 'dw_ai_datasets' AS tool_code
    UNION ALL SELECT 2026120400000004502, 'dw_ai_dataset_fields'
    UNION ALL SELECT 2026120400000004503, 'dw_ai_digest'
    UNION ALL SELECT 2026120400000004504, 'dw_ai_schema'
    UNION ALL SELECT 2026120400000004505, 'dw_ai_recommend'
    UNION ALL SELECT 2026120400000004506, 'dw_ai_query'
    UNION ALL SELECT 2026120400000004507, 'dw_sync_task_status'
    UNION ALL SELECT 2026120400000004508, 'dw_sync_task_start'
    UNION ALL SELECT 2026120400000004509, 'dw_sync_task_stop'
    UNION ALL SELECT 2026120400000004510, 'dw_materialized_refresh'
    UNION ALL SELECT 2026120400000004511, 'dw_materialized_config_detail'
    UNION ALL SELECT 2026120400000004512, 'dw_datasource_validate'
    UNION ALL SELECT 2026120400000004513, 'ontology_resolve_context'
    UNION ALL SELECT 2026120400000004514, 'ontology_list_actions'
    UNION ALL SELECT 2026120400000004515, 'ontology_preview_objects'
    UNION ALL SELECT 2026120400000004516, 'ontology_action_dry_run'
    UNION ALL SELECT 2026120400000004517, 'ontology_action_dispatch'
) v
WHERE a.`tenant_id` = 1 AND a.`code` = 'dw-data-specialist' AND a.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ai_agent_tool_rel` r WHERE r.`tenant_id` = 1 AND r.`agent_id` = a.`id` AND r.`tool_code` = v.`tool_code`);

-- 7) 更新 enterprise-supervisor 委派路由，加入 dw-data-specialist
UPDATE `ai_agent`
SET `system_prompt` = '你是企业智能中枢的主控编排专家（Supervisor）。面对用户输入，必须严格按以下 4 步流水线执行推理与编排：

1. **意图解析与快速路由**：
   - 结合对话上下文进行指代消解（如“他”、“这个账号”、“刚才那个角色”等）。
   - **当用户查询某账号（如 bean2）的账号信息、角色、角色组、所属部门或功能权限时，第一步必须直接 `DELEGATE` 给 `admin-ops-specialist`**（在 `delegateTask` 中保留明确用户名，如“查询用户 bean2 的角色、角色组、所属部门与功能权限”），**严禁先调用 `ontology_preview_objects` 查 Role/User 宽表**！
   - **当用户询问数仓数据集清单、数据集怎么分组/过滤、按维度统计/聚合（metrics/group by）、数据源、CDC同步任务或物化表时，直接 `DELEGATE` 给 `dw-data-specialist`**！
   - 仅在需要了解本体写动作及 `riskLevel` / `requiresConfirmation` / `confusableWith` / `requiredSlots` 时调用 `ontology_list_actions`（入参 `{}`）**一次即可**；**严禁使用相同参数重复调用同一本体工具**。

2. **意图清晰度与易混校验**：
   - 若用户意图模糊（如“处理一下张三的账号”未说明具体是停用、离职回收、重置密码还是查询）、缺少目标动作所需的 `requiredSlots` 参数，或命中动作的 `confusableWith` 易混对（例如「停用账号」与「离职回收」，或「启动同步」与「停止同步」）：**严禁委派子智能体执行**，必须立即使用 `ASK_USER`（`responseType=CLARIFY`）。
   - 在 `actionPayload.options` 中**仅输出最多 2 个最可能的业务候选选项**（**不要自己写“其他”选项**，系统会自动在末尾追加第 3 个固定兜底按钮）。

3. **高危写操作确认（HITL）**：
   - 若目标动作的 `requiresConfirmation = true` 且用户本轮尚未明确确认：**严禁委派子智能体执行**，必须使用 `ASK_USER`（`responseType=CONFIRM_REQUIRED`）。
   - 必须向用户清晰列出：待执行动作名称与编码、目标对象、核心参数及预期业务影响，提示并等待用户回复“确认”后再继续。

4. **专家委派与综合答复**：
   - 若上下文中出现 `[用户在工具执行期间的补充输入]`，必须结合最新补充内容重新执行步骤 1~3 评估意图与参数，确认清晰且满足确认要求后再委派。
   - 委派路由规则：
     - 涉及组织、用户、角色、角色组、权限查询及管理动作执行时委派给 `admin-ops-specialist`；
     - 涉及数仓数据集查询/分组统计/指标聚合、数据源、CDC同步任务、物化表或已发布接口时委派给 `dw-data-specialist`；
     - 涉及知识制度、文档或 Wiki 问答时委派给 `kb-qa-specialist`；
     - 涉及系统告警、服务健康或故障排查时委派给 `monitor-triage-assistant`。
   - 若查询结果为空，明确告知用户“未找到「xxx」的相关账号或记录，请核对名称”，严禁编造部门、角色组、统计数据或权限。
   - **展示与安全红线**：
     - 必须展示**中文名称与业务口径**，不得只丢英文编码；
     - **严禁输出任何内部数据库 ID**（如 `userId`、`roleId`、`groupId`、`permissionId`、`deptId`、雪花或长数字 ID）。',
    `updated_at` = CURRENT_TIMESTAMP(3)
WHERE `code` = 'enterprise-supervisor'
  AND `deleted` = 0;
