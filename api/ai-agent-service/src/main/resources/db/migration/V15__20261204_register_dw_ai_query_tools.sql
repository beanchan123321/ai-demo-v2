-- =====================================================================
-- V15__20261204_register_dw_ai_query_tools.sql
-- 注册数仓 AI 智能元数据发现与统一查询工具（分组/聚合/条件搜索），
-- 并更新 ontology_preview_objects 支持 groups / metrics / orders / filterSpecs。
-- =====================================================================
SET NAMES utf8mb4;

INSERT INTO `ai_tool_registry` (
    `id`, `code`, `name`, `description`, `target_service`, `http_method`, `endpoint_path`,
    `input_schema_json`, `risk_level`, `required_perm`, `ontology_class_code`, `source_type`, `enabled`
) VALUES
(
    2026120400000004011,
    'dw_ai_query',
    '数仓数据集智能查询与分组聚合',
    '调用 data-warehouse 统一查询接口，支持条件过滤(filters)、分组(groups)、聚合指标(metrics: COUNT/SUM/AVG/MIN/MAX)、排序(orders)与分页(limit)',
    'data-warehouse',
    'POST',
    '/api/warehouse/ai/query',
    '{"type":"object","properties":{"datasetId":{"type":"integer","description":"数据集ID"},"filters":{"type":"array","description":"条件过滤数组，每项含 field/op/value/value2，op 支持 =,!=,<>,>,<,>=,<=,like,in,between,is null,is not null"},"groups":{"type":"array","description":"分组字段数组，每项含 field 与可选 timeTrunc(day/week/month/quarter/year)"},"metrics":{"type":"array","description":"聚合指标数组，每项含 function(COUNT/SUM/AVG/MIN/MAX)、field(COUNT可空)、alias"},"orders":{"type":"array","description":"排序数组，每项含 field 与 direction(asc/desc)"},"offset":{"type":"integer","default":0},"limit":{"type":"integer","default":20}},"required":["datasetId"]}',
    'READ',
    'warehouse:dataset:view',
    'DwDataset',
    'REST',
    1
),
(
    2026120400000004012,
    'dw_ai_recommend',
    '查询数据集推荐分组与搜索字段',
    '获取指定数据集的推荐过滤字段(recommendedFilters)、推荐分组维度(recommendedDimensions)、推荐指标(recommendedMetrics)与时间字段',
    'data-warehouse',
    'POST',
    '/api/warehouse/ai/recommend',
    '{"type":"object","properties":{"datasetId":{"type":"integer","description":"数据集ID"}},"required":["datasetId"]}',
    'READ',
    'warehouse:dataset:view',
    'DwDataset',
    'REST',
    1
),
(
    2026120400000004013,
    'dw_ai_digest',
    '查询数据集智能摘要',
    '获取指定数据集的业务摘要、时间范围、更新频率与所属数据域',
    'data-warehouse',
    'POST',
    '/api/warehouse/ai/digest',
    '{"type":"object","properties":{"datasetId":{"type":"integer","description":"数据集ID"}},"required":["datasetId"]}',
    'READ',
    'warehouse:dataset:view',
    'DwDataset',
    'REST',
    1
),
(
    2026120400000004014,
    'dw_ai_schema',
    '查询数据集字段语义与枚举字典',
    '获取指定数据集各字段的中文名、业务描述、枚举值字典(enumValues)与敏感标注',
    'data-warehouse',
    'POST',
    '/api/warehouse/ai/schema',
    '{"type":"object","properties":{"datasetId":{"type":"integer","description":"数据集ID"}},"required":["datasetId"]}',
    'READ',
    'warehouse:dataset:view',
    'DwDataset',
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
    `enabled` = VALUES(`enabled`);

-- 同步增强 ontology_preview_objects 的参数契约，声明其支持 filterSpecs / groups / metrics / orders
UPDATE `ai_tool_registry`
SET `description` = '调用 ontology-service 受控预览或分组聚合指定本体类的对象记录，支持条件搜索(filters/filterSpecs)、分组(groups)、聚合(metrics)、排序(orders)，自动应用行级组织隔离与列级脱敏规则',
    `input_schema_json` = '{"type":"object","properties":{"classCode":{"type":"string","description":"本体类编码"},"keyword":{"type":"string","description":"展示字段关键词模糊搜索"},"filters":{"type":"object","description":"等值过滤键值映射"},"filterSpecs":{"type":"array","description":"高级条件过滤数组，每项含 field/op/value/value2"},"groups":{"type":"array","description":"分组字段数组，每项含 field 与可选 timeTrunc"},"metrics":{"type":"array","description":"聚合指标数组，每项含 function(COUNT/SUM/AVG/MIN/MAX)/field/alias"},"orders":{"type":"array","description":"排序数组，每项含 field/direction"},"expandRelations":{"type":"boolean","default":false,"description":"是否展开关联对象"},"pageNum":{"type":"integer","default":1},"pageSize":{"type":"integer","default":10}},"required":["classCode"]}'
WHERE `code` = 'ontology_preview_objects';
