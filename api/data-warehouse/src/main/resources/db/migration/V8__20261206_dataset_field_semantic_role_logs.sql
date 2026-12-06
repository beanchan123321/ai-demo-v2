-- ============================================================================
-- V8: 日志类数据集字段语义角色回填（按物理表 + 列名，不写数据集 ID）
--
-- 背景：V7 只回填了异常日志与访问审计日志，操作日志（ads_ont_operation_log）
-- 的 operator_id / operator_name / module / request_uri / status 仍未声明。
-- Agent 因此无法从 catalog 判断「人员 + 模块 + 结果」能力，问「谁登录、访问了什么模块」
-- 时只能靠名称匹配，容易命中能力不满足的数据集。
--
-- 口径：
--   1. 只处理物理表名以 _log 结尾的数据集（doris_table 或 info.table），不依赖数据集 ID；
--   2. 只回填 semantic_role IS NULL 的列，不覆盖人工声明；
--   3. 语句可重复执行。
-- ============================================================================

UPDATE `dw_dataset_field_meta` m
JOIN `dw_dataset_table` d ON d.id = m.dataset_id
SET m.semantic_role = CASE m.field_name
        WHEN 'operator_id' THEN 'PERSON_ID'
        WHEN 'user_id' THEN 'PERSON_ID'
        WHEN 'operator_name' THEN 'PERSON_NAME'
        WHEN 'username' THEN 'PERSON_NAME'
        WHEN 'request_uri' THEN 'URI'
        WHEN 'access_uri' THEN 'URI'
        WHEN 'module' THEN 'MODULE'
        WHEN 'create_time' THEN 'TIME'
        WHEN 'status' THEN 'ENUM'
        WHEN 'http_method' THEN 'ENUM'
        WHEN 'success' THEN 'ENUM'
    END
WHERE m.semantic_role IS NULL
  AND d.deleted = 0
  AND m.field_name IN ('operator_id', 'user_id', 'operator_name', 'username',
                       'request_uri', 'access_uri', 'module', 'create_time',
                       'status', 'http_method', 'success')
  AND (d.doris_table LIKE '%\_log' ESCAPE '\\'
       OR JSON_UNQUOTE(JSON_EXTRACT(d.info, '$.table')) LIKE '%\_log' ESCAPE '\\');
