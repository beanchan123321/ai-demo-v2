---
id: SPEC-CODE-QUALITY
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: code_reviewer
---

# 代码质量规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

静态问题、复杂度、重复和可维护性的定位与闭环。触发：变更审查、静态检查失败或债务治理。责任单元：code_reviewer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：diff、基线、工具配置和原始报告。

输出：有位置与影响的发现、修复任务及复查记录。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

保护文件不可写时交可审阅补丁与未完成项；禁止越界修Hook或降门槛。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

ESLint指出受保护Hook的4个既有问题，报告原始行号与最小补丁；本次修改文件单独lint通过，全量仍FAIL。

### 异常或反例

将Hook加入ignore后报告“质量门禁全部通过”。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：所有高风险发现有可复现证据、拥有者与处置，复查同条件运行且未解决项不隐藏。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/testing/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





