---
id: SPEC-SYSTEM-ARCHITECTURE
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: solution_architect
---

# 系统架构规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

多模块微服务工程（common、api/*、gateway/admin-gateway）的结构、依赖和运行边界。触发：跨包功能、架构评审、接入新依赖。责任单元：solution_architect；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：源码、根POM、应用配置、调用关系和NFR。

输出：现状图、边界说明、ADR和验证矩阵。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-SYSTEM-ARCHITECTURE-01 | MUST | 先记录当前多模块工程（common、api/*、gateway/admin-gateway）与实际启用组件，区分已声明/已配置/已运行 | 每个组件有源码或运行证据 |
| SPEC-SYSTEM-ARCHITECTURE-02 | MUST | 模块按现有业务边界组织；Controller不直接承载持久化与长流程 | 调用路径走查到数据边界 |
| SPEC-SYSTEM-ARCHITECTURE-03 | MUST | 禁止循环依赖和跨边界读取内部实现，接口只暴露必需数据 | 依赖图和循环检查记录 |
| SPEC-SYSTEM-ARCHITECTURE-04 | MUST | 新增服务拆分、框架或中间件必须有ADR和用户明确批准 | 查批准来源再改POM/部署 |
| SPEC-SYSTEM-ARCHITECTURE-05 | MUST | 数据库、缓存、消息、搜索和AI调用分别定义一致性与失败边界 | 每个外部依赖有超时、失败与恢复 |
| SPEC-SYSTEM-ARCHITECTURE-06 | MUST | 安全与租户上下文贯穿异步线程、检索和缓存键 | 跨租户和上下文丢失测试 |
| SPEC-SYSTEM-ARCHITECTURE-07 | MUST | 容量方案记录负载、瓶颈、资源预算和观测点，不编造当前SLA | 性能假设有测量方法 |
| SPEC-SYSTEM-ARCHITECTURE-08 | MUST | ArchUnit仅dependencyManagement不等于架构测试已执行；新增规则须实际发现测试 | 检查实际dependency和Surefire发现数 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 用rg和依赖配置绘制真实上下游，不照搬v1
3. 比较候选方案对一致性、部署和维护的影响
4. 将批准选择写ADR，映射结构红线到真实测试或人工审查
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

无法证明现状则标未知；无批准不得拆模块、引入新栈或声称架构红线已自动守护。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

ADR说明沿用根src/main/java和原生MyBatis；Actuator已可运行，向量库仅有SDK依赖，没有业务检索实现证据。

### 异常或反例

见POM管理ArchUnit版本便报告“架构测试通过”，或为Agent重构新增微服务。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：边界、依赖、数据流、失败隔离与NFR均有依据，所有架构变化有批准且实际构建通过。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/architecture/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





