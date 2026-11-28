---
id: SPEC-TRANSACTIONS
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: java_developer
---

# 事务规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

业务原子性、并发、一致性与外部副作用。触发：多步写入、消息或跨存储业务。责任单元：java_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：不变量、数据访问、外部依赖和失败流程。

输出：事务边界、补偿/幂等实现及测试。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

跨资源原子性无法满足时提交方案决策，不把@Transactional描述成分布式事务。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

MySQL提交后异步更新索引，索引失败保留可重试状态与幂等标识；需要新增可靠事件机制时先ADR批准。

### 异常或反例

事务内调用模型60秒并发送消息，随后DB回滚但消息已被消费。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：中途异常可证明回滚，外部副作用失败可恢复，重复/并发不破坏不变量。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/backend/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





