-- ============================================================================
-- V10: 企业智能中枢语义层（Semantic Layer）5 张核心元数据表
-- 对齐 data-warehouse 规范：utf8mb4_unicode_ci、雪花 ID、无 tenant_id、
-- create_by/update_by/create_time/update_time、逻辑删除 deleted + 普通索引防二次软删冲突
-- ============================================================================

-- 1. 语义模型表（强绑定 Dataset，可选绑定 Ontology 对象）
CREATE TABLE `sem_model` (
    `id`                   BIGINT       NOT NULL COMMENT '雪花主键ID',
    `code`                 VARCHAR(64)  NOT NULL COMMENT '模型唯一编码',
    `name`                 VARCHAR(128) NOT NULL COMMENT '模型中文名称',
    `description`          VARCHAR(512) NULL     COMMENT '业务描述',
    `dataset_id`           BIGINT       NOT NULL COMMENT '绑定的底层 dw_dataset_table.id',
    `ontology_object_code` VARCHAR(64)  NULL     COMMENT '可选：关联的 Ontology OntClass.code',
    `primary_key_col`      VARCHAR(64)  NOT NULL COMMENT '底层数据集主键列名',
    `default_time_col`     VARCHAR(64)  NULL     COMMENT '默认时间分区/统计列名',
    `default_filter_sql`   VARCHAR(512) NULL     COMMENT '模型级固定过滤条件(如排除测试数据)',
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

-- 2. 语义维度表（支持公共维度对齐、枚举值映射、RLS策略与本体对象绑定）
CREATE TABLE `sem_dimension` (
    `id`                   BIGINT       NOT NULL COMMENT '雪花主键ID',
    `model_id`             BIGINT       NOT NULL COMMENT '所属 sem_model.id',
    `code`                 VARCHAR(64)  NOT NULL COMMENT '维度编码',
    `name`                 VARCHAR(128) NOT NULL COMMENT '维度名称',
    `dim_type`             VARCHAR(32)  NOT NULL COMMENT 'TIME/CATEGORICAL/HIERARCHY/GEO/ENTITY_ID',
    `expr`                 VARCHAR(255) NOT NULL COMMENT '物理列名或 Doris 维度表达式',
    `data_type`            VARCHAR(32)  NOT NULL DEFAULT 'STRING' COMMENT 'STRING/DATE/DATETIME/BIGINT/INT',
    `is_common`            TINYINT      NOT NULL DEFAULT 0 COMMENT '是否公共一致性维度',
    `conformed_key`        VARCHAR(64)  NULL     COMMENT '跨模型公共维度对齐键(如 dept_id/stat_date)',
    `ontology_object_code` VARCHAR(64)  NULL     COMMENT '可选：维度对应的 Ontology 对象编码(用于下钻转Action)',
    `dict_mapping_json`    JSON         NULL     COMMENT '枚举值语义映射(如 {"高风险":3,"中风险":2})',
    `rls_policy_key`       VARCHAR(64)  NULL     COMMENT '关联的 RBAC 行级权限策略键',
    `synonyms_json`        JSON         NULL     COMMENT '同义词列表 JSON Array',
    `description`          VARCHAR(512) NULL     COMMENT '维度业务说明',
    `status`               VARCHAR(32)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
    `create_by`            VARCHAR(64)  NOT NULL DEFAULT 'system' COMMENT '创建人',
    `update_by`            VARCHAR(64)  NULL     COMMENT '更新人',
    `create_time`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`              TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除标记: 0=正常, 1=已删除',
    PRIMARY KEY (`id`),
    KEY `idx_sem_dim_model_code` (`model_id`, `code`, `deleted`),
    KEY `idx_sem_dim_conformed` (`conformed_key`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='语义层-维度定义';

-- 3. 语义指标表（支持原子指标、派生指标、跨模型复合比率指标）
CREATE TABLE `sem_metric` (
    `id`                     BIGINT       NOT NULL COMMENT '雪花主键ID',
    `code`                   VARCHAR(64)  NOT NULL COMMENT '指标唯一编码',
    `name`                   VARCHAR(128) NOT NULL COMMENT '指标中文名称',
    `metric_type`            VARCHAR(32)  NOT NULL COMMENT 'ATOMIC/DERIVED/RATIO',
    `model_id`               BIGINT       NULL     COMMENT 'ATOMIC/DERIVED 必填；跨模型 RATIO 可为空',
    `agg_type`               VARCHAR(32)  NULL     COMMENT 'SUM/COUNT/COUNT_DISTINCT/AVG/MAX/MIN/CUSTOM',
    `agg_expr`               VARCHAR(512) NOT NULL COMMENT '聚合列名或指标公式(如 metric_a / NULLIF(metric_b, 0))',
    `filter_expr`            VARCHAR(512) NULL     COMMENT '派生指标固化业务过滤条件(如 risk_level = 3)',
    `ref_metric_codes_json`  JSON         NULL     COMMENT '派生/复合指标依赖的底层指标编码列表',
    `allowed_dim_codes_json` JSON         NULL     COMMENT '允许下钻/分组的维度编码白名单',
    `time_dim_code`          VARCHAR(64)  NULL     COMMENT '默认绑定的时间维度编码',
    `unit`                   VARCHAR(32)  NULL     COMMENT '展示单位(个/人/次/%/ms)',
    `precision_scale`        TINYINT      NOT NULL DEFAULT 2 COMMENT '小数保留位数',
    `formula_desc`           VARCHAR(512) NULL     COMMENT '面向业务展示的口径说明',
    `drilldown_columns_json` JSON         NULL     COMMENT '下钻明细时默认展示的底层 Dataset 列清单',
    `synonyms_json`          JSON         NULL     COMMENT '同义词/业务黑话列表 JSON Array',
    `approval_status`        VARCHAR(32)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PENDING_APPROVAL/PUBLISHED/REJECTED/OFFLINE',
    `version`                INT          NOT NULL DEFAULT 1 COMMENT '版本号',
    `approved_by`            VARCHAR(64)  NULL     COMMENT '审批人',
    `approved_at`            DATETIME     NULL     COMMENT '审批时间',
    `create_by`              VARCHAR(64)  NOT NULL DEFAULT 'system' COMMENT '创建人',
    `update_by`              VARCHAR(64)  NULL     COMMENT '更新人',
    `create_time`            DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`            DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`                TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除标记: 0=正常, 1=已删除',
    PRIMARY KEY (`id`),
    KEY `idx_sem_metric_code` (`code`, `deleted`),
    KEY `idx_sem_metric_model` (`model_id`, `deleted`),
    KEY `idx_sem_metric_status` (`approval_status`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='语义层-指标定义';

-- 4. 语义模型关联拓扑表（Join Graph，支持防扇出寻路与 Ontology LinkType 导入）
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
    `deleted`            TINYINT     NOT NULL DEFAULT 0 COMMENT '逻辑删除标记: 0=正常, 1=已删除',
    PRIMARY KEY (`id`),
    KEY `idx_sem_rel_code` (`code`, `deleted`),
    KEY `idx_sem_rel_models` (`left_model_id`, `right_model_id`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='语义层-模型关联图(Join Graph)';

-- 5. 标准问答对与回归评测集表（Few-shot 样本 + CI 准确率评测）
CREATE TABLE `sem_golden_qa` (
    `id`                      BIGINT       NOT NULL COMMENT '雪花主键ID',
    `question`                VARCHAR(512) NOT NULL COMMENT '标准业务问法',
    `normalized_question`     VARCHAR(512) NULL     COMMENT '标准化改写后的问题',
    `route_type`              VARCHAR(32)  NOT NULL COMMENT 'SEMANTIC/DATASET/DRILLDOWN',
    `expected_mql_json`       JSON         NULL     COMMENT '预期 MQL (SEMANTIC 路径)',
    `expected_sql`            TEXT         NULL     COMMENT '预期参考 SQL (DATASET 路径或编译基准)',
    `target_model_codes_json` JSON         NULL     COMMENT '涉及的语义模型编码列表',
    `target_dataset_id`       BIGINT       NULL     COMMENT '涉及的 Dataset ID',
    `tags_json`               JSON         NULL     COMMENT '标签(如 同环比/跨模型/权限隔离)',
    `verified_by`             VARCHAR(64)  NULL     COMMENT '人工校验人',
    `verified_at`             DATETIME     NULL     COMMENT '校验时间',
    `hit_count`               BIGINT       NOT NULL DEFAULT 0 COMMENT 'Few-shot 命中次数',
    `is_regression_case`      TINYINT      NOT NULL DEFAULT 1 COMMENT '是否纳入回归评测集',
    `status`                  VARCHAR(32)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
    `create_by`               VARCHAR(64)  NOT NULL DEFAULT 'system' COMMENT '创建人',
    `update_by`               VARCHAR(64)  NULL     COMMENT '更新人',
    `create_time`             DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`             DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`                 TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除标记: 0=正常, 1=已删除',
    PRIMARY KEY (`id`),
    KEY `idx_sem_qa_route` (`route_type`, `status`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='语义层-标准问答对与回归评测集';
