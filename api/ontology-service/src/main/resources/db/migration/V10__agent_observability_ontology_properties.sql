-- ============================================================================
-- V10: 智能体观测类本体补全（ADV-237 / B6-8，G14 + G16）
--   AgentRunMetric / AgentStepAudit 之前只有数据绑定、没有任何属性声明，
--   语义上下文返回的 attributes 为空，模型只能靠数据绑定反推字段。
--   本迁移只补数据声明，不改 Java：
--     1) 属性编码 = 数据绑定数据集对外暴露的物理列名；
--     2) 指标口径 = 数据集 dw_dataset_recommend 已声明的推荐指标 + 聚合函数，
--        不在这里发明业务口径；
--     3) METRIC 行以 metric_ 前缀命名，避免和物理列名混用。
-- 幂等：按 (tenant_id, class_id, code, deleted) 判重，类按编码定位，不写死 class_id。
-- ============================================================================
SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS `sp_ont_seed_property`;
DELIMITER //
CREATE PROCEDURE `sp_ont_seed_property`(
  -- 显式声明排序规则：参数默认继承库默认 collation，和 ont_class/ont_property
  -- 的 utf8mb4_unicode_ci 不一致时会触发 "Illegal mix of collations"。
  IN p_class_code VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
  IN p_code VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
  IN p_name VARCHAR(128),
  IN p_data_type VARCHAR(32),
  IN p_required TINYINT,
  IN p_aliases VARCHAR(1024),
  IN p_kind VARCHAR(16),
  IN p_formula VARCHAR(1024)
)
BEGIN
  DECLARE v_class_id BIGINT DEFAULT NULL;
  SET v_class_id = (
      SELECT `id` FROM `ont_class`
       WHERE `tenant_id` = 1 AND `code` = p_class_code AND `deleted` = 0
       LIMIT 1
  );
  -- 序号每次调用都前进，保证重复执行时不会把同一 id 分配给不同属性
  SET @ont_prop_seq = @ont_prop_seq + 1;
  IF v_class_id IS NOT NULL AND NOT EXISTS (
      SELECT 1 FROM `ont_property`
       WHERE `tenant_id` = 1 AND `class_id` = v_class_id AND `code` = p_code AND `deleted` = 0
  ) THEN
    INSERT INTO `ont_property`
      (`id`, `tenant_id`, `class_id`, `code`, `name`, `data_type`, `is_required`,
       `deleted`, `created_by`, `updated_by`, `aliases_json`, `property_kind`, `metric_formula`)
    VALUES
      (@ont_prop_seq, 1, v_class_id, p_code, p_name, p_data_type, p_required,
       0, 1, 1, p_aliases, p_kind, p_formula);
  END IF;
END//
DELIMITER ;

SET @ont_prop_seq = 2026120600000004000;

-- ---- AgentRunMetric：智能体运行效能（数据绑定 ads_obs_agent_run）
CALL `sp_ont_seed_property`('AgentRunMetric', 'id', '记录ID', 'BIGINT', 1, '["运行记录ID"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'tenant_id', '租户ID', 'BIGINT', 0, '[]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'user_id', '用户ID', 'BIGINT', 0, '["用户"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'trace_id', '链路ID', 'STRING', 0, '["TraceID","链路追踪号"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'agent_id', '智能体ID', 'BIGINT', 0, '[]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'agent_code', '智能体编码', 'STRING', 0, '["智能体","专家","Agent"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'agent_name', '智能体名称', 'STRING', 0, '["专家名称"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'status', '运行状态', 'STRING', 0, '["执行状态","状态"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'step_count', '步骤数', 'INT', 0, '["步数"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'last_step_no', '最后步骤序号', 'INT', 0, '[]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'total_tokens', '总Token数', 'BIGINT', 0, '["Token消耗","token用量"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'latency_ms', '运行耗时(ms)', 'BIGINT', 0, '["耗时","响应时间"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'error_message', '错误信息', 'STRING', 0, '["失败原因","报错"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'stat_date', '统计日期', 'STRING', 0, '["日期"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'created_at', '创建时间', 'DATETIME', 1, '["记录时间"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentRunMetric', 'updated_at', '更新时间', 'DATETIME', 0, '[]', 'ATTRIBUTE', NULL);

-- 指标口径：字段来自该数据集 recommendedMetrics（step_count / total_tokens / latency_ms）
CALL `sp_ont_seed_property`('AgentRunMetric', 'metric_run_count', '运行次数', 'BIGINT', 0, '["调用次数","会话数"]', 'METRIC', 'COUNT(id)');
CALL `sp_ont_seed_property`('AgentRunMetric', 'metric_total_tokens', 'Token总消耗', 'BIGINT', 0, '["Token用量","token消耗"]', 'METRIC', 'SUM(total_tokens)');
CALL `sp_ont_seed_property`('AgentRunMetric', 'metric_avg_latency_ms', '平均运行耗时(ms)', 'DECIMAL', 0, '["平均耗时","平均响应时间"]', 'METRIC', 'AVG(latency_ms)');
CALL `sp_ont_seed_property`('AgentRunMetric', 'metric_avg_step_count', '平均步骤数', 'DECIMAL', 0, '["平均步数"]', 'METRIC', 'AVG(step_count)');

-- ---- AgentStepAudit：智能体步骤与护栏审计（数据绑定 ads_obs_agent_step_audit）
CALL `sp_ont_seed_property`('AgentStepAudit', 'id', '记录ID', 'BIGINT', 1, '["步骤记录ID"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'tenant_id', '租户ID', 'BIGINT', 0, '[]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'run_id', '运行ID', 'BIGINT', 0, '["会话ID","运行记录ID"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'step_no', '步骤序号', 'INT', 0, '["步骤号"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'agent_code', '智能体编码', 'STRING', 0, '["智能体","专家"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'step_type', '步骤类型', 'STRING', 0, '["环节类型"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'skill_code', '技能编码', 'STRING', 0, '["技能","SOP"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'tool_code', '工具编码', 'STRING', 0, '["工具"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'approval_status', '审批状态', 'STRING', 0, '["审批结果"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'tokens_used', '消耗Token数', 'INT', 0, '["Token消耗"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'latency_ms', '步骤耗时(ms)', 'BIGINT', 0, '["耗时"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'guardrail_action', '护栏动作', 'STRING', 0, '["拦截动作","护栏结果"]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'started_at', '开始时间', 'DATETIME', 0, '[]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'finished_at', '结束时间', 'DATETIME', 0, '[]', 'ATTRIBUTE', NULL);
CALL `sp_ont_seed_property`('AgentStepAudit', 'created_at', '创建时间', 'DATETIME', 1, '["记录时间"]', 'ATTRIBUTE', NULL);

-- 指标口径：字段来自该数据集 recommendedMetrics（tokens_used / latency_ms）
CALL `sp_ont_seed_property`('AgentStepAudit', 'metric_step_count', '步骤总数', 'BIGINT', 0, '["步骤数"]', 'METRIC', 'COUNT(id)');
CALL `sp_ont_seed_property`('AgentStepAudit', 'metric_tokens_used_sum', '步骤Token总消耗', 'BIGINT', 0, '["Token用量"]', 'METRIC', 'SUM(tokens_used)');
CALL `sp_ont_seed_property`('AgentStepAudit', 'metric_avg_step_latency_ms', '平均步骤耗时(ms)', 'DECIMAL', 0, '["平均耗时"]', 'METRIC', 'AVG(latency_ms)');

DROP PROCEDURE IF EXISTS `sp_ont_seed_property`;
