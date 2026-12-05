-- ============================================================================
-- V7: 字段语义角色声明
--
-- 背景：semanticType（TIME/METRIC/DIMENSION）由字段类型与分组推断，无法表达
-- 「这一列是人员 / 访问路径 / 业务模块」。Agent 只能靠列名正则猜，换一个数据集就失效。
-- 这里新增可声明的 semantic_role，读取侧「声明优先、推断兜底」。
--
-- 允许取值：PERSON_NAME / PERSON_ID / URI / MODULE / TIME / METRIC / DIMENSION / ENUM
-- NULL 表示未声明，dataset-catalog 返回推断值并标记 roleSource=INFERRED。
-- ============================================================================

ALTER TABLE `dw_dataset_field_meta`
  ADD COLUMN `semantic_role` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci
  DEFAULT NULL COMMENT '语义角色声明：PERSON_NAME/PERSON_ID/URI/MODULE/TIME/METRIC/DIMENSION/ENUM；NULL=未声明，读取侧推断'
  AFTER `description`;

-- ---------------------------------------------------------------------------
-- 回填现有日志数据集的关键列。
-- 按物理表名匹配而不是写死数据集 ID：这些数据集由运行时注册，ID 在不同环境不一致。
-- 所有语句都带 semantic_role IS NULL 条件，可安全重复执行且不覆盖人工声明。
-- ---------------------------------------------------------------------------

UPDATE `dw_dataset_field_meta` m
JOIN `dw_dataset_table` d ON d.id = m.dataset_id
SET m.semantic_role = 'PERSON_NAME'
WHERE m.semantic_role IS NULL
  AND d.deleted = 0
  AND m.field_name IN ('operator_name', 'username')
  AND (d.doris_table IN ('ads_ont_exception_log', 'ads_ont_access_log')
       OR JSON_UNQUOTE(JSON_EXTRACT(d.info, '$.table')) IN ('ads_ont_exception_log', 'ads_ont_access_log'));

UPDATE `dw_dataset_field_meta` m
JOIN `dw_dataset_table` d ON d.id = m.dataset_id
SET m.semantic_role = 'PERSON_ID'
WHERE m.semantic_role IS NULL
  AND d.deleted = 0
  AND m.field_name IN ('operator_id', 'user_id')
  AND (d.doris_table IN ('ads_ont_exception_log', 'ads_ont_access_log')
       OR JSON_UNQUOTE(JSON_EXTRACT(d.info, '$.table')) IN ('ads_ont_exception_log', 'ads_ont_access_log'));

UPDATE `dw_dataset_field_meta` m
JOIN `dw_dataset_table` d ON d.id = m.dataset_id
SET m.semantic_role = 'URI'
WHERE m.semantic_role IS NULL
  AND d.deleted = 0
  AND m.field_name IN ('request_uri', 'access_uri')
  AND (d.doris_table IN ('ads_ont_exception_log', 'ads_ont_access_log')
       OR JSON_UNQUOTE(JSON_EXTRACT(d.info, '$.table')) IN ('ads_ont_exception_log', 'ads_ont_access_log'));

UPDATE `dw_dataset_field_meta` m
JOIN `dw_dataset_table` d ON d.id = m.dataset_id
SET m.semantic_role = 'MODULE'
WHERE m.semantic_role IS NULL
  AND d.deleted = 0
  AND m.field_name = 'module'
  AND (d.doris_table IN ('ads_ont_exception_log', 'ads_ont_access_log')
       OR JSON_UNQUOTE(JSON_EXTRACT(d.info, '$.table')) IN ('ads_ont_exception_log', 'ads_ont_access_log'));

UPDATE `dw_dataset_field_meta` m
JOIN `dw_dataset_table` d ON d.id = m.dataset_id
SET m.semantic_role = 'TIME'
WHERE m.semantic_role IS NULL
  AND d.deleted = 0
  AND m.field_name = 'create_time'
  AND (d.doris_table IN ('ads_ont_exception_log', 'ads_ont_access_log')
       OR JSON_UNQUOTE(JSON_EXTRACT(d.info, '$.table')) IN ('ads_ont_exception_log', 'ads_ont_access_log'));

UPDATE `dw_dataset_field_meta` m
JOIN `dw_dataset_table` d ON d.id = m.dataset_id
SET m.semantic_role = 'ENUM'
WHERE m.semantic_role IS NULL
  AND d.deleted = 0
  AND (m.field_name IN ('http_method', 'success'))
  AND (d.doris_table IN ('ads_ont_exception_log', 'ads_ont_access_log')
       OR JSON_UNQUOTE(JSON_EXTRACT(d.info, '$.table')) IN ('ads_ont_exception_log', 'ads_ont_access_log'));
