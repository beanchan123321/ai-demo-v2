---
id: SPEC-DOCUMENTATION-WRITING
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: tech_writer
---

# 文档编写规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

面向执行者的说明、示例、命令和验证。触发：新增/更新技术或操作文档。责任单元：tech_writer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：真实实现、命令结果、读者任务与事实源。

输出：可操作且有证据的文档。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DOCUMENTATION-WRITING-01 | MUST | 目的/范围/输入/输出/前提先写清，避免只有原则或标题 | 读者可明确何时使用 |
| SPEC-DOCUMENTATION-WRITING-02 | MUST | 强制/推荐/禁止分级，规则有ID和可判定验证 | 不以篇幅替代可执行细则 |
| SPEC-DOCUMENTATION-WRITING-03 | MUST | 命令必须在当前项目存在，参数/目录/环境/期望/失败处理齐全 | 实际脚本/注册命令核对 |
| SPEC-DOCUMENTATION-WRITING-04 | MUST | 示例区分现有实现、提议和假设，使用合成数据 | 不把示例端点当已实现 |
| SPEC-DOCUMENTATION-WRITING-05 | MUST | 保留正常例与失败例，说明恢复/例外而非只写理想路径 | 失败后有可执行下一步 |
| SPEC-DOCUMENTATION-WRITING-06 | MUST | 事实引用代码/配置/报告或官方来源，无法查证标未知 | 来源和核验日期明确 |
| SPEC-DOCUMENTATION-WRITING-07 | MUST | 中文简洁、术语一致，避免虚构经验/人设或工具能力 | 用任务行为描述责任 |
| SPEC-DOCUMENTATION-WRITING-08 | MUST | 敏感数据脱敏，外部链接不泄本地凭证，文档命令无危险默认 | 安全与复制执行检查 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 从实际文件和结果提取事实与边界
3. 写步骤、参数、例子和失败诊断
4. 用独立执行者照文档走查并修复歧义
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

来源冲突以当前事实源/正式决策为准，无法确认不写确定结论。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

说明py -3 .agent/tools/verify_agents.py输出JSON路径和失败语义，配置检查通过不等于业务通过。

### 异常或反例

写“执行质量扫描即可”但无命令、安装检查和报告位置。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：读者能按文档定位输入、实际调用、预期和失败处理，每项完成结论可回到证据。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/documentation/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





