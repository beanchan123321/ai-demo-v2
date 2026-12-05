-- =====================================================================
-- V7__20261204_dw_dataset_catalog_action.sql
-- 补齐 DwDataset 本体能力（ADV-193）：
--   dw_dataset_catalog -> data-warehouse /internal/ontology/dataset-catalog
--
-- 与已有 6 个数据集动作的关系：
--   dw_dataset_list      仅返回数据集基础清单（无摘要/推荐/字段语义）
--   dw_dataset_digest    仅返回摘要
--   dw_dataset_schema    仅返回字段语义
--   dw_dataset_recommend 仅返回推荐维度/过滤/指标
--   dw_dataset_fields    仅返回物理字段
--   dw_dataset_catalog   一次返回「数据集元数据 + 摘要 + 推荐 + 物理字段 + AI 字段语义」，
--                        并固化字段解释优先级（AI 语义 > 数据集字段名 > 原始列名）与枚举字典，
--                        供 Agent 建立「当前可访问数据集全集」的稳定认知，避免多次调用口径漂移。
--
-- 入参：datasetId / datasetOrTable（精确单个）；keyword + pageNum + pageSize（分页列举）；
--       includeFields=false 时只返回数据集级卡片（供 Agent 匹配，避免上下文膨胀）。
-- 鉴权：仍由 ontology-service 统一校验 warehouse:dataset:view，并在执行后留审计。
-- =====================================================================
-- 主键不再写死：历史迁移已按 20261204000000031xx 手工编号，硬编码会与后续迁移撞车
-- （V5 已占用 ...3107，导致本迁移 1062 主键冲突、本体服务启动失败）。
-- 这里改为「当前最大 id + 1」，与既有雪花/顺序编号都能共存，且只在本行不存在时插入。
SET NAMES utf8mb4;

INSERT INTO `ont_action` (
    `id`, `tenant_id`, `class_id`, `action_code`, `action_name`, `aliases_json`,
    `description`, `target_type`, `target_code`, `param_mapping_json`,
    `required_perm_code`, `require_approval`, `drift_status`, `enabled`,
    `risk_level`, `requires_confirmation`, `confusable_with`, `required_slots`,
    `target_service`, `http_method`, `endpoint_path`
)
SELECT (SELECT COALESCE(MAX(a0.`id`), 0) + 1 FROM `ont_action` a0),
       1, c.`id`, 'dw_dataset_catalog', '获取数据集统一认知卡片',
       '["数据集认知","数据集全貌","数据集画像","字段解释"]',
       '一次返回当前可见数据集的元数据、业务摘要、推荐时间字段/维度/指标，以及合并后的物理字段与 AI 字段语义（含枚举字典与敏感标注）；支持按 datasetId 精确获取或分页列举',
       'TOOL', 'dw_ai_dataset_catalog',
       '{"datasetId":"datasetId","datasetOrTable":"datasetOrTable","keyword":"keyword","pageNum":"pageNum","pageSize":"pageSize","includeFields":"includeFields"}',
       'warehouse:dataset:view', 0, 'SYNCED', 1, 'LOW', 0, NULL, '[]',
       'data-warehouse', 'POST', '/internal/ontology/dataset-catalog'
FROM `ont_class` c
WHERE c.`tenant_id` = 1 AND c.`code` = 'DwDataset' AND c.`deleted` = 0
  AND NOT EXISTS (
      SELECT 1 FROM `ont_action` a
      WHERE a.`tenant_id` = 1 AND a.`action_code` = 'dw_dataset_catalog'
  );
