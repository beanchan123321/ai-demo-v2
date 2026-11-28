---
id: SPEC-SYSTEM-ARCHITECTURE
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: solution_architect
---

# 系统架构规范

规划对象：Architecture；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

单模块v2工程的结构、依赖和运行边界。触发：跨包功能、架构评审、接入新依赖。责任单元：solution_architect；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：源码、根POM、应用配置、调用关系和NFR。

输出：现状图、边界说明、ADR和验证矩阵。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-SYSTEM-ARCHITECTURE-01 | MUST | 先记录当前ai.demo.v2单模块与实际启用组件，区分已声明/已配置/已运行 | 每个组件有源码或运行证据 |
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

无法证明现状则标未知；无批准不得拆模块、引入新栈或声称架构红线已自动守护。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

ADR说明沿用根src/main/java和原生MyBatis；Actuator已可运行，向量库仅有SDK依赖，没有业务检索实现证据。

### 异常或反例

见POM管理ArchUnit版本便报告“架构测试通过”，或为Agent重构新增微服务。

## 8. 验证、工具和交付验收

适用工具：repository、maven、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：java-compile、java-verify、system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：边界、依赖、数据流、失败隔离与NFR均有依据，所有架构变化有批准且实际构建通过。

证据目录：.artifacts/agent-system/<task>/system-architecture/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/architecture-design.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/architecture/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





