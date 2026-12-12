# 数据图谱（实体对齐）设计

- 日期：2026-12-12
- 范围：`rust/domains/data-warehouse`（data-core，9087）+ `rust/domains/data-bi` + `web/apps/data-warehouse` + `ops/mysql`
- 状态：已定稿（已实现，待沙箱验收）

## 1. 背景与目标

不同数据集里，同一个现实对象有不同叫法。例如合同表写“国网总部”，项目表写“国家电网中心”，人员表写“国家电网公司”，实际都是同一家单位。

现状后果：
- BI 图表按原始值 `GROUP BY`，同一单位拆成多根柱子，数字口径错误。
- AI 问数时，用户说“国网总部”，只能命中一种写法，漏数。

目标：
1. 建一份“标准实体 ← 别名 ← 出现位置”的数据图谱，可视化浏览和人工维护。
2. **查询时自动合并**：BI（`/api/warehouse/chart/data`）和 AI（`/api/warehouse/ai/query`）按标准实体聚合、过滤。原始数据不改。
3. 别名由规则/AI 给候选，**人工确认后才生效**。

### 非目标
- 不回写、不清洗源库和 Doris 数据，不改 CDC 同步链路。
- 不做字段级/表级血缘图。
- 不引入图数据库（Neo4j 等）。图谱规模是“万级实体、十万级别名”，MySQL + 前端 echarts graph 足够。
- 不打通知识库 `kb_synonym`（后续可选）。

### 反目标（技术上能跑但算失败）
- 误合并：“国网总部”和“国网北京分公司”被合成一个。
- 未确认的 AI 候选直接影响报表数字。
- 不相关字段被替换：某字段恰好有值“国网总部”，但它不是“单位”字段，也被改写。
- 合并后用户无法知道“这个数是合并口径”，也无法看原始口径。

## 2. 现状（已查证）

| 位置 | 事实 | 对本方案的影响 |
|---|---|---|
| `query_service.rs::get_chart_data` | 按 `xAxis` 字段直接 `SELECT/GROUP BY`；`customFilter` 当作**原始 SQL 片段**拼进 `WHERE` | 改写点之一 |
| `web/packages/shared/src/utils/panelFilterUtils.js` | 前端 `customFilter` 实际传的是 **JSON 数组** `[{originName, operator, value}]`（图表自身过滤 + 面板过滤 + 联动） | **已有缺陷**：Rust 侧把 JSON 当 SQL 拼接，面板过滤/联动在 Rust 版必然 SQL 报错或失效。本方案 P0 必须先修 |
| `query_service.rs::ai_query` | 结构化 `groups/metrics/filters/orders`，过滤走 `build_filter_clause` | 改写点之二，结构清晰 |
| `dataset_service.rs::resolve_dataset_source` | 数据集可能落在 Doris，也可能直连任意源库（MySQL 等）连接池 | 映射表在 `data_warehouse` 库，**无法跨库 JOIN**，只能把映射内联进 SQL |
| `dw_dataset_field_meta.enum_values` | 字段枚举值 JSON，经 `ai/schema` 暴露给大模型 | AI 侧要返回标准名 |
| `ai-model-gateway` | 有 `/v1/chat/completions` 与 `/internal/ai/v1/chat` | AI 候选可直接调用 |
| 依赖 | workspace 已有 `moka`、`redis`；data-core 配置未接 Redis | 缓存用 moka + TTL |

## 3. 方案对比

| 方案 | 做法 | 优点 | 缺点 | 结论 |
|---|---|---|---|---|
| A. 查询改写（内层投影 CASE 内联 + 过滤下推） | 查询时在内层子查询对绑定字段做一次 `CASE col WHEN '别名' THEN '标准名' … ELSE col END AS col`，过滤值展开成别名全集 `IN (...)` 下推内层 | 对 Doris 和任意源库都适用；不动数据；确认后立即生效；SUM/AVG/COUNT DISTINCT/ORDER BY 语义全部正确；每个字段只内联一份 `CASE` | 别名极多时 SQL 变长；`GROUP BY` 表达式无法走源库索引 | **采用** |
| B. Doris 维表 JOIN | 映射同步成 Doris 维表，查询时 JOIN | SQL 短，大字典性能好 | 只对 `doris_sync=1` 的数据集有效；多一条同步链路 | 作为大字典优化，第 4 期可选 |
| C. 结果后处理 | 查完在 Rust 内存里合并行 | 实现简单 | AVG、COUNT DISTINCT、LIMIT、排序全部算错 | 否决 |
| D. 同步时回写标准列 | CDC/Stream Load 时多写一列 | 查询最快 | 要动同步链路、重刷历史；源库直连数据集无效 | 否决（非目标） |

## 4. 数据模型

新增 **6 张表**，落在 `data_warehouse` 库。建表脚本同时追加到 `ops/mysql/init/06b-data-warehouse.sql`，并提供幂等增量迁移脚本 `ops/mysql/migration/20261212-dw-entity-graph.sql`（以及全新安装菜单权限种子 `ops/mysql/init/15-entity-graph-menu-seed.sql`）。主键沿用雪花 ID（`admin_infra::next_snowflake_id`）。

```
dw_entity_type            实体类型：单位 / 人员 / 项目 …
  id, code, name, ont_class_id(可空，关联本体概念类), normalize_rule(json), description,
  create_by, create_time, update_time, deleted,
  active_code(生成列：deleted=0 时为 code，否则 NULL)
  uk(active_code), idx(ont_class_id)

dw_entity                 标准实体
  id, type_id, canonical_name, code(可空), attributes(json), status(ACTIVE/MERGED/DISABLED),
  merged_into(可空，实体合并后指向保留者), create_by, create_time, update_time, deleted,
  active_canonical_name(生成列：deleted=0 时为 canonical_name，否则 NULL)
  uk(type_id, active_canonical_name), idx(type_id, status, deleted), idx(merged_into)

dw_entity_alias           别名（含候选）
  id, type_id, entity_id(可空：AI 建议新建实体时为空), suggested_entity_name(可空),
  alias_text(库里真实出现的原始字符串), normalized_text(仅用于候选与宽松匹配),
  source(MANUAL/RULE/AI/CANONICAL), status(CANDIDATE/CONFIRMED/REJECTED),
  confidence(decimal(4,3)), reason(varchar(500)), reviewed_by, reviewed_time, create_time, update_time,
  confirmed_key(生成列，COLLATE utf8mb4_bin：status='CONFIRMED' 时为 alias_text，否则 NULL)
  uk(type_id, confirmed_key)   -- 同一类型下，一个精确原始值只能确认到一个实体
  idx(entity_id, status), idx(type_id, status), idx(type_id, normalized_text)

dw_entity_field_binding   哪些数据集字段承载哪类实体（改写只作用于绑定物理字段）
  id, dataset_id, field_name, type_id, enabled, create_by, create_time, update_time
  uk(dataset_id, field_name), idx(type_id, enabled)

dw_entity_occurrence      原始值在数据集字段中的出现情况（扫描产出，图谱“出现位置”层）
  id, binding_id, dataset_id, field_name,
  raw_value(COLLATE utf8mb4_bin，精确区分大小写以兼容 Doris), normalized_text, row_count, last_scan_time
  uk(binding_id, raw_value), idx(dataset_id, field_name), idx(normalized_text)

dw_entity_change_log      审计：确认/驳回/改挂/合并/拆分/绑定变更
  id, action, target_type, target_id, before_json(json), after_json(json), operator, create_time
  idx(target_type, target_id, create_time), idx(create_time)
```

说明：
- **别名存原始值**：CASE / `IN` 用的就是 `alias_text`，不依赖扫描结果，P1 可独立于 P3 交付。`normalized_text` 只用于发现候选和解析过滤值，不参与 SQL 生成。
- **软删唯一键用生成列**：`dw_entity_type.active_code` 与 `dw_entity.active_canonical_name` 仅在 `deleted=0` 时取值，避免同名记录被逻辑删除多次时撞唯一索引。
- **二进制精确唯一键兼容 Doris**：`dw_entity_alias.confirmed_key` 与 `dw_entity_occurrence.raw_value` 显式使用 `COLLATE utf8mb4_bin`。MySQL 源库 `utf8mb4_unicode_ci` 会顺带命中大小写和尾空格变体，Doris 区分大小写；扫描会把 Doris 中的实际变体（如 `'SGCC'` 与 `'sgcc'`）作为独立记录补进来，确认时不会因 MySQL 不区分大小写唯一键冲突而报错。以“字典里有的写法一定合并”为准。
- **AI 建议新建实体**：别名 `entity_id` 为空、`suggested_entity_name` 填建议名；人工确认时在单事务内按 `(type_id, active_canonical_name)` 幂等创建或复用实体并回填 `entity_id`，实体主表不会被未审核候选弄乱。
- **标准名统一路径**：创建实体时自动写一条 `source=CANONICAL, status=CONFIRMED` 的别名，统一查找与过滤展开路径。
- **唯一归属兜底**：`uk_type_confirmed_key(type_id, confirmed_key)` 保证同一实体类型下，一个原始值只能确认归属一个实体；冲突时直接报错并提示先处理冲突实体。
- **规避 MySQL 保留字**：审计日志表快照列命名为 `before_json`、`after_json`，避免 `BEFORE`/`AFTER` 触发器保留字在 SQL 中频繁转义。
- **`normalized_text` 规则**：去首尾空白、全角转半角、统一大小写、去掉括号内容和类型配置的停用后缀（如“有限公司”“公司”）。规则存 `dw_entity_type.normalize_rule`，按类型可配。

## 5. 查询改写（核心）

### 5.1 新模块

`rust/domains/data-warehouse/src/entity/`
- `mod.rs`：模块导出。
- `model.rs`：实体、别名、绑定、图谱与审计的结构体和 VO。
- `service.rs`：CRUD、确认/驳回、合并/拆分、扫描、候选生成。
- `resolver.rs`：`EntityResolver`，只负责“给某个数据集的查询提供映射与 SQL 改写”，纯函数部分可单测。
- `handlers.rs`：路由，挂到 `data_warehouse_router`。

`DataWarehouseState` 新增 `entity: Arc<EntityService>`、`resolver: Arc<EntityResolver>`，`QueryAndIntelService` 持有 `resolver`。

### 5.2 映射快照与缓存

- moka 缓存，key = `dataset_id`，TTL 60s（可配 `dataWarehouse.entity.cacheTtlSeconds`）。本实例写操作后主动 `invalidate_all`；多实例靠 TTL 收敛，最长 60s 延迟，文档和 UI 均明确提示。
- 只加载 `status=CONFIRMED` 且目标实体 `deleted=0`、最终归属实体 `status=ACTIVE` 的别名。
- **链式合并保护（A → B → C）**：执行 `merge(A -> B)` 事务时，同步展平：把指向 A 的别名 `entity_id` 与历史上 `merged_into = A` 的实体一并更新为 B；同时缓存加载侧保留带防环检测的 `merged_into` 追溯兜底。
- 数据集没有任何启用绑定时返回空映射，查询路径零开销。

### 5.3 改写规则（内层轻量投影 + 过滤下推）

为避免同一字段在 `SELECT`、`GROUP BY`、`COUNT(DISTINCT)` 中重复内联超长 `CASE WHEN`，同时避免 MySQL 与 Doris 在 `ORDER BY` / `GROUP BY` 遇同名别名时的方言遮蔽差异，当本次查询至少命中 1 个已绑定且需改写的维度/度量/明细字段时，采用**单次内层投影包装**：

```sql
SELECT
    `party_a`,
    SUM(`amount`) AS `total_amount`,
    COUNT(DISTINCT `party_a`) AS `unit_cnt`
FROM (
    SELECT
        CASE `party_a`
            WHEN '国网总部' THEN '国家电网有限公司'
            WHEN '国家电网中心' THEN '国家电网有限公司'
            ELSE `party_a`
        END AS `party_a`,
        `amount`
    FROM <原数据源表或子查询>
    WHERE `party_a` IN ('国家电网有限公司', '国网总部', '国家电网中心')
) AS _ent
GROUP BY `party_a`
ORDER BY `total_amount` DESC
LIMIT 1000
```

要点与约束：
- **禁止绑定计算字段**：`binding/save` 校验 `dw_dataset_field.ext_field = 0`（仅允许原始物理字段）。
- **索引保全**：过滤始终作用在内层原始列 `f IN (...)`，不包 `CASE`，源库索引和 Doris 前缀索引仍可用。
- **SQL 安全**：所有字面量经 `sql_literal` 转义；所有列名/表名经 `quote_ident` 引用。
- **大字典保护**：单字段已确认别名上限默认 2000（配置 `dataWarehouse.entity.maxInlineAliases`）。超过时该字段跳过改写，并在响应 `entityResolution.warnings` 中标明。

### 5.4 统一过滤构建（P0：修复已有缺陷）

- `get_chart_data` 的 `customFilter`：先按 JSON 数组解析，每项 `{originName|field, operator|op, value, value2}` 转成 `FilterSpec`，走与 `ai_query` 共用的 `build_filter_clause`（加上实体展开）。
- 兼容旧数据：解析失败、且内容不像 JSON（不以 `[` / `{` 开头）时，按原逻辑当 SQL 表达式，经 `validate_calc_expression` 后拼接。这种旧路径**不做实体展开**，响应 `warnings` 标明。
- `build_filter_clause` 扩展支持前端用到的 `operator` 写法（`=`、`!=`、`<>`、`>`、`>=`、`<`、`<=`、`in`、`not_in`、`like`、`not_like`、`contains`、`not_contains`、`starts_with`、`ends_with`、`between`、`is_null`、`is_not_null` 等，大小写不敏感）。

### 5.5 开关与可观测

- 请求级开关：`ChartDataRequest`、`QueryRequest` 新增可选 `entityResolve: bool`，默认 `true`。传 `false` 返回原始口径，用于核对。
- BI 图表级开关：写进 `bi_chart_view.advanced_config`（已有 JSON 字段，**不加列**）`{"entityResolve": false}`，缺省视为开启。
- 响应新增可选字段 `entityResolution`：`{ applied, fields: [{ field, entityType, aliasCount }], warnings }`。

## 6. BI 兼容

- `data-bi` 的 `build_chart_data_query`（发布、分享、下钻）与 `chart_export` 自动从 `advanced_config` 读取 `entityResolve`；`/api/bi/chart/data` 与 `/api/bi/chart/drill` 支持前端显式传 `entityResolve`（未保存预览），未显式传但带 `chartId` 时由后端查库补全；`ai_service` 走默认合并口径。

## 7. AI 兼容

- `ai/schema`、`ai/datasets/fields`：绑定字段额外返回 `entityType`、`canonicalValues`（截断 200），`enumValues` 替换为标准名。
- `ai/query`：自动按标准实体聚合与过滤，有合并时在 `summaryText` 追加合并说明。
- 新增 `POST /api/warehouse/entity/resolve`：供 `ai-agent` 注册为工具，先消歧再查数。

## 8. 别名发现与确认

1. **绑定字段**：仅允许物理字段（`ext_field = 0`）。
2. **扫描**：`SELECT f AS raw_value, COUNT(*) AS row_count FROM <源> WHERE f IS NOT NULL AND TRIM(f) != '' GROUP BY f ORDER BY row_count DESC LIMIT 5000`，UPSERT 到 `dw_entity_occurrence`。
3. **规则候选**：规范化文本完全相同 → 0.95；字符 bigram Jaccard 大于等于 0.6 → 中置信候选。
4. **AI 候选**：分批（每批最多 100 条）调用 `ai-model-gateway`，生成 `CANDIDATE` 别名（支持 `entity` 与 `new_entity`）。
5. **人工确认 / 驳回 / 改挂 / 合并 / 拆分**：全量落审计 `dw_entity_change_log` 并刷新缓存。

## 9. 前端与权限：数据图谱页

- 路由：`warehouse/entity`，菜单名“数据图谱”，挂在「数据仓库」（`parent_id=850`，`sort_order=6`）下。
- 权限码：`warehouse:entity:manage`，`api_path = '/api/warehouse/entity/**'`，默认授权 `SUPER_ADMIN(1)`、`SYS_ADMIN(202)`、`COCKPIT_USER(362805734833913857)`。
- 页面：`web/apps/data-warehouse/src/pages/EntityGraph.vue`、`src/api/entity.js`；复用 `@web/shared` 的 echarts 6（已补充注册 `GraphChart`）。
