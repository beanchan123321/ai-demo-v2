---
trigger: model_decision
description: 当任务涉及数据仓库建模、数据字典、ETL、指标口径、BI 报表或 data modeling 时触发；Use for data warehouse, data dictionary and BI tasks.
---

# 数据仓库领域规范入口

收到数仓、数据字典、BI 类任务时，先通读数据仓库领域总则再执行。

@[数据仓库领域总则](../../docs/standards/data-warehouse/STANDARD.md)

## 同域细则索引（按需查阅）

- [数据仓库](../../docs/standards/data-warehouse/data-warehouse.md)
- [数据字典](../../docs/standards/data-warehouse/data-dictionary.md)

## 架构约束

- **Ontology 分层绑定红线**：严格遵循「**ADS 物化表（`ads_ont_*` / `ads_obs_*`）→ 数据集分类与元数据治理 → Ontology 绑定 `ds:<datasetId>`**」三层链路。Ontology（`OntDataBinding`）仅允许通过 `ds:<datasetId>` 绑定已完成分类归档、字段中文语义与敏感/枚举元数据治理的数仓 ADS 层物化表（`ads_ont_*` / `ads_obs_*`），严禁直连 `cdc_*` / `*_cdc_data` 贴源表或绕过数据集层裸绑物理表。
- **可观测与 AI 元数据列排除红线**：同步智能体/网关/知识库运行可观测表（`ai_agent_run`、`ai_agent_step`、`ai_route_eval_run`、`kb_wiki_page`、`kb_document` 等）进 Doris 时，**必须**通过 `excludeColumns` 排除全部对话正文、Prompt、入出参载荷及大文本列（`user_message`、`final_answer`、`messages_json`、`checkpoint_json`、`tool_args_json`、`tool_result_summary`、`detail_json`、`summary`、`content_text`），并**严禁**同步 `ai_mcp_server`、`ai_model_config`、`ai_agent`、`ai_skill`、`kb_chunk`、`kb_chat_*` 等含密钥、Prompt 或切片正文的表；只读观测本体（如 `AgentRunMetric`、`AgentStepAudit`）严禁绑定任何写类型 `OntAction`。
- **数据集 AI 智能元数据必备红线**：所有活跃数据集（`dw_dataset_table.deleted = 0`）上线前**必须**配齐三件套：`dw_dataset_digest`（业务摘要/数据域）、`dw_dataset_field_meta`（全字段中文名/枚举字典/敏感标注）与 `dw_dataset_recommend`（`recommended_filters` / `recommended_dimensions` / `recommended_metrics` / `recommended_time_field`），供 Ontology `semantic-context`（`datasetIntelligence`）与多维查询（`groups` / `metrics` / `filterSpecs`）直接消费；同步数仓自身元数据时（`dw_datasource` / `dw_dataset_table` / `dw_sync_task` / `dw_materialized_table` / `dw_published_api`）必须用 `excludeColumns` 剔除连接配置、令牌/盐、刷新 SQL 与错误栈。
- **语义层（Semantic Layer）5 表与编译红线**：
  1. **表规范**：`sem_model` / `sem_dimension` / `sem_metric` / `sem_relation` / `sem_golden_qa` 内嵌于 `data_warehouse` 库（V10），无 `tenant_id`，雪花 ID，审计字段 `create_by / update_by / create_time / update_time`，`deleted` + 普通索引 + Service 层 `deleted = 0` 防重，禁止 `(code, deleted)` 联合唯一索引；`sem_relation` 默认 `DISABLED`，启用前强制校验合法 `cardinality` 与非空 `joinKeysJson`。
  2. **MQL 确定性编译红线**：同模型多派生指标必须编译为 `CASE WHEN` 条件聚合；跨模型 `1:N` / Multi-fact 必须编译为独立 CTE 预聚合 + 公共维度 `COALESCE` `FULL OUTER JOIN` 防扇出；`RATIO` 与 `RATE` 强制包裹 `NULLIF(..., 0)`；同环比 `cte_prev` 必须使用 `MONTHS_ADD`/`YEARS_ADD`/`DAYS_ADD` 对齐时间桶并处理自然月月末对齐（如 `2026-11-30` → `2026-10-31`）；RLS 条件强制下推至最内层 CTE `WHERE`；编译产物必须经 `BiSqlValidator` 二次 AST 校验。
  3. **混合检索隔离**：`kb-service` 通过 `bizScene=SEMANTIC_LAYER` 独立维护 `sem_meta_vec` / `sem_meta_idx`，严禁污染知识库检索；`data-warehouse` 经 `SemanticRetrievalClient` 内部签名调用并在异常时降级至 Redis/DB 关键词匹配。