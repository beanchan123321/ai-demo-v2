---
id: SPEC-DOCUMENTATION-WRITING
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: tech_writer
---

# 文档编写规范

规划对象：Documentation；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

面向执行者的说明、示例、命令和验证。触发：新增/更新技术或操作文档。责任单元：tech_writer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：真实实现、命令结果、读者任务与事实源。

输出：可操作且有证据的文档。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

来源冲突以当前事实源/正式决策为准，无法确认不写确定结论。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

说明py -3 .agent/tools/verify_agents.py输出JSON路径和失败语义，配置检查通过不等于业务通过。

### 异常或反例

写“执行质量扫描即可”但无命令、安装检查和报告位置。

## 8. 验证、工具和交付验收

适用工具：repository、ones、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：读者能按文档定位输入、实际调用、预期和失败处理，每项完成结论可回到证据。

证据目录：.artifacts/agent-system/<task>/documentation-writing/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/documentation-sync.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/documentation/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





