---
id: STD-DATABASE
status: APPROVED
content_status: COMPLETE
version: 1.1.0
owner: solution_architect
---

# 数据库领域总则

## 1. 目的和适用范围

MySQL8.4 / MyBatis / 数据模型与迁移。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| 表结构设计 | `docs/standards/database/database-design.md` | 命名主键租户隔离与精度 |
| DBA 运维 | `docs/standards/database/dba-operations.md` | utf8mb4 主键策略与大字段 |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-DATABASE-DESIGN-01 | 表/字段沿用现有命名，声明主键、非空、默认、字符集/排序规则和注释 | DDL与字典逐字段核对 |
| SPEC-DATABASE-DESIGN-02 | 租户数据含可信tenant_id，唯一约束和查询索引纳入隔离条件 | 跨租户同标识与越权查询测试 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [数据库规范](database-design.md)：8条规则，solution_architect，architecture-design

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

**Flyway 独立历史表与表归属 SSOT（2026-11-28 ADV-142 引入，全连库模块强制）**

**架构三原则**：全模块自治（每模块自带 `db/migration/`）、独立历史表（每模块专属历史表，不共用）、表归属 SSOT（一张物理表只由唯一归属模块创建与修改）。

### 6.1 独立历史表命名规范

历史表名 = `flyway_schema_history_<模块snake名>`，由模块 `application.yaml` 的 `spring.flyway.table` 显式声明，与模块物理库名解耦但一一对应。全部连库模块对照（admin-auth 无库豁免，其余 7 个连库模块接入）：

| 模块 | spring.flyway.table | 物理库 |
| --- | --- | --- |
| admin-api | flyway_schema_history_admin_api | sys_user |
| admin-auth | 豁免（无库纯鉴权服务，无数据源） | — |
| admin-log | flyway_schema_history_admin_log | sys_user_log |
| data-bi | flyway_schema_history_data_bi | data_bi |
| data-warehouse | flyway_schema_history_data_warehouse | data_warehouse |
| monitor-service | flyway_schema_history_monitor | monitor_db |
| kb-service | flyway_schema_history_kb | kb_service |
| ai-gateway-service | flyway_schema_history_ai_gw | ai_gateway |

未来新建连库模块遵循同一规则，接入后同步登记本表与 AGENTS.md 技术栈基线。

### 6.2 表归属 SSOT 红线

- 同一张物理表只能由唯一归属模块的 `db/migration/` 创建与修改；严禁跨模块 `ALTER` 其他模块归属的表。
- 共享只读表：结构变更由拥有方模块迁移，只读方模块不在自身迁移链中触碰其结构；只读引用不属于归属变更。
- 归属冲突时以数据字典（`docs/architecture/data/DICTIONARY.md`）与运行库 `information_schema` 为裁决事实源。

### 6.3 命名与执行纪律

- 版本脚本命名：`V<序号>__<YYYYMMDD>_<简述>.sql`（例 `V2__20261128_add_tenant_id.sql`）。
- 严禁修改已执行过的 `V*__*.sql`；修正只能追加新版本脚本。
- `out-of-order=false`；`clean-disabled=true` 为永久红线（任何环境不得开 clean）。
- 标准 yaml 键（全模块统一）：`enabled: ${FLYWAY_ENABLED:true}`、`locations: classpath:db/migration`、`baseline-on-migrate: true`、`baseline-version: 1`、`baseline-description: baseline-existing-schema`、`validate-on-migrate: true`、`clean-disabled: true`、`out-of-order: false`。

### 6.4 新模块接入检查项

新建连库微服务交付自检（全部满足才算接入完成）：

- [ ] 根 `pom.xml` 依赖管理已含 `spring-boot-starter-flyway` 与 `flyway-mysql`（子模块写坐标不写版本）
- [ ] 模块 `pom.xml` 引入上述两个依赖
- [ ] `application.yaml` 含 6.3 全量标准键，`spring.flyway.table` 用模块专属历史表名
- [ ] `src/main/resources/db/migration/` 目录存在并含 README.md（命名规范与红线）
- [ ] 测试配置（若有 application-test.yml）含 `spring.flyway.enabled: false`
- [ ] AGENTS.md 技术栈基线与 6.1 对照表已登记新模块

### 6.5 双基线关系（ops/mysql/init 与模块 db/migration）

- `ops/mysql/init/*.sql` 是全新空库 Docker 首次建库的全量基线，保持可重建性。
- 模块 `db/migration/` 是模块自治增量链的唯一入口；存量库接入 Flyway 时 `baseline-version=1`（`baseline-existing-schema`）将存量表视为 V1 基线，首个增量从 V2 起编号。
- 两基线不得互相替代：新增表必须同时落 init（空库语义）与归属模块 migration（增量语义）；修复存量漂移走 migration 而非改 init。

数据库结构变更仍执行 `.agent/rules/db-schema-sync.md` 四步硬闭环（DDL 落盘 → 数据字典 → ER 图 → Notion 索引），Flyway 迁移文件属于步骤 1 落盘范围。


## 7. 实施示例与失败例

正常：业务唯一键与重复写入 AC 配套；迁移说明同时列 count 和唯一约束核对，不把 DDL 文件存在视为已执行。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

### 高频正反例（索引 / DDL / 幂等）

```sql
-- ✅ 推荐：规范命名 + 覆盖查询索引 + 幂等唯一约束
CREATE TABLE kb_doc (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  space_id BIGINT UNSIGNED NOT NULL,
  title VARCHAR(200) NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_space_title (space_id, title),
  KEY idx_space_created (space_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

```sql
-- ❌ 禁止：深分页无界 + 缺唯一约束导致重复写入
SELECT * FROM kb_doc ORDER BY id LIMIT 100000, 20;
```

## 8. 工具、验证和证据

只读评审 SQL + 授权测试库集成验证，记录目标归属和实际执行器。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。
