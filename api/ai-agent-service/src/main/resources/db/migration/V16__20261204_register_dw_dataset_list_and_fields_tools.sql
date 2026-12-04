-- =====================================================================
-- V16__20261204_register_dw_dataset_list_and_fields_tools.sql
-- 补齐数仓数据集清单 (GET) 与数据集字段定义 (POST) 两个平台工具，
-- 与 V15 合计 6 个工具，完整支撑 Ontology DwDataset 的 6 个动作。
-- =====================================================================
SET NAMES utf8mb4;

INSERT INTO `ai_tool_registry` (
    `id`, `code`, `name`, `description`, `target_service`, `http_method`, `endpoint_path`,
    `input_schema_json`, `risk_level`, `required_perm`, `ontology_class_code`, `source_type`, `enabled`
) VALUES
(
    2026120400000004015,
    'dw_ai_datasets',
    '获取数仓数据集清单',
    '调用 data-warehouse 获取可用数据集清单（支持 keyword 过滤与分页），用于了解数仓中有哪些数据集及其 ID/分组',
    'data-warehouse',
    'GET',
    '/api/warehouse/ai/datasets',
    '{"type":"object","properties":{"keyword":{"type":"string","description":"数据集名称关键词"},"pageNum":{"type":"integer","default":1},"pageSize":{"type":"integer","default":100}}}',
    'READ',
    'warehouse:dataset:view',
    'DwDataset',
    'REST',
    1
),
(
    2026120400000004016,
    'dw_ai_dataset_fields',
    '获取数据集物理字段定义',
    '调用 data-warehouse 获取指定数据集的物理列清单、类型、维度/指标归类与主键标记',
    'data-warehouse',
    'POST',
    '/api/warehouse/ai/datasets/fields',
    '{"type":"object","properties":{"id":{"type":"integer","description":"数据集ID"}},"required":["id"]}',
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
