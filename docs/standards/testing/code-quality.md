---
id: SPEC-CODE-QUALITY
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: code_reviewer
---

# 代码质量规范

规划对象：Code Quality；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

静态问题、复杂度、重复和可维护性的定位与闭环。触发：变更审查、静态检查失败或债务治理。责任单元：code_reviewer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：diff、基线、工具配置和原始报告。

输出：有位置与影响的发现、修复任务及复查记录。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-CODE-QUALITY-01 | MUST | 先读diff和调用者再分析，区分新增问题/既有债务/误报 | 每条发现有文件行与触发条件 |
| SPEC-CODE-QUALITY-02 | MUST | 按正确性、安全、性能、可维护性定级，说明实际影响 | 不以风格偏好抬高严重度 |
| SPEC-CODE-QUALITY-03 | MUST | 运行已注册静态检查，记录版本、范围、退出码、警告与空输入 | 原始日志可复验 |
| SPEC-CODE-QUALITY-04 | MUST | 复杂度/重复阈值以批准规则为准，未配置不编造Sonar阈值 | 配置和报告对应 |
| SPEC-CODE-QUALITY-05 | MUST | 问题修复采取最小行为保持变化，避免无关重排 | 差异与相关回归验证 |
| SPEC-CODE-QUALITY-06 | MUST | 独立评审者只写发现；修复通过新任务交代码拥有者，修复者不得自验同一问题 | 写域与独立复核者不同 |
| SPEC-CODE-QUALITY-07 | MUST | 误报/豁免记录规则ID、证据、补偿、期限及批准来源 | 不全局禁规则掩盖问题 |
| SPEC-CODE-QUALITY-08 | MUST | 既有失败不得算新功能通过，报告基线和本次变化分别判定 | 全量失败与定向通过同时可见 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 核对基线、配置、diff和真实发现
3. 按优先级定位根因，给代码拥有者具体修复任务
4. 执行相同条件复查并保留首次失败及残留债务
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

保护文件不可写时交可审阅补丁与未完成项；禁止越界修Hook或降门槛。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

ESLint指出受保护Hook的4个既有问题，报告原始行号与最小补丁；本次修改文件单独lint通过，全量仍FAIL。

### 异常或反例

将Hook加入ignore后报告“质量门禁全部通过”。

## 8. 验证、工具和交付验收

适用工具：repository、eslint、stylelint、maven、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：lint-js、lint-css、java-verify、system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：所有高风险发现有可复现证据、拥有者与处置，复查同条件运行且未解决项不隐藏。

证据目录：.artifacts/agent-system/<task>/code-quality/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/quality-check.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/testing/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





