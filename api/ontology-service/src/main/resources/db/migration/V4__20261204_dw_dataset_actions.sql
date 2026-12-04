-- =====================================================================
-- V4__20261204_dw_dataset_actions.sql
-- 为 Ontology DwDataset 补齐 6 个数据集动作（ADV-183）：
--   1. dw_dataset_list      -> dw_ai_datasets（获取数据集清单，知道有什么数据）
--   2. dw_dataset_fields    -> dw_ai_dataset_fields（获取物理字段定义）
--   3. dw_dataset_digest    -> dw_ai_digest（获取业务摘要与数据域）
--   4. dw_dataset_schema    -> dw_ai_schema（获取字段中文语义与枚举字典）
--   5. dw_dataset_recommend -> dw_ai_recommend（获取推荐分组维度/过滤字段/指标）
--   6. dw_dataset_query     -> dw_ai_query（按 metrics / group by / filters / orders 获取真实数据）
-- =====================================================================
SET NAMES utf8mb4;

INSERT INTO `ont_action` (
    `id`, `tenant_id`, `class_id`, `action_code`, `action_name`, `aliases_json`,
    `description`, `target_type`, `target_code`, `param_mapping_json`,
    `required_perm_code`, `require_approval`, `drift_status`, `enabled`,
    `risk_level`, `requires_confirmation`, `confusable_with`, `required_slots`
)
SELECT v.`id`, 1, c.`id`, v.`action_code`, v.`action_name`, v.`aliases_json`,
       v.`description`, 'TOOL', v.`target_code`, v.`param_mapping_json`,
       'warehouse:dataset:view', 0, 'SYNCED', 1, 'LOW', 0, NULL, v.`required_slots`
FROM `ont_class` c
JOIN (
    SELECT 2026120400000003101 AS id, 'dw_dataset_list' AS action_code, '获取数据集清单' AS action_name,
           '["数据集列表","有什么数据","查看数据集"]' AS aliases_json,
           '查询数仓可用数据集清单（支持关键词与分页），了解有哪些数据集及各自 ID/分组' AS description,
           'dw_ai_datasets' AS target_code,
           '{"keyword":"keyword","pageNum":"pageNum","pageSize":"pageSize"}' AS param_mapping_json,
           '[]' AS required_slots
    UNION ALL
    SELECT 2026120400000003102, 'dw_dataset_fields', '获取数据集字段定义',
           '["数据集字段","表结构","字段列表"]',
           '查询指定数据集的物理字段名、数据类型与维度/指标分类',
           'dw_ai_dataset_fields',
           '{"datasetId":"id","id":"id"}',
           '["datasetId"]'
    UNION ALL
    SELECT 2026120400000003103, 'dw_dataset_digest', '获取数据集智能摘要',
           '["数据集摘要","数据集介绍"]',
           '获取指定数据集的业务摘要、时间范围、更新频率与所属数据域',
           'dw_ai_digest',
           '{"id":"datasetId","datasetId":"datasetId"}',
           '["datasetId"]'
    UNION ALL
    SELECT 2026120400000003104, 'dw_dataset_schema', '获取数据集语义与枚举字典',
           '["字段语义","枚举值","数据字典"]',
           '获取指定数据集各字段的中文名、业务描述、枚举值字典(enumValues)与敏感标注',
           'dw_ai_schema',
           '{"id":"datasetId","datasetId":"datasetId"}',
           '["datasetId"]'
    UNION ALL
    SELECT 2026120400000003105, 'dw_dataset_recommend', '获取数据集推荐分组与过滤维度',
           '["推荐维度","怎么分组","怎么筛选"]',
           '获取指定数据集的推荐过滤字段(recommendedFilters)、分组维度(recommendedDimensions)、聚合指标(recommendedMetrics)与时间字段',
           'dw_ai_recommend',
           '{"id":"datasetId","datasetId":"datasetId"}',
           '["datasetId"]'
    UNION ALL
    SELECT 2026120400000003106, 'dw_dataset_query', '执行数据集多维查询与聚合',
           '["数据集查询","分组统计","聚合查询","条件搜索"]',
           '按 metrics(COUNT/SUM/AVG/MIN/MAX)、groups(GROUP BY/timeTrunc)、filters(条件过滤)、orders 与 limit 查询数据集真实数据',
           'dw_ai_query',
           '{"id":"datasetId","datasetId":"datasetId","filters":"filters","groups":"groups","metrics":"metrics","orders":"orders","offset":"offset","limit":"limit"}',
           '["datasetId"]'
) v
WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDataset' AND c.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `ont_action` a WHERE a.`tenant_id` = 1 AND a.`action_code` = v.`action_code`);
