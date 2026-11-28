---
id: STD-ARCHITECTURE
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: solution_architect
---

# 系统架构领域总则

## 1. 目的和适用范围

多模块微服务边界（common、api/*、gateway/admin-gateway）、依赖、技术决策与兼容。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| 系统架构方案 | `docs/standards/architecture/system-architecture.md` | 多模块边界与组件现状 |
| 技术选型评估 | `docs/standards/architecture/technology-selection.md` | 优先既有栈与选型成本对比 |
| 集成与演进治理 | `docs/standards/architecture/arch-integration-governance.md` | MQ幂等对账与事务边界 |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-SYSTEM-ARCHITECTURE-01 | 先记录当前多模块工程（common、api/*、gateway/admin-gateway）与实际启用组件，区分已声明/已配置/已运行 | 每个组件有源码或运行证据 |
| SPEC-SYSTEM-ARCHITECTURE-02 | 模块按现有业务边界组织；Controller不直接承载持久化与长流程 | 调用路径走查到数据边界 |
| SPEC-TECHNOLOGY-SELECTION-01 | 优先根POM/package和既有工具，证明缺口才提出新选型 | 有复用评估而非偏好陈述 |
| SPEC-TECHNOLOGY-SELECTION-02 | 比较功能、兼容性、维护、许可证、资源、迁移和回退成本 | 候选用同一评价维度 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [系统架构规范](system-architecture.md)：8条规则，solution_architect，architecture-design
- [技术选型规范](technology-selection.md)：8条规则，solution_architect，architecture-design

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：健康用例只改 quality；复用 Actuator，不为测试新建业务服务或更换框架。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

核对 POM 与文件 diff，运行 java-compile/java-verify；静态结构不等于运行验证。工具调用与失败语义见 agents/tools/MANUAL.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


