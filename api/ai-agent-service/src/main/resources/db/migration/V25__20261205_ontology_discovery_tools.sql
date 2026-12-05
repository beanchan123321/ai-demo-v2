-- =====================================================================
-- V25__20261205_ontology_discovery_tools.sql
-- B6-3：工具执行改为注册表驱动后，补齐「先发现、再调用」的本体工具链。
--
-- 1) ai_tool_registry 增加 request_body_template：把「工具入参 -> 下游请求体」
--    的映射放回注册表，执行器不再按工具编码拼装请求。
-- 2) 新增 ontology_list_classes：租户可见的本体类目录（含无动作类）。
-- 3) ontology_list_actions 改指向「仅返回启用动作」的 available 接口；
--    管理端全量清单接口保持原语义。
-- 4) 修正 ontology_preview_objects 的路径参数名（classCode，而不是 code）。
-- 5) 为 dry-run / dispatch 声明请求体模板：actionCode 走路径，
--    params 与 approvalTicketId 走请求体。
-- 6) 把新工具绑定到「已经能用动作发现工具」的全部 Agent 与 Skill，并在提示词中补
--    「不确定 classCode 时先列本体类」的单一事实源。
--
-- 绑定口径说明：这里不枚举 Agent/Skill 编码，而是以「该主体已绑定
-- ontology_list_actions」为事实条件。类发现是动作发现的前置能力，凡是能看到动作的
-- 主体都必须能看到类目录，否则换一个专家或新增一个 Skill 就会重新出现盲区。
-- =====================================================================
SET NAMES utf8mb4;

ALTER TABLE `ai_tool_registry`
    ADD COLUMN `request_body_template` text NULL
        COMMENT '请求体模板（JSON）。支持 {{name}} / {{params}} / {{rest}} 占位符；为空时透传剩余入参'
        AFTER `input_schema_json`;

INSERT INTO `ai_tool_registry` (
    `id`, `code`, `name`, `description`, `target_service`, `http_method`, `endpoint_path`,
    `input_schema_json`, `request_body_template`, `risk_level`, `required_perm`,
    `ontology_class_code`, `source_type`, `enabled`
) VALUES (
    2026120500000005001,
    'ontology_list_classes',
    '列出租户可见的本体类目录',
    '返回当前租户可见的本体类编码、名称、审批状态、数据绑定数、动作数与知识绑定数；用于在不确定 classCode 时先发现本体类。',
    'ontology-service',
    'GET',
    '/api/ontology/classes/catalog',
    '{"type":"object","properties":{}}',
    NULL,
    'READ',
    'kb:ontology:view',
    'OntologyClass',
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
    `request_body_template` = VALUES(`request_body_template`),
    `risk_level` = VALUES(`risk_level`),
    `required_perm` = VALUES(`required_perm`),
    `source_type` = VALUES(`source_type`),
    `enabled` = VALUES(`enabled`);

UPDATE `ai_tool_registry`
SET `endpoint_path` = '/api/ontology/actions/available',
    `description` = '按本体类查询当前租户已启用的可执行动作定义与审批要求；管理端全量动作清单请使用管理接口。',
    `request_body_template` = '{"classId": {{classId}}}'
WHERE `code` = 'ontology_list_actions';

UPDATE `ai_tool_registry`
SET `endpoint_path` = '/api/ontology/classes/{classCode}/preview-objects'
WHERE `code` = 'ontology_preview_objects';

UPDATE `ai_tool_registry`
SET `request_body_template` = '{"params": {{params}}, "approvalTicketId": {{approvalTicketId}}}'
WHERE `code` IN ('ontology_action_dry_run', 'ontology_action_dispatch');

-- Agent：凡已绑定动作发现工具的主体，补齐类发现工具
INSERT INTO `ai_agent_tool_rel` (`id`, `tenant_id`, `agent_id`, `tool_code`)
SELECT 2026120500000006000 + ROW_NUMBER() OVER (ORDER BY a.`id`),
       1,
       a.`id`,
       'ontology_list_classes'
FROM `ai_agent` a
WHERE a.`tenant_id` = 1
  AND a.`deleted` = 0
  AND EXISTS (
      SELECT 1 FROM `ai_agent_tool_rel` act
      WHERE act.`tenant_id` = 1 AND act.`agent_id` = a.`id` AND act.`tool_code` = 'ontology_list_actions'
  )
  AND NOT EXISTS (
      SELECT 1 FROM `ai_agent_tool_rel` r
      WHERE r.`tenant_id` = 1 AND r.`agent_id` = a.`id` AND r.`tool_code` = 'ontology_list_classes'
  );

-- Skill：同上，按「已绑定动作发现工具」驱动
INSERT INTO `ai_skill_tool_rel` (`id`, `tenant_id`, `skill_id`, `tool_code`)
SELECT 2026120500000007000 + ROW_NUMBER() OVER (ORDER BY s.`id`),
       1,
       s.`id`,
       'ontology_list_classes'
FROM `ai_skill` s
WHERE s.`tenant_id` = 1
  AND s.`deleted` = 0
  AND EXISTS (
      SELECT 1 FROM `ai_skill_tool_rel` act
      WHERE act.`tenant_id` = 1 AND act.`skill_id` = s.`id` AND act.`tool_code` = 'ontology_list_actions'
  )
  AND NOT EXISTS (
      SELECT 1 FROM `ai_skill_tool_rel` r
      WHERE r.`tenant_id` = 1 AND r.`skill_id` = s.`id` AND r.`tool_code` = 'ontology_list_classes'
  );

-- 提示词：不确定 classCode 时先发现本体类（单一事实源，按绑定事实补齐）
UPDATE `ai_agent`
SET `system_prompt` = CONCAT(
        `system_prompt`,
        '\n\n6. **本体类发现**：不确定 `classCode` 时，先调用 `ontology_list_classes` 获取当前租户可见的本体类目录，',
        '再用返回的 `classCode` 调用 `ontology_resolve_context` / `ontology_preview_objects`；',
        '严禁臆造本体类编码，也不要把动作清单里的数字 `classId` 当作 `classCode`。')
WHERE `tenant_id` = 1
  AND `deleted` = 0
  AND `system_prompt` NOT LIKE '%ontology_list_classes%'
  AND EXISTS (
      SELECT 1 FROM `ai_agent_tool_rel` r
      WHERE r.`tenant_id` = 1 AND r.`agent_id` = `ai_agent`.`id` AND r.`tool_code` = 'ontology_list_classes'
  );

UPDATE `ai_skill`
SET `instructions_md` = CONCAT(
        `instructions_md`,
        '\n\n> 本体类编码不确定时，先调用 `ontology_list_classes` 获取当前租户可见的本体类目录，再使用返回的 `classCode`。')
WHERE `tenant_id` = 1
  AND `deleted` = 0
  AND `instructions_md` NOT LIKE '%ontology_list_classes%'
  AND EXISTS (
      SELECT 1 FROM `ai_skill_tool_rel` r
      WHERE r.`tenant_id` = 1 AND r.`skill_id` = `ai_skill`.`id` AND r.`tool_code` = 'ontology_list_classes'
  );
