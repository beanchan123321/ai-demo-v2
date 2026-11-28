---
id: SPEC-CODE-REVIEW
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: code_reviewer
---

# Code Review 规范

规划对象：Code Quality；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

独立代码审查、风险发现和修复复核。触发：实现完成、缺陷修复或交付前。责任单元：code_reviewer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：任务包、完整diff、AC、源码和执行证据。

输出：分级发现、审查范围、结论及复查。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-CODE-REVIEW-01 | MUST | 审查者与实现者分离，读取实际文件与调用关系，不只看总结 | 记录实现者/评审者及源码摘要 |
| SPEC-CODE-REVIEW-02 | MUST | 检查正确性、边界、权限、数据一致性、资源、并发与兼容 | 风险清单逐项有依据 |
| SPEC-CODE-REVIEW-03 | MUST | 每条发现写位置、触发、影响、原因与建议验证 | 可由他人复现 |
| SPEC-CODE-REVIEW-04 | MUST | P0/P1阻断交付，P2/P3按实际风险处置；级别由证据支持 | 判级理由可解释 |
| SPEC-CODE-REVIEW-05 | MUST | 核对测试能捕获问题，零用例、mock或列出用例不得冒充集成 | 原始测试报告与发现数 |
| SPEC-CODE-REVIEW-06 | MUST | 只读评审不修改被审实现，修复分派代码拥有者后再独立复查 | 无边改边自审 |
| SPEC-CODE-REVIEW-07 | MUST | 安全敏感信息在评论/报告脱敏，不复制密钥与业务数据 | 审查产物无敏感字面量 |
| SPEC-CODE-REVIEW-08 | MUST | 结论写覆盖范围与未读部分，未发现问题不代表无缺陷 | 残留风险与批准状态明确 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 按任务范围和风险读代码、配置和测试
3. 复现重点问题并形成最小可执行修复说明
4. 读取修复后的实际diff和原始结果，更新发现状态
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

证据版本过期或范围不足时NEEDS_REVIEW；不凭子Agent回复确认完成。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

报告指出runner只跑命令子集仍误判完成，提供复现包、预期PARTIAL和实际状态，修复后独立复验。

### 异常或反例

“代码看起来不错”无范围和测试，或自己改实现后签独立验收。

## 8. 验证、工具和交付验收

适用工具：repository、eslint、stylelint、maven、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify、system-tests、java-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：所有阻断发现已修复并复查，审查范围/版本/未覆盖和证据完整。

证据目录：.artifacts/agent-system/<task>/code-review/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/quality-check.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/testing/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





