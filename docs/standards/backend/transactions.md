---
id: SPEC-TRANSACTIONS
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: java_developer
---

# 事务规范

规划对象：Backend；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

业务原子性、并发、一致性与外部副作用。触发：多步写入、消息或跨存储业务。责任单元：java_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：不变量、数据访问、外部依赖和失败流程。

输出：事务边界、补偿/幂等实现及测试。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-TRANSACTIONS-01 | MUST | 事务围绕最小业务不变量放在服务边界，明确传播/隔离/回滚条件 | 每项不变量对应事务内步骤 |
| SPEC-TRANSACTIONS-02 | MUST | 验证代理生效路径，避免同类自调用/非代理调用使注解失效 | 实际异常回滚集成测试 |
| SPEC-TRANSACTIONS-03 | MUST | 受检异常是否回滚明确，不能捕获后吞掉异常导致提交 | 异常前后数据一致性检查 |
| SPEC-TRANSACTIONS-04 | MUST | 事务内不做长耗时AI/HTTP/文件处理，缩短锁持有 | 事务时长和外部调用链审查 |
| SPEC-TRANSACTIONS-05 | MUST | 缓存、消息、Milvus/ES不受本地MySQL事务覆盖，定义提交后动作和补偿 | 任一步失败可重试/对账 |
| SPEC-TRANSACTIONS-06 | MUST | 幂等与去重有数据库约束或原子机制，防重复副作用 | 并发重复输入压力验证 |
| SPEC-TRANSACTIONS-07 | MUST | 并发冲突用明确版本/锁策略，固定访问顺序减少死锁 | 冲突/死锁重试上限测试 |
| SPEC-TRANSACTIONS-08 | MUST | 回滚和补偿保留审计与失败原因，不做无批准删数据 | 失败链可追踪且凭证脱敏 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 先列原子不变量、参与资源和失败点
3. 划分本地事务与外部副作用，落实幂等和恢复
4. 注入中途失败、重复和并发检查真实数据状态
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

跨资源原子性无法满足时提交方案决策，不把@Transactional描述成分布式事务。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

MySQL提交后异步更新索引，索引失败保留可重试状态与幂等标识；需要新增可靠事件机制时先ADR批准。

### 异常或反例

事务内调用模型60秒并发送消息，随后DB回滚但消息已被消费。

## 8. 验证、工具和交付验收

适用工具：repository、maven、java-runtime、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：java-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：中途异常可证明回滚，外部副作用失败可恢复，重复/并发不破坏不变量。

证据目录：.artifacts/agent-system/<task>/transactions/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/backend/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





