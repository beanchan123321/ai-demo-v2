---
id: SPEC-DOMAIN-MODELING
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: product_manager
---

# 领域建模规范

规划对象：Requirements；来源：ADV-44-SC-001 §4.2（v1 docs/15-domain-engineering DOMAIN_MODELING.md DDD v1.0，环境绑定已剥离）。

## 1. 目的和适用范围

通用语言词典、核心实体状态机与聚合边界三项建模纪律。触发：新微服务或核心业务域建模、核心实体生命周期设计、聚合/跨服务引用设计、实体状态变更实现评审。责任单元：product_manager；协作：solution_architect（服务边界）、java_developer（状态机实现）、data_engineer（存储映射）。

输入：业务概念清单、实体生命周期需求、服务边界方案。输出：通用语言词典、状态转换矩阵、聚合边界说明。

## 2. 适用技术栈与事实源

根 pom.xml、AGENTS.md 与 docs/quality/DECISIONS.md 是事实源；词典与状态矩阵为设计与实现共同引用的事实源，实体状态实现细节按 SPEC-DATA-ACCESS-03/06 执行。

## 3. 设计原则

同一概念全链路同一术语；状态流转收敛到单一领域服务/状态机；聚合内强一致、跨聚合最终一致；运行态实体必须有到期收敛，不留僵尸态。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DOMAIN-MODELING-01 | MUST | 每个微服务或核心业务域维护通用语言词典（核心概念、中英文对照、唯一业务定义），产品/BA/交互/前后端/数据角色使用同一术语；概念更名全链路同步，相似概念显式区分；单服务包含多个差异显著子域时，新增功能必须先明确归属子域与包边界，禁止向 commons/util 等通用包倾倒业务逻辑 | 词典文件存在且与代码/文档抽查一致；新增功能归属子域记录核对 |
| SPEC-DOMAIN-MODELING-02 | MUST | 生命周期流转的核心实体设计阶段必须交付状态转换矩阵：全量状态枚举、触发事件、前置条件、合法流转边、终态判定、并发保护策略；状态变更收敛到领域服务或状态机类统一执行，禁止在多个 Controller/Service 散落 setStatus；数据库更新使用 CAS 条件更新（WHERE id=? AND status=?）并校验影响行数（实现细节引用 SPEC-DATA-ACCESS-03/06，不重复立条）；带有效期的运行态实体必须具备到期自动收敛机制（定时扫描 + 查询/触发兜底），杜绝僵尸运行态 | 状态矩阵齐备性核对；setStatus 散落扫描；到期收敛机制代码走查 |
| SPEC-DOMAIN-MODELING-03 | MUST | 聚合内部强一致性通过同一聚合根入口维护，禁止绕过聚合根直接删改子表；跨聚合、跨服务引用只存业务主键 ID，不建跨库物理外键，最终一致性由事件或异步同步维护（与 ADV-28 AIG-03 对账闭环互补：AIG 管跨存储对账流程，本条管建模层边界） | 聚合边界走查；跨库外键扫描为零 |

## 5. 实施步骤与推荐做法

1. 建模期先定通用语言词典与子域归属，再画状态转换矩阵与聚合边界。
2. 状态变更实现收敛到领域服务或状态机类，数据库更新用 CAS 条件更新并校验影响行数。
3. 带有效期的运行态实体设计到期自动收敛（定时扫描 + 查询/触发兜底）。
4. 评审按词典一致性、setStatus 散落扫描、跨库外键扫描三项机械化核对。

## 6. 禁止事项、失败及例外

禁止向 commons/util 倾倒业务逻辑；禁止在多个 Controller/Service 散落 setStatus；禁止绕过聚合根直接删改子表；禁止跨库物理外键；禁止无批准例外。例外记录规则 ID、理由、风险、补偿、期限与用户批准来源。

## 7. 实施示例与反例

正常：分析任务类实体状态机收敛到单一领域服务，CAS 更新带影响行数校验，到期扫描任务兜底收敛僵尸运行态；跨服务只存业务主键。

反例：状态变更在 3 个 Service 中各自 setStatus，无 CAS 条件，并发操作击穿状态不变式；跨库建物理外键导致迁移受阻。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system。词典、状态矩阵、聚合边界说明与扫描结果入 .artifacts/agent-system/<task>/domain-modeling/。可判定验收：DMO-01~03 逐条有设计产物或代码证据；跨库外键扫描为零。

Workflow：docs/workflows/requirement-analysis.md。命令 ID：system-verify。

## 9. 版本、评审及维护

1.0.0 / 2026-11-21 / 初版生效（v1 吸收第二轮，Bean 批准）。批准号 ADV-12-APPROVAL-20261121-R2；来源任务 ADV-44（提案 ADV-44-SC-001）；批准记录见 docs/agents/approvals/ADV-12-approved.json（round2_approval）。

关联：SPEC-DATA-ACCESS-03/06（CAS 条件更新与影响行数）、ADV-28 AIG-03（跨存储对账闭环：AIG 管对账流程，本条管建模层边界）。跨域冲突以更严者为准；实质修改按 docs/standards/LIFECYCLE.md 先立新 DRAFT。

