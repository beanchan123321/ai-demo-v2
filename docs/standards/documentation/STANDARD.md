---
id: STD-DOCUMENTATION
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: tech_writer
---

# 文档领域总则

## 1. 目的和适用范围

指南、标准、变更、链接与一致性。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| 文档结构 | `docs/standards/documentation/documentation-structure.md` | 目录归属与产物落盘路径 |
| 文档写作 | `docs/standards/documentation/documentation-writing.md` | 目的范围分级与可判定规则 |
| 文档版本 | `docs/standards/documentation/documentation-versioning.md` | id/version/status 生命周期 |
| 文档同步 | `docs/standards/documentation/documentation-sync.md` | 变更影响识别与真实源更新 |
| 接口文档与发布 | `docs/standards/documentation/api-doc-release-notes.md` | 七要素契约与双视角发布说明 |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-DOCUMENTATION-STRUCTURE-01 | docs/standards按15领域管理，并补orchestration/acceptance责任区；规范59项可独立定位 | catalog与文件/角色映射一致 |
| SPEC-DOCUMENTATION-STRUCTURE-02 | Workflow放docs/workflows，Agent执行手册放agents/runbooks，命令放registry/references | 不建立重复冲突正文 |
| SPEC-DOCUMENTATION-WRITING-01 | 目的/范围/输入/输出/前提先写清，避免只有原则或标题 | 读者可明确何时使用 |
| SPEC-DOCUMENTATION-WRITING-02 | 强制/推荐/禁止分级，规则有ID和可判定验证 | 不以篇幅替代可执行细则 |
| SPEC-DOCUMENTATION-VERSIONING-01 | 规范具id/version/status/owner，目录元数据与正文一致 | 自动核对frontmatter和catalog |
| SPEC-DOCUMENTATION-VERSIONING-02 | 生命周期DRAFT→REVIEW→APPROVED→DEPRECATED，内容完成与批准分开 | 无批准不能APPROVED |
| SPEC-DOCUMENTATION-SYNC-01 | 变更先识别代码/配置/手册/索引/规范/Notion受影响点 | 同步清单无关键漏项 |
| SPEC-DOCUMENTATION-SYNC-02 | 以真实源码和命令结果更新，不把历史日志当现状 | 每项事实核验日期明确 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [文档结构规范](documentation-structure.md)：8条规则，tech_writer，documentation-sync
- [文档编写规范](documentation-writing.md)：8条规则，tech_writer，documentation-sync
- [文档版本规范](documentation-versioning.md)：8条规则，tech_writer，documentation-sync
- [文档同步规范](documentation-sync.md)：8条规则，tech_writer，documentation-sync

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：任务包命令 ID 链接工具注册表，最终报告 AC→文件→命令→原始日志；未验证项显式列出。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

system-verify + 本地引用存在性 + Notion 同步结果，外链不可用明确记录。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


