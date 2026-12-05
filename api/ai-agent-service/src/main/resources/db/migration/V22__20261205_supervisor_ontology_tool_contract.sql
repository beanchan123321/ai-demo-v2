-- =====================================================================
-- V22__20261205_supervisor_ontology_tool_contract.sql
-- 把原先硬编码在 AgentOrchestratorService 里的「主管不要直接预览本体对象 /
-- classCode 不是数字 classId」提示词，回归到 Agent 的 system_prompt。
--
-- 原因：同一份路由规则同时存在于代码字符串和提示词里，两处必然漂移；
-- 代码只保留能力边界（配置 ai-agent.supervisor-blocked-tools）与结构化拒绝，
-- 具体「该委派给谁、参数怎么写」由提示词单一维护。
--
-- 幂等：按标题片段判断，已追加过则不重复写入。
-- =====================================================================
SET NAMES utf8mb4;

UPDATE `ai_agent`
SET `system_prompt` = CONCAT(
        `system_prompt`,
        '\n\n5. **本体工具调用约定（仅在你确有必要时）**：\n',
        '   - 主管层不直接调用 `ontology_preview_objects` 取数或查询对象宽表；这类请求必须 `DELEGATE` 给第 4 步委派路由规则中对应的领域专家。\n',
        '   - `classCode` 是本体类编码（如 `DwDataset`），不是动作清单里的数字 `classId`；只需要类定义时使用 `ontology_resolve_context`。\n',
        '   - 同一本体工具不得用相同参数重复调用；失败后先换参数或改走委派，不要原样重试。')
WHERE `code` = 'enterprise-supervisor'
  AND `deleted` = 0
  AND `system_prompt` NOT LIKE '%本体工具调用约定%';
