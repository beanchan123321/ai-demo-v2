---
id: STD-RESPONSIVE
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: ui_ux_designer
---

# 响应式领域总则

## 1. 目的和适用范围

手机、平板、桌面布局。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| 响应式设计 | `docs/standards/responsive/responsive-design.md` | 断点矩阵窄屏重排横滚 |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-RESPONSIVE-DESIGN-01 | 断点由内容溢出和现有实现确定；缺省检查320/375/768/1024/1440 CSSpx并明确为待审测试矩阵 | 设计与实现记录实际断点 |
| SPEC-RESPONSIVE-DESIGN-02 | 窄屏保留核心任务，导航/表格/表单有明确重排和优先级 | 核心内容不可因隐藏而丢失 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [响应式规范](responsive-design.md)：8条规则，ui_ux_designer，responsive-check

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：对真实页面设置 viewport 320×800、768×1024、1440×900，检查 scrollWidth 和功能可达。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

responsive-check Workflow，W3C Reflow 指导仅作草案来源；没有页面记 NOT_APPLICABLE。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


