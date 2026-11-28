---
id: SPEC-DATABASE-DESIGN
status: APPROVED
content_status: COMPLETE
version: 1.1.0
owner: solution_architect
---

# 数据库规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

MySQL数据模型、索引、迁移与数据一致性。触发：新增表、字段、索引或数据迁移。责任单元：solution_architect；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：数据字典、访问路径、事务和容量需求。

输出：模型、DDL草案、索引依据、迁移/回退与测试计划。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DATABASE-DESIGN-01 | MUST | 表/字段沿用现有命名，声明主键、非空、默认、字符集/排序规则和注释 | DDL与字典逐字段核对 |
| SPEC-DATABASE-DESIGN-02 | MUST | 租户数据含可信tenant_id，唯一约束和查询索引纳入隔离条件 | 跨租户同标识与越权查询测试 |
| SPEC-DATABASE-DESIGN-03 | MUST | 金额用明确精度decimal，时间说明UTC/业务时区，禁止用浮点金额 | 边界精度和时区转换检查 |
| SPEC-DATABASE-DESIGN-04 | MUST | 索引由真实WHERE/ORDER/JOIN与EXPLAIN支持，评估写放大 | 保存计划、数据规模与索引前后结果 |
| SPEC-DATABASE-DESIGN-05 | MUST | 禁止SELECT*和不受控全表更新；SQL参数化且动态列名白名单 | MyBatis绑定与危险SQL检查 |
| SPEC-DATABASE-DESIGN-06 | MUST | 迁移分结构、回填、切换和验证，考虑锁时长及向后兼容 | 预演记录耗时、行数和失败恢复 |
| SPEC-DATABASE-DESIGN-07 | MUST | 删除重要数据/生产DB操作始终用户授权；本规范只定义方案不自动执行 | 环境、备份和批准来源明确 |
| SPEC-DATABASE-DESIGN-08 | MUST | 定义保留、归档、脱敏、备份恢复和对账，不将逻辑删除当权限过滤 | 已删除/跨租户/恢复数据仍受隔离 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 从业务查询反推实体、约束与索引
3. 输出可审阅DDL和兼容迁移步骤，评估锁与数据量
4. 在授权非生产环境预演并核对行数、约束、计划和恢复
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

无数据库环境标BLOCKED并提交DDL评审；不假装建表、迁移、EXPLAIN或恢复已通过。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

知识文档模型示例以(tenant_id,external_id)唯一，查询同时绑定租户和ID；迁移只在临时库预演并比对行数，此例不是现有v2业务表。

### 异常或反例

按id查询后在前端隐藏其他租户数据，或直接在生产ALTER表再补回退计划。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：DDL、查询、隔离、索引、迁移和回退有可执行方案与环境证据；未运行步骤清楚标记。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

### 9.1 Flyway 演进约定（2026-11-28 ADV-142 引入）

数据库增量变更唯一入口 = 归属模块 `db/migration/`（Flyway 版本脚本 `V<序号>__<YYYYMMDD>_<简述>.sql`）；每连库模块配置独立历史表 `flyway_schema_history_<模块snake名>`，严禁修改已执行脚本，严禁跨模块 ALTER 他模块归属表。独立历史表命名、表归属 SSOT、标准 yaml 键与双基线关系等细则 SSOT 见 [STANDARD.md 第 6 章 6.1-6.5](STANDARD.md#6-禁止事项与例外)；`ops/mysql/init/*.sql` 仅作为全新空库 Docker 首次建库基线，后续增量不得回落 ops/mysql。

关联领域总则：docs/standards/database/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





