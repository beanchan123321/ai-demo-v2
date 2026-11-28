---
id: STD-ARCHITECTURE
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: solution_architect
---

# 系统架构领域总则

## 1. 目的和适用范围

单模块边界、依赖、技术决策与兼容。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前事实源。JDK25/Boot4.2.0/AI2.1/原生MyBatis多模块；不因规范更换栈、拆模块或引入框架。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险和任务选择适用规则；只读现状→确定输入输出→实施最小变化→运行验证→独立判定。规范拥有权不自动授予源码或生产写权；权限取任务包与角色写域交集。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-SYSTEM-ARCHITECTURE-01 | 先记录当前ai.demo.v2单模块与实际启用组件，区分已声明/已配置/已运行 | 每个组件有源码或运行证据 |
| SPEC-SYSTEM-ARCHITECTURE-02 | 模块按现有业务边界组织；Controller不直接承载持久化与长流程 | 调用路径走查到数据边界 |
| SPEC-TECHNOLOGY-SELECTION-01 | 优先根POM/package和既有工具，证明缺口才提出新选型 | 有复用评估而非偏好陈述 |
| SPEC-TECHNOLOGY-SELECTION-02 | 比较功能、兼容性、维护、许可证、资源、迁移和回退成本 | 候选用同一评价维度 |

## 5. 推荐实施顺序与依赖

先读取任务包、现有实现、领域细则与正式质量决策；固定范围、版本、环境、责任和AC。核对工具安装/认证/目标后执行最小变化。失败保留原始结果，按源码、用例、工具或环境原因处理。规范缺失先DRAFT再REVIEW，正式状态改变需审批。

独立细则：

- [系统架构规范](system-architecture.md)：8条规则，solution_architect，architecture-design
- [技术选型规范](technology-selection.md)：8条规则，solution_architect，architecture-design

## 6. 禁止事项与例外

不以空输入、零用例、仅工具安装、配置文件存在或命令子集通过替代业务完成。不绕过Hook、不降正式门槛；Git写、删除、生产发布需用户明确授权并满足机器限制。例外记录规则ID、理由、风险、补偿、责任、期限和用户批准来源，未批准保持原规则。

## 7. 实施示例与失败例

正常：健康用例只改 quality；复用 Actuator，不为测试新建业务服务或更换框架。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

核对 POM 与文件 diff，运行 java-compile/java-verify；静态结构不等于运行验证。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付至少包含任务/规范版本、范围、实际文件、规则ID→AC→原始报告、工具与退出码、未执行/不适用依据、风险与复验。运行证据写.artifacts/agent-system/<task>/；测试/功能验收与结构校验分别判断。

## 9. 版本和变更记录

0.1.0 DRAFT为原始总则；1.0.0于2026-11-20完成细则并获Bean明确批准，状态APPROVED。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json；后续变更遵循../LIFECYCLE.md。


