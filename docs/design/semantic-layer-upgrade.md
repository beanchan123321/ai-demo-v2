# 语义层升级（Semantic Layer）P0 盘点与契约冻结设计

> **状态**：P0（Batch 0）契约冻结｜**开关默认**：`askdata.semantic.enabled=false`  
> **架构定位**：语义层内嵌于现有 `data-warehouse` 微服务（位于 `Dataset` 层之上，单向依赖 `Dataset`），不新增微服务；与 `ontology-service` 横向轻耦合。

---

## 1. 现状真实调用链路映射表（P0 只读盘点）

### 1.1 `data-warehouse`
- **库与字符集**：`data_warehouse`，`DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci`（见 `ops/mysql/init/06b-data-warehouse.sql`）。
- **主键与审计规范**：
  - 主键：`id BIGINT NOT NULL`（业务层通过 `IdUtil.nextId()` 分配雪花 ID，非 `AUTO_INCREMENT`）。
  - 租户字段：**存量表无 `tenant_id` 列**（单租户/部门级隔离）。
  - 逻辑删除：`deleted TINYINT DEFAULT '0'`（`0`=正常，`1`=已删除）。
  - 审计字段：`create_by VARCHAR(50)`、`create_time DATETIME DEFAULT CURRENT_TIMESTAMP`、`update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP`（无 `updated_by`）。
- **Flyway 配置与版本**：
  - 历史表：`flyway_schema_history_data_warehouse`，`baseline-version: 1`，路径 `api/data-warehouse/src/main/resources/db/migration/`。
  - 当前最大版本号：**`V9__20261207_sync_task_column_policies.sql`**（下一可用版本为 `V10`）。
- **核心数据集表**：`dw_dataset_table`、`dw_dataset_field`、`dw_dataset_field_meta`（V7 新增 `semantic_role`）、`dw_dataset_digest`、`dw_dataset_recommend`、`dw_dataset_join`、`dw_dataset_group`、`dw_datasource`。
- **核心类与入口**：
  - 问数入口：`com.aidemo.api.warehouse.controller.AiDataQueryController`（`@RequestMapping("/api/warehouse/ai")`）
    - `POST /api/warehouse/ai/query`：`query(QueryRequest) -> Result<QueryResponse>`
    - `GET /api/warehouse/ai/datasets`、`POST /api/warehouse/ai/datasets/fields`、`POST /api/warehouse/ai/digest`、`POST /api/warehouse/ai/schema`、`POST /api/warehouse/ai/recommend`
  - 内部本体/Agent 适配：`com.aidemo.api.warehouse.controller.InternalOntologyController`（`@RequestMapping("/internal/ontology")`）
    - `POST /internal/ontology/table-columns`、`POST /internal/ontology/entity-query`、`POST /internal/ontology/preview-objects`、`POST /internal/ontology/cancel-query`
  - 查询执行与护栏：`com.aidemo.api.warehouse.service.impl.AiDataQueryServiceImpl`
    - SQL 护栏：`com.aidemo.api.warehouse.util.BiSqlValidator#validate(String)`（JSqlParser AST 解析，仅允许单条 `Select`，禁用系统 schema 与危险函数/语法），配合 `COLUMN_NAME_REGEX`、`DEFAULT_LIMIT=100`、`MAX_LIMIT=1000`。
    - Doris 执行器：`com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient`（共享 Druid 只读连接池，支持按 `traceId` 主动 `Statement.cancel()`）。
    - RBAC/RLS 上下文：`com.aidemo.api.warehouse.service.SqlParamInjector`（`loadUser(Long userId) -> UserContext(userId, username, realName, deptId, deptIds)`，支持 `CURRENT_USER_ID` / `CURRENT_USER_NAME` / `CURRENT_USER_DEPT` / `CURRENT_DEPT_AND_CHILDREN`）。

### 1.2 `ai-agent-service`
- **工具路由红线**：遵循 Ontology-Only 收口，经 `com.aidemo.api.agent.client.PlatformToolExecutor` 调用 `ontology_action_dispatch`（`ai_tool_registry`）。
- **问数编排链路**：
  - `com.aidemo.api.agent.service.AgentOrchestratorService`（`isDatasetSpecialist` 分支）：通过 `loadDatasetDiscovery` / `loadDatasetCognitionCard` 经 `ontology-service` 分页拉取数据集认知卡片，结合 `com.aidemo.api.agent.service.DatasetQuestionParser`（`analyze` / `resolveFilters` / `SemanticRole`）解析时间范围、聚合意图与枚举值。
  - DAG 执行器：`com.aidemo.api.agent.dag.DwNodeExecutor` 通过 `com.aidemo.api.agent.dag.InternalServiceClient`（`SVC_DW = "data-warehouse"`，附带 `PlatformRequestSigner` 签名头与 `TenantContext.Ctx`、`traceId`）直调 `/internal/ontology/entity-query` 与 `/internal/ontology/preview-objects`。

### 1.3 `data-bi`
- **持久化表**（`ops/mysql/init/06a-data-bi.sql`）：`bi_chart_view`（含 `table_id`、`type`、`x_axis`、`y_axis`、`custom_filter`、`advanced_config`、`refresh_enable`、`refresh_time`）、`bi_panel_design`、`bi_panel_filter`、`bi_panel_group`、`bi_panel_published`。
- **免 AI 刷新查询协议**：
  - `com.aidemo.api.bi.controller.ChartController`（`POST /api/bi/chart/data`、`POST /api/bi/chart/drill`、`POST /api/bi/chart/export`）与 `PanelController`
  - 下游客户端：`com.aidemo.api.bi.client.DataWarehouseClient`（`lb://data-warehouse`，附带 `X-Internal-Token` + `X-User-Id` + `X-User-Ts/X-User-Sig`）调用 `data-warehouse` 的 `POST /api/warehouse/chart/data`（`ChartDataRequest` -> `ChartDataVO`）与 `POST /api/warehouse/ai/query`。
  - AI 辅助分析：`AiAnalysisController`（`/api/bi/ai/chart-recommend`、`/data-insights`、`/anomaly-detect`）-> `AiAnalysisServiceImpl`（`assureDatasetAccessible` 归属校验）。
- **兼容扩展方案**：在 `bi_chart_view.advanced_config`（JSON）中新增可选字段 `queryMode`（`"DATASET"` 默认 | `"SEMANTIC_MQL"`）与 `mqlSpec`（存储 MQL JSON），无需修改 `bi_chart_view` 表结构；`ChartDataRequest` 可选扩展 `mql` 对象，当 `queryMode=SEMANTIC_MQL` 时走语义层确定性编译刷新，存量 `DATASET` 看板 100% 不受影响。

### 1.4 `ai-gateway-service`（与 `kb-service` 现状核实）
- **真实接口**：`com.aidemo.api.aigateway.controller.InternalAiController`（`@RequestMapping("/internal/ai/v1")`）提供统一模型网关能力：
  - `POST /internal/ai/v1/embeddings`（`EmbeddingRequest` -> `EmbeddingResponse`）
  - `POST /internal/ai/v1/chat/completions` / `/chat/completions/stream`
  - `POST /internal/ai/v1/rerank`（`RerankRequest` -> `RerankResponse`）
- **关键盘点结论**：`ai-gateway-service` **不包含** Milvus 或 Elasticsearch 混合检索逻辑；Milvus + ES 混合检索目前位于 `kb-service`（`HybridRetrievalStoreClient`、`MilvusVectorWriter`、`EsIndexWriter`），且 `api/data-warehouse/pom.xml` 当前未引入 Milvus/ES 客户端依赖（详见第 5 节待决策项）。

### 1.5 `ontology-service`
- **核心实体**：`OntClass`（对应 ObjectType，含 `code`、`name`、`aliasesJson`、`approvalStatus`）、`OntRelation`（对应 LinkType，含 `code`、`name`、`sourceClassId`、`targetClassId`、`aliasesJson`）、`OntDataBinding`（`ds:<datasetId>`、`primaryKeyField`、`displayField`、`rowScopeField`）、`OntAction`。
- **只读查询接口**（`com.aidemo.api.ontology.controller.OntologyHubController`，`@RequestMapping("/api/ontology")`）：
  - `GET /api/ontology/classes/catalog`（可用本体类目录）
  - `POST /api/ontology/classes/detail`（`IdReq`）
  - `POST /api/ontology/relations/list`（`BindingQueryReq` -> `Result<List<OntRelation>>`）
  - `GET /api/ontology/classes/{code}/semantic-context`
- **轻量对齐结论**：`data-warehouse` 可只读拉取 `classes/catalog` 与 `relations/list` 导入 `sem_relation` 候选边，但 `OntRelation` 仅含 `(sourceClassId, targetClassId, code, name)`，**不含 `cardinality` 与 `join_keys_json`**，导入后默认置为 `DISABLED` 待人工补全或基于 `OntDataBinding.primaryKeyField` / `DwDatasetJoin` 推断确认。

---

## 2. 契约冻结：MQL 协议、响应 DTO 与 Flyway DDL

### 2.1 MQL JSON 协议（v1.0）
与基线完全一致并明确字段校验约束：
- `version`: `"1.0"`
- `metrics[]`: `code`（必填，匹配 `^[a-zA-Z_]\\w{0,63}$`）、`alias`（可选）
- `dimensions[]`: `code`（必填）
- `timeRange`: `dimCode`、`start`、`end`、`granularity`（枚举 `DAY | WEEK | MONTH | QUARTER | YEAR`）、`relativePreset`（可选）
- `filters[]`: `dimCode`、`op`（枚举 `EQ | NEQ | IN | NOT_IN | GT | GTE | LT | LTE | BETWEEN | LIKE`）、`value`
- `having[]`: 指标聚合后过滤条件（结构同 `filters`，`metricCode` 替代 `dimCode`）
- `compare`: `type`（枚举 `NONE | MOM | YOY | WOW`）、`calcMode`（枚举 `RATE | DIFF`）
- `sort[]`: `field`、`direction`（`ASC | DESC`）
- `limit`: 默认 `100`，上限 `1000`（与 `AiDataQueryServiceImpl.MAX_LIMIT` 一致）
- `options`: `includeTotal`（boolean）、`fillEmptyTimeBucket`（boolean）

### 2.2 `QueryResponse` 向后兼容扩展 DTO
在 `com.aidemo.api.warehouse.vo.QueryResponse`（已标注 `@JsonInclude(JsonInclude.Include.NON_NULL)`）中新增以下可选字段，关闭开关或走存量 `DATASET` 链路时保持 `null`（不序列化输出）：
- `querySource`: `String`（`"SEMANTIC"` | `"DATASET"`）
- `appliedMql`: `MqlQuery`（`DATASET` 路径为 `null`）
- `metricDefinitions`: `List<MetricDefinitionMeta>`（`code`, `name`, `formulaDesc`, `unit`）
- `drilldownContext`: `DrilldownContext`（`supported`, `datasetId`, `metricCode`, `appliedFilters`, `timeRange`）
- `ontologyBindings`: `List<OntologyBindingRef>`（`dimCode`, `ontologyObjectCode`）

### 2.3 Flyway 迁移脚本与项目规范适配说明
- **迁移脚本路径**：`api/data-warehouse/src/main/resources/db/migration/V10__20261208_semantic_layer_tables.sql`
- **基线适配清单（相对任务书 DDL 基线，已按 Bean 决议最终冻结）**：
  1. **字符集与排序规则**：全表由 `COLLATE=utf8mb4_0900_ai_ci` 统一适配为项目规范 **`COLLATE=utf8mb4_unicode_ci`**（与 `06b-data-warehouse.sql` 及 `application.yaml` 的 `connectionCollation=utf8mb4_unicode_ci` 一致）。
  2. **主键生成策略**：保持 `id BIGINT NOT NULL`（无 `AUTO_INCREMENT`），业务层统一调用 `IdUtil.nextId()` 生成雪花 ID。
  3. **移除 `tenant_id`**：`data-warehouse` 存量表无 `tenant_id` 列，5 张 `sem_*` 表移除 `tenant_id`，与存量 Dataset 表保持单库一致。
  4. **审计与逻辑删除字段对齐**：
     - 保留 `create_by VARCHAR(64) NOT NULL DEFAULT 'system'`、`update_by VARCHAR(64) NULL`（满足指标变更审计）、`create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP`、`update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP`。
     - `deleted` 统一使用 `TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除标记: 0=正常, 1=已删除'`。
  5. **防软删唯一键冲突**：`data-warehouse` 存量无 `delete_token` 惯例，严禁使用会导致“同编码二次软删报 Duplicate Key”的 `(code, deleted)` 0/1 联合唯一索引；统一改为**普通索引**（`KEY idx_sem_*_code (code, deleted)`）+ **Service 层 `deleted = 0` 唯一性校验**。

```sql
-- V10__20261208_semantic_layer_tables.sql
-- 1. 语义模型表
CREATE TABLE `sem_model` (
    `id`                   BIGINT       NOT NULL COMMENT '雪花主键ID',
    `code`                 VARCHAR(64)  NOT NULL COMMENT '模型唯一编码',
    `name`                 VARCHAR(128) NOT NULL COMMENT '模型中文名称',
    `description`          VARCHAR(512) NULL     COMMENT '业务描述',
    `dataset_id`           BIGINT       NOT NULL COMMENT '绑定的底层 dw_dataset_table.id',
    `ontology_object_code` VARCHAR(64)  NULL     COMMENT '可选：关联的 Ontology OntClass.code',
    `primary_key_col`      VARCHAR(64)  NOT NULL COMMENT '底层数据集主键列名',
    `default_time_col`     VARCHAR(64)  NULL     COMMENT '默认时间分区/统计列名',
    `default_filter_sql`   VARCHAR(512) NULL     COMMENT '模型级固定过滤条件',
    `approval_status`      VARCHAR(32)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PENDING_APPROVAL/PUBLISHED/REJECTED/OFFLINE',
    `version`              INT          NOT NULL DEFAULT 1 COMMENT '发布版本号',
    `approved_by`          VARCHAR(64)  NULL     COMMENT '审批人',
    `approved_at`          DATETIME     NULL     COMMENT '审批时间',
    `create_by`            VARCHAR(64)  NOT NULL DEFAULT 'system' COMMENT '创建人',
    `update_by`            VARCHAR(64)  NULL     COMMENT '更新人',
    `create_time`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`              TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除标记: 0=正常, 1=已删除',
    PRIMARY KEY (`id`),
    KEY `idx_sem_model_code` (`code`, `deleted`),
    KEY `idx_sem_model_dataset` (`dataset_id`, `deleted`),
    KEY `idx_sem_model_ontology` (`ontology_object_code`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='语义层-语义模型定义';

-- 2. 语义维度表
CREATE TABLE `sem_dimension` (
    `id`                   BIGINT       NOT NULL COMMENT '雪花主键ID',
    `model_id`             BIGINT       NOT NULL COMMENT '所属 sem_model.id',
    `code`                 VARCHAR(64)  NOT NULL COMMENT '维度编码',
    `name`                 VARCHAR(128) NOT NULL COMMENT '维度名称',
    `dim_type`             VARCHAR(32)  NOT NULL COMMENT 'TIME/CATEGORICAL/HIERARCHY/GEO/ENTITY_ID',
    `expr`                 VARCHAR(255) NOT NULL COMMENT '物理列名或 Doris 维度表达式',
    `data_type`            VARCHAR(32)  NOT NULL DEFAULT 'STRING' COMMENT 'STRING/DATE/DATETIME/BIGINT/INT',
    `is_common`            TINYINT      NOT NULL DEFAULT 0 COMMENT '是否公共一致性维度',
    `conformed_key`        VARCHAR(64)  NULL     COMMENT '跨模型公共维度对齐键',
    `ontology_object_code` VARCHAR(64)  NULL     COMMENT '可选：维度对应的 Ontology 对象编码',
    `dict_mapping_json`    JSON         NULL     COMMENT '枚举值语义映射',
    `rls_policy_key`       VARCHAR(64)  NULL     COMMENT '关联的 RBAC 行级权限策略键',
    `synonyms_json`        JSON         NULL     COMMENT '同义词列表 JSON Array',
    `description`          VARCHAR(512) NULL     COMMENT '维度业务说明',
    `status`               VARCHAR(32)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
    `create_by`            VARCHAR(64)  NOT NULL DEFAULT 'system' COMMENT '创建人',
    `update_by`            VARCHAR(64)  NULL     COMMENT '更新人',
    `create_time`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`              TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    PRIMARY KEY (`id`),
    KEY `idx_sem_dim_model_code` (`model_id`, `code`, `deleted`),
    KEY `idx_sem_dim_conformed` (`conformed_key`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='语义层-维度定义';

-- 3. 语义指标表
CREATE TABLE `sem_metric` (
    `id`                     BIGINT       NOT NULL COMMENT '雪花主键ID',
    `code`                   VARCHAR(64)  NOT NULL COMMENT '指标唯一编码',
    `name`                   VARCHAR(128) NOT NULL COMMENT '指标中文名称',
    `metric_type`            VARCHAR(32)  NOT NULL COMMENT 'ATOMIC/DERIVED/RATIO',
    `model_id`               BIGINT       NULL     COMMENT 'ATOMIC/DERIVED 必填；跨模型 RATIO 可为空',
    `agg_type`               VARCHAR(32)  NULL     COMMENT 'SUM/COUNT/COUNT_DISTINCT/AVG/MAX/MIN/CUSTOM',
    `agg_expr`               VARCHAR(512) NOT NULL COMMENT '聚合列名或指标公式',
    `filter_expr`            VARCHAR(512) NULL     COMMENT '派生指标固化业务过滤条件',
    `ref_metric_codes_json`  JSON         NULL     COMMENT '依赖的底层指标编码列表',
    `allowed_dim_codes_json` JSON         NULL     COMMENT '允许下钻/分组的维度编码白名单',
    `time_dim_code`          VARCHAR(64)  NULL     COMMENT '默认绑定的时间维度编码',
    `unit`                   VARCHAR(32)  NULL     COMMENT '展示单位',
    `precision_scale`        TINYINT      NOT NULL DEFAULT 2 COMMENT '小数保留位数',
    `formula_desc`           VARCHAR(512) NULL     COMMENT '口径说明',
    `drilldown_columns_json` JSON         NULL     COMMENT '下钻明细默认展示的底层 Dataset 列清单',
    `synonyms_json`          JSON         NULL     COMMENT '同义词列表 JSON Array',
    `approval_status`        VARCHAR(32)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PENDING_APPROVAL/PUBLISHED/REJECTED/OFFLINE',
    `version`                INT          NOT NULL DEFAULT 1 COMMENT '版本号',
    `approved_by`            VARCHAR(64)  NULL     COMMENT '审批人',
    `approved_at`            DATETIME     NULL     COMMENT '审批时间',
    `create_by`              VARCHAR(64)  NOT NULL DEFAULT 'system' COMMENT '创建人',
    `update_by`              VARCHAR(64)  NULL     COMMENT '更新人',
    `create_time`            DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`            DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`                TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    PRIMARY KEY (`id`),
    KEY `idx_sem_metric_code` (`code`, `deleted`),
    KEY `idx_sem_metric_model` (`model_id`, `deleted`),
    KEY `idx_sem_metric_status` (`approval_status`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='语义层-指标定义';

-- 4. 语义模型关联拓扑表
CREATE TABLE `sem_relation` (
    `id`                 BIGINT      NOT NULL COMMENT '雪花主键ID',
    `code`               VARCHAR(64) NOT NULL COMMENT '关系唯一编码',
    `left_model_id`      BIGINT      NOT NULL COMMENT '左模型 sem_model.id',
    `right_model_id`     BIGINT      NOT NULL COMMENT '右模型 sem_model.id',
    `join_type`          VARCHAR(16) NOT NULL DEFAULT 'LEFT' COMMENT 'LEFT/INNER',
    `cardinality`        VARCHAR(16) NULL     COMMENT '1:1/N:1/1:N/N:M (启用前必填)',
    `join_keys_json`     JSON        NULL     COMMENT '关联键映射 [{"leftCol":"dept_id","rightCol":"id"}] (启用前必填)',
    `ontology_link_code` VARCHAR(64) NULL     COMMENT '可选：来源 Ontology OntRelation.code',
    `source_type`        VARCHAR(32) NOT NULL DEFAULT 'MANUAL' COMMENT 'MANUAL/ONTOLOGY_SYNC',
    `status`             VARCHAR(32) NOT NULL DEFAULT 'DISABLED' COMMENT 'ACTIVE/DISABLED',
    `create_by`          VARCHAR(64) NOT NULL DEFAULT 'system' COMMENT '创建人',
    `update_by`          VARCHAR(64) NULL     COMMENT '更新人',
    `create_time`        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`            TINYINT     NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    PRIMARY KEY (`id`),
    KEY `idx_sem_rel_code` (`code`, `deleted`),
    KEY `idx_sem_rel_models` (`left_model_id`, `right_model_id`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='语义层-模型关联图(Join Graph)';

-- 5. 标准问答对与回归评测集表
CREATE TABLE `sem_golden_qa` (
    `id`                      BIGINT       NOT NULL COMMENT '雪花主键ID',
    `question`                VARCHAR(512) NOT NULL COMMENT '标准业务问法',
    `normalized_question`     VARCHAR(512) NULL     COMMENT '标准化改写后的问题',
    `route_type`              VARCHAR(32)  NOT NULL COMMENT 'SEMANTIC/DATASET/DRILLDOWN',
    `expected_mql_json`       JSON         NULL     COMMENT '预期 MQL',
    `expected_sql`            TEXT         NULL     COMMENT '预期参考 SQL',
    `target_model_codes_json` JSON         NULL     COMMENT '涉及的语义模型编码列表',
    `target_dataset_id`       BIGINT       NULL     COMMENT '涉及的 Dataset ID',
    `tags_json`               JSON         NULL     COMMENT '标签',
    `verified_by`             VARCHAR(64)  NULL     COMMENT '人工校验人',
    `verified_at`             DATETIME     NULL     COMMENT '校验时间',
    `hit_count`               BIGINT       NOT NULL DEFAULT 0 COMMENT 'Few-shot 命中次数',
    `is_regression_case`      TINYINT      NOT NULL DEFAULT 1 COMMENT '是否纳入回归评测集',
    `status`                  VARCHAR(32)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
    `create_by`               VARCHAR(64)  NOT NULL DEFAULT 'system' COMMENT '创建人',
    `update_by`               VARCHAR(64)  NULL     COMMENT '更新人',
    `create_time`             DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`             DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`                 TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    PRIMARY KEY (`id`),
    KEY `idx_sem_qa_route` (`route_type`, `status`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='语义层-标准问答对与回归评测集';
```

---

## 3. 双路路由与编译设计

### 3.1 混合召回（Milvus + ES）索引结构与 Top-K 注入策略
- **索引对象**：`sem_metric`（`name`, `code`, `synonyms_json`, `formula_desc`）、`sem_dimension`（`name`, `code`, `synonyms_json`, `dict_mapping_json`）、`sem_golden_qa`（`question`）。
- **ES 索引（`sem_term_idx`）**：字段 `{ tenant_id, doc_type(METRIC|DIM|ENUM|QA), ref_code, model_id, text, synonyms[], status }`，使用 IK/BM25 精确匹配编码、黑话同义词与枚举值。
- **Milvus Collection（`sem_term_vec`）**：标量 `{ id, tenant_id, doc_type, ref_code, model_id }` + `vector(FloatVec)`（向量由 `ai-gateway-service` `/internal/ai/v1/embeddings` 生成）。
- **RRF 融合与 Top-K 注入**：单次问数先做意图粗判；若 `askdata.semantic.enabled=true` 且召回置信度过阈值，按 RRF 融合取 Top-10 指标、Top-15 维度、Top-3 `sem_golden_qa` Few-shot 注入 NL2MQL Prompt；未命中指标或显式要求“明细/导出原表”时路由至 `DATASET` 兜底轨。

### 3.2 `SemanticQueryCompiler` 编译规则
1. **单模型编译**：校验 `metrics` 均处于 `PUBLISHED` 且所选 `dimensions` 在 `allowed_dim_codes_json` 白名单内；将 `filter_expr` 与 `default_filter_sql` 注入 `WHERE`；按 `granularity` 映射 Doris `DATE_TRUNC` / `DATE_FORMAT`；`compare`（`MOM/YOY/WOW`）编译为两期 `UNION ALL` 或窗口函数 `LAG` 计算 `RATE/DIFF`。
2. **Multi-fact 1:N 防扇出 CTE 编译**：
   - 当 `metrics` 跨 ≥2 个 `sem_model` 或 `RATIO` 指标分子分母分属不同事实表时，通过 `sem_relation` 寻路；
   - 若路径存在 `1:N` / `N:M` 边，**严禁直接 `JOIN` 后聚合**，必须先按 `conformed_key`（公共维度对齐键）与目标 `dimensions` 对各事实模型分别生成 `WITH cte_m1 AS (SELECT conformed_key, ... AGG(...) FROM ... GROUP BY ...)` 预聚合 CTE，再在最外层按 `conformed_key` 做 `FULL/LEFT JOIN` 并执行最终比率公式 `${a} / NULLIF(${b}, 0)`。
3. **最终 SQL 校验**：编译输出仍经 `BiSqlValidator#validate` 二次 AST 校验后交 `DorisReadOnlyJdbcClient` 参数化执行。

### 3.3 与现有 RBAC/RLS 权限拦截对接点
- 复用 `SqlParamInjector#loadUser(Long userId)` 获取 `UserContext(userId, deptId, deptIds)`。
- 编译阶段扫描所涉 `sem_dimension.rls_policy_key`：
  - `CURRENT_USER_DEPT` -> 注入 `dim_expr = ?`（绑定 `deptId`）；
  - `CURRENT_DEPT_AND_CHILDREN` -> 注入 `dim_expr IN (?, ...)`（绑定 `deptIds`）；
  - `CURRENT_USER_ID` -> 注入 `dim_expr = ?`（绑定 `userId`）。
- 与 `QueryRequest` / `ChartDataController` 一致：在 `data-warehouse` 侧强制基于认证身份注入，不信任前端透传的部门范围。

### 3.4 Semantic -> Dataset 下钻参数映射
- 响应体返回 `drilldownContext`：
  - `datasetId` = `sem_metric.model_id -> sem_model.dataset_id`
  - `appliedFilters` = 合并 `sem_model.default_filter_sql` 语义条件 + `sem_metric.filter_expr` 解析条件 + 用户本次 MQL `filters`（物理列名取 `sem_dimension.expr`）+ 点击维度键值
  - `timeRange` = MQL `timeRange` 映射物理时间列 `sem_dimension.expr`
  - `fields` = `sem_metric.drilldown_columns_json`
- 前端/Agent 携带 `drilldownContext` 直接调用存量 `POST /api/warehouse/ai/query`（`DATASET` 轨）获取明细行，若 `ontologyBindings` 非空则可无缝唤起 `ontology_action_dispatch`。

---

## 4. 分批实施白名单（Batch 1 ~ Batch 4）

> 注意：以下所有业务代码修改均需在开工前完成 Phase 0 Jira 绑定与 GitNexus `impact` 分析。

- **Batch 1：DDL 落盘与语义元数据 CRUD（`data-warehouse`）**
  - 新增：`api/data-warehouse/src/main/resources/db/migration/V10__20261208_semantic_layer_tables.sql`
  - 新增：`entity/SemModel.java`, `SemDimension.java`, `SemMetric.java`, `SemRelation.java`, `SemGoldenQa.java` 及对应 `mapper/*`、`service/*`、`controller/SemanticMetaController.java`
  - 同步：`docs/architecture/data/DICTIONARY.md`、`docs/diagrams/db-er.drawio`
  - 验收：`mvn -pl api/data-warehouse test-compile` + Flyway 迁移校验
- **Batch 2：`SemanticQueryCompiler` 与双轨问数开关（`data-warehouse`）**
  - 新增：`semantic/MqlQuery.java`, `SemanticQueryCompiler.java`, `SemanticRouteService.java`
  - 修改：`vo/QueryResponse.java`, `service/impl/AiDataQueryServiceImpl.java`, `controller/AiDataQueryController.java`, `application.yaml`（默认 `askdata.semantic.enabled=false`）
  - 验收：`SemanticQueryCompilerTest`（单模型 / 同环比 / 1:N 防扇出 CTE / RLS 注入 / 开关关闭回归）
- **Batch 3：混合检索接入与 Ontology 同步（`data-warehouse` / `kb-service` 或直连）**
  - 新增：`SemanticIndexSyncService.java`, `OntologyRelationSyncService.java`（调用 `ontology-service` 只读接口）
  - 验收：混合召回集成测试 & Ontology 关系导入单测
- **Batch 4：BI 看板与 Agent 协同对接（`data-bi` / `ai-agent-service`）**
  - 修改：`api/data-bi/.../DataWarehouseClient.java`, `ChartController.java`（支持 `SEMANTIC_MQL` 免 AI 刷新）
  - 修改：`api/ai-agent-service/.../AgentOrchestratorService.java`（消费 `drilldownContext` 与 `ontologyBindings`）
  - 验收：全链路回归测试 & Sonar 门禁

---

## 5. 已冻结决策记录（Batch 1 启动前 Bean 拍板）

1. **【架构决策 — 已拍板方案 A】混合检索宿主与降级兜底**：
   - 由 `kb-service` 暴露独立的内部语义元数据混合索引/检索接口（`POST /internal/kb/semantic-index/upsert`、`delete`、`search`，复用 `PlatformRequestSigner` 签名鉴权），通过 `bizScene = SEMANTIC_LAYER` 使用**完全独立的 Milvus Collection（`sem_meta_vec`）与 ES Index（`sem_meta_idx`）**，严禁污染现有知识库文档/Wiki 检索逻辑。
   - `data-warehouse` 不新增 Milvus/ES SDK 依赖，定义 `SemanticRetrievalClient` 接口通过内部签名 HTTP + 严格超时调用 `kb-service`，并内置降级策略（`kb-service` 不可用时自动降级到 Redis/DB 关键词与同义词匹配）。
2. **【数据规范决策 — 已拍板】`sem_*` 5 张表字段规范**：
   - 严格对齐 `data-warehouse` 现有规范：`utf8mb4_unicode_ci`、雪花 ID（`IdUtil.nextId()`）、逻辑删除 `deleted`、审计字段 `create_by / update_by / create_time / update_time`；**移除 `tenant_id`**；软删唯一性采用**普通索引 + Service 层 `deleted = 0` 校验**，杜绝 `(code, deleted)` 0/1 二次软删冲突。
3. **【Ontology 同步决策 — 已拍板】`OntRelation` 导入激活策略**：
   - 导入 `sem_relation` 时默认置 `status = 'DISABLED'`，优先基于 `OntDataBinding.primaryKeyField` / `DwDatasetJoin` 推断预填关联键，启用前强制校验 `cardinality` 与 `join_keys_json` 非空合法（导入联动在 Batch 3 实现，Batch 1 落地启用校验）。

---

## 6. Batch 4 收口：前端路由映射、菜单 SQL 与灰度上线指南

### 6.1 前端路由与后端 API 映射
- **前端路由**：`warehouse/semantic`（微应用 `data-warehouse`，组件 `SemanticLayerManage.vue`，权限码 `warehouse:semantic:manage`）
  - 模型/维度/指标/关联 CRUD & 审批：`POST /api/warehouse/semantic/{models,dimensions,metrics,relations,golden-qa}/*`
  - 一键初始化：`POST /api/warehouse/semantic/models/init-from-dataset`
  - 本体导入：`POST /api/warehouse/semantic/relations/import-from-ontology`
  - 索引补偿：`POST /api/warehouse/semantic/query/sync-replay`
- **问数与 BI 组件**：
  - `web/apps/agent/src/components/SemanticProvenanceBar.vue`：渲染 `querySource` 溯源徽章与明细下钻抽屉（`POST /api/warehouse/semantic/query/drilldown`）
  - `web/apps/data-bi/src/pages/BiViewPanel.vue` & `BiDashboardEditor.vue`：识别并保留 `advancedConfig.queryMode='SEMANTIC_MQL'` 与 `mqlSpec`，免 AI 刷新走 `/api/bi/chart/{data,drill,export}` -> `/internal/warehouse/semantic/{mql,drilldown}`

### 6.2 `sys_menu` 与角色授权 SQL（已核验 `admin-api` 真实表结构，可直接在 MySQL 8 幂等执行）
> 核验依据：[01-schema.sql](../../ops/mysql/init/01-schema.sql)、[02-seed-core.sql](../../ops/mysql/init/02-seed-core.sql) 与 `SysMenu.java` / `SysPermission.java`：`sys_menu` 无 `perms`/`order_num` 列，采用 `menu_type`（`0=目录,1=菜单`）、`sort_order`、`status`（`1=正常`）、`visible`（`1=显示`）、`deleted`（`0=未删除`）；权限编码统一落 `sys_permission` 并通过 `sys_role_menu` / `sys_role_permission` 授权给超级管理员 `role_id = 1`。

```sql
SET NAMES utf8mb4;

-- 1. 定位「数据仓库」父菜单（02-seed-core.sql 中 id=850, path=''）
SET @dw_parent_id = NULL;
SELECT `id` INTO @dw_parent_id
FROM `sys_menu`
WHERE `menu_name` = '数据仓库' AND `parent_id` = 0 AND `deleted` = 0
LIMIT 1;
SET @dw_parent_id = COALESCE(@dw_parent_id, 850);

-- 2. 幂等插入「语义层管理」子菜单（小整数 ID 861，规避 JS Number.MAX_SAFE_INTEGER 精度风险与 MySQL Error 1093）
INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `icon`, `sort_order`, `status`, `visible`, `deleted`)
SELECT 861, @dw_parent_id, '语义层管理', 1, '/warehouse/semantic', 'views/warehouse/semantic/index', 'DataAnalysis', 6, 1, 1, 0
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `sys_menu` WHERE `path` = '/warehouse/semantic' AND `deleted` = 0
);

SET @sem_menu_id = NULL;
SELECT `id` INTO @sem_menu_id
FROM `sys_menu`
WHERE `path` = '/warehouse/semantic' AND `deleted` = 0
LIMIT 1;

-- 3. 幂等插入页面权限（perm_type=0，左侧菜单可见性）与管理权限（perm_type=1，对齐 routes.js meta.perm）
INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 1450, @sem_menu_id, '语义层管理页面', 'warehouse:semantic:view', 0, '/api/warehouse/semantic/**', '数据仓库-语义层管理页面访问', 1, 0
FROM DUAL
WHERE @sem_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'warehouse:semantic:view' AND `deleted` = 0);

INSERT INTO `sys_permission` (`id`, `menu_id`, `perm_name`, `perm_code`, `perm_type`, `api_path`, `description`, `status`, `deleted`)
SELECT 1451, @sem_menu_id, '语义层管理', 'warehouse:semantic:manage', 1, '/api/warehouse/semantic/**', '数据仓库-语义模型/维度/指标/关联/Golden QA 全量管理与审批', 1, 0
FROM DUAL
WHERE @sem_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code` = 'warehouse:semantic:manage' AND `deleted` = 0);

-- 4. 绑定超级管理员角色（role_id = 1, SUPER_ADMIN），使用变量规避 Error 1093
SET @max_rm_id = (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_menu`);
INSERT INTO `sys_role_menu` (`id`, `role_id`, `menu_id`)
SELECT @max_rm_id + 1, 1, @sem_menu_id
FROM DUAL
WHERE @sem_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_id` = 1 AND `menu_id` = @sem_menu_id);

SET @max_rp_id = (SELECT COALESCE(MAX(`id`), 0) FROM `sys_role_permission`);
INSERT INTO `sys_role_permission` (`id`, `role_id`, `permission_id`)
SELECT @max_rp_id + ROW_NUMBER() OVER (ORDER BY p.`id`), 1, p.`id`
FROM `sys_permission` p
WHERE p.`perm_code` IN ('warehouse:semantic:view', 'warehouse:semantic:manage')
  AND p.`deleted` = 0
  AND NOT EXISTS (SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_id` = 1 AND rp.`permission_id` = p.`id`);
```

### 6.3 灰度上线检查清单（`askdata.semantic.enabled=true`）
1. **数据库迁移**：确认 `data_warehouse` 库已执行 `V10__20261208_semantic_layer_tables.sql`。
2. **索引通道就绪**：确认 `kb-service` 已上线 `/internal/kb/semantic-index/{upsert,delete,search}`，且 `sem_meta_vec` / `sem_meta_idx` 读写正常。
3. **首批核心资产发布**：在「语义层管理」页通过「从 Dataset 一键初始化」创建首批核心模型，配置维度/指标并审批流转至 `PUBLISHED`，触发索引同步。
4. **灰度切流**：在测试/灰度实例将 `ASKDATA_SEMANTIC_ENABLED=true`（即 `askdata.semantic.enabled=true`），验证统计问数返回 `querySource=SEMANTIC`、明细探索平滑回退 `DATASET`。
5. **BI 免 AI 刷新验证**：验证配置 `queryMode=SEMANTIC_MQL` 的看板图表在无 LLM 调用下正常刷新、筛选、下钻与导出。

### 6.4 Git 提交分离清单（Batch 0 ~ Batch 4，已按真实 `git diff` 核验纠偏）

> [!WARNING]
> **Flyway `V9` / `V10` 顺序门禁**：`api/data-warehouse/src/main/resources/application.yaml` 中 `spring.flyway.out-of-order: false`。`V9__20261207_sync_task_column_policies.sql`（清单 B）与 `V10__20261208_semantic_layer_tables.sql`（清单 A）无表结构依赖，但若 `V10` 先于 `V9` 合入并迁移，后续合入 `V9` 将触发 Flyway out-of-order 报错。**建议**：先合入 `V9` 所在批次后再合入本批 `V10`，或在独立发布分支将本批脚本顺延/临时对齐版本号。
> **清单 A → 清单 B 隐式依赖（已核验检出 1 处）**：`SemanticGuardrailService.java` 调用了 `DorisReadOnlyJdbcClient.setTraceId/clearTraceId`（`DorisReadOnlyJdbcClient.java` 当前位于清单 B）。单独提交清单 A 时须前置合入 `DorisReadOnlyJdbcClient.java`（及 `DorisTraceIdFilter.java`），或暂删 `SemanticGuardrailService` 中的静态调用。
> **DAG 底座依赖提示**：`DwNodeExecutor.java` 为未跟踪文件（原属 `ADV-246` DAG 底座，Batch 3 在其上扩展了 `executeSemanticMqlQuery` 等语义层逻辑），若单独提交语义层批次需连同 `com.aidemo.api.agent.dag` 底座一并合入，或拆至 `ADV-246` 之后提交。

- **清单 A（本次语义层升级应提交文件）**：
  - `data-warehouse` 底座、编译、路由与单测：
    - `api/data-warehouse/src/main/resources/db/migration/V10__20261208_semantic_layer_tables.sql`
    - `api/data-warehouse/src/main/resources/application.yaml`（纯本次：`warehouse.kb.base-url`、`warehouse.ontology.base-url`、`askdata.semantic.enabled`）
    - `api/data-warehouse/src/main/resources/mapper/SemModelMapper.xml`、`SemDimensionMapper.xml`、`SemMetricMapper.xml`、`SemRelationMapper.xml`、`SemGoldenQaMapper.xml`
    - `api/data-warehouse/src/main/java/com/aidemo/api/warehouse/DataWarehouseApplication.java`（`@MapperScan` 扩展双包扫描）
    - `api/data-warehouse/src/main/java/com/aidemo/api/warehouse/semantic/**`（含 Hotfix-1 新增 `metadata/service/SemanticAccessGuard.java`）
    - `api/data-warehouse/src/main/java/com/aidemo/api/warehouse/util/BiSqlValidator.java`（已核验仅含 Hotfix-1 `validateWithAllowedTables` / `validateSemanticExpression` 增量，无清单 B 夹带）
    - `api/data-warehouse/src/main/java/com/aidemo/api/warehouse/service/impl/AiDataQueryServiceImpl.java`、`vo/QueryRequest.java`、`vo/QueryResponse.java`
    - `api/data-warehouse/src/test/java/com/aidemo/api/warehouse/semantic/**`（含 `SemanticAccessGuardTest`、`SemanticQueryCompilerTest`、`SemanticGoldenQaRegressionTest` 等全部新增/加固单测）
  - `kb-service` 独立 `SEMANTIC_LAYER` 通道：
    - `api/kb-service/src/main/java/com/aidemo/api/kb/internal/semantic/**`
    - `api/kb-service/src/test/java/com/aidemo/api/kb/internal/semantic/InternalKbSemanticControllerTest.java`
  - `data-bi` & `ai-agent-service` 跨服务联动：
    - `api/data-bi/src/main/java/com/aidemo/api/bi/client/DataWarehouseClient.java`、`controller/ChartController.java`、`service/SemanticChartRefreshHelper.java`
    - `api/data-bi/src/test/java/com/aidemo/api/bi/service/SemanticChartRefreshHelperTest.java`
    - `api/ai-agent-service/src/main/java/com/aidemo/api/agent/service/ToolResultTrimmer.java`（纯本次）
    - `api/ai-agent-service/src/main/java/com/aidemo/api/agent/dag/DwNodeExecutor.java`（含 `ADV-246` 底座 + Batch 3 语义扩展）
    - `api/ai-agent-service/src/test/java/com/aidemo/api/agent/dag/DwSemanticPropagationTest.java`（纯本次）
  - 前端（Vue 3 + Element Plus）：
    - `web/apps/data-warehouse/src/api/semantic.js`、`pages/SemanticLayerManage.vue`、`routes.js`
    - `web/apps/agent/src/components/SemanticProvenanceBar.vue`、`pages/AgentWorkbench.vue`
    - `web/apps/data-bi/src/pages/BiViewPanel.vue`、`pages/BiDashboardEditor.vue`
  - 规范与设计文档：
    - `.agent/rules/data-warehouse-standards.md`、`.agent/rules/ontology-agent-skill-standards.md`
    - `docs/design/semantic-layer-upgrade.md`
- **清单 B（仓库原有未提交变更，已剔除并切勿混入本次提交）**：
  - `api/ai-agent-service` 存量：`PlatformToolExecutor.java`、`AiAgentProperties.java`、`AgentDtos.java`、`AgentOrchestratorService.java`、`AgentOrchestratorServiceTest.java`、`AiGatewayClient.java`、`PlatformRequestSigner.java`、`AgentRunController.java`、`ChatInterrupt*`、`PendingAction*`、`application.yaml` 等；
  - 文档存量：`docs/architecture/data/DICTIONARY.md`（仅含 `ADV-246` 与 `V19`）、`docs/diagrams/db-er.drawio`（仅含 `V19` `kb_*` 表）；
  - 其余模块存量：`api/admin-api/**`、`api/admin-auth/**`、`api/ai-gateway-service/**`、`api/ontology-service/**`、`gateway/**`、`quality/**`、`docs/runbooks/**`、`data-warehouse` 非语义层增量（含 `V9__20261207_sync_task_column_policies.sql`）、`kb-service` 非 `internal/semantic` 增量、`web/packages/shared/**`、`ColumnPolicyTable.vue`。
