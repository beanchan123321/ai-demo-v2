---
id: SPEC-DATABASE-DESIGN
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: solution_architect
---

# 数据库规范

规划对象：Architecture；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

MySQL数据模型、索引、迁移与数据一致性。触发：新增表、字段、索引或数据迁移。责任单元：solution_architect；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：数据字典、访问路径、事务和容量需求。

输出：模型、DDL草案、索引依据、迁移/回退与测试计划。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

无数据库环境标BLOCKED并提交DDL评审；不假装建表、迁移、EXPLAIN或恢复已通过。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

知识文档模型示例以(tenant_id,external_id)唯一，查询同时绑定租户和ID；迁移只在临时库预演并比对行数，此例不是现有v2业务表。

### 异常或反例

按id查询后在前端隐藏其他租户数据，或直接在生产ALTER表再补回退计划。

## 8. 验证、工具和交付验收

适用工具：repository、maven、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：DDL、查询、隔离、索引、迁移和回退有可执行方案与环境证据；未运行步骤清楚标记。

证据目录：.artifacts/agent-system/<task>/database-design/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/architecture-design.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/database/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





