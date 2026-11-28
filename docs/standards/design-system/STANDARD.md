---
id: STD-DESIGN-SYSTEM
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: ui_ux_designer
---

# 设计系统领域总则

## 1. 目的和适用范围

Figma Variables / Element Plus token 与组件。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| 组件库使用 | `docs/standards/design-system/component-library.md` | Element Plus 复用与组件契约 |
| Design Tokens | `docs/standards/design-system/design-tokens.md` | 语义令牌命名与用途登记 |
| 图表设计 | `docs/standards/design-system/design-charting.md` | 图表主题令牌与状态色 |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-DESIGN-TOKENS-01 | 区分原始值、语义值和组件值，业务代码优先语义令牌 | 查无绕过语义层的新增硬编码 |
| SPEC-DESIGN-TOKENS-02 | 命名表达用途和状态如color.text.error，不绑定具体页面或色相 | 同用途跨页面复用 |
| SPEC-COMPONENT-LIBRARY-01 | 先复用Element Plus和现有项目组件，新增组件须说明现有不足 | 提供复用评估和最小扩展范围 |
| SPEC-COMPONENT-LIBRARY-02 | 组件按职责单一设计，区分基础/业务组件，避免隐含跨业务依赖 | 依赖和数据拥有者明确 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [Design Tokens](design-tokens.md)：8条规则，ui_ux_designer，ui-design
- [组件库规范](component-library.md)：8条规则，ui_ux_designer，ui-design

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：--el-color-primary 来自已批准主题映射；设计草案不能随意改全站色值。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

核对 Figma Variables、实现引用和 token 检查；当前无 TOK-01 脚本则明确缺口。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


