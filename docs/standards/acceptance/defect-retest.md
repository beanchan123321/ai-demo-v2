---
id: SPEC-DEFECT-RETEST
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: acceptance
---

# 缺陷复测规范

规划对象：Acceptance；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

独立验证缺陷修复和关闭依据。触发：缺陷标记待复测或修复交付。责任单元：acceptance；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：原缺陷步骤/证据、修复diff、版本和关联AC。

输出：原例与变体复测、回归影响和状态。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DEFECT-RETEST-01 | MUST | 锁定缺陷ID、原环境、输入、期望/实际与原始失败 | 无法复现条件需明确 |
| SPEC-DEFECT-RETEST-02 | MUST | 读取实际修复文件和版本，不只听取完成说明 | diff与测试证据摘要一致 |
| SPEC-DEFECT-RETEST-03 | MUST | 复测原步骤必须得到正确结果，不能换输入/目标绕开 | 前后条件相同或差异说明 |
| SPEC-DEFECT-RETEST-04 | MUST | 验证相邻边界、负例和受影响调用者，避免局部补丁漏变体 | 回归范围有依据 |
| SPEC-DEFECT-RETEST-05 | MUST | 实现者与验收者分离，AI Test执行和Acceptance独立判定可串行 | 身份与写域可查 |
| SPEC-DEFECT-RETEST-06 | MUST | 失败/阻塞保持开放，不用未复现自动判修复 | 状态与证据一致 |
| SPEC-DEFECT-RETEST-07 | MUST | 保留首次失败、修复后结果和剩余风险，安全证据脱敏 | 链路可追踪 |
| SPEC-DEFECT-RETEST-08 | MUST | Jira / Notion工单关闭遵循实际权限和证据；本地报告通过不自动做Git/生产操作 | 无越权发布/提交 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 重建原缺陷条件并核对修复摘要
3. 执行原例、变体和必要回归
4. 形成独立结论，未解决留明确拥有者与下一步
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

复测环境不同无法证明时NEEDS_REVIEW/BLOCKED；不把重试偶尔通过当关闭依据。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

404误判缺陷用原404+UP响应复测，实际Playwright必须失败；200/UP仍通过且坏JSON不能过。

### 异常或反例

只看到代码改为===200就关闭，或用新接口避免原路径失败。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system、playwright、newman、figma。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：health-regression、system-tests、system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：原缺陷及关键变体独立复验有效，版本/证据/未覆盖完整，关闭依据能由他人复查。

证据目录：.artifacts/agent-system/<task>/defect-retest/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/responsive-check.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





