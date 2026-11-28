---
id: SPEC-CODE-REVIEW
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: code_reviewer
---

# Code Review 规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

独立代码审查、风险发现和修复复核。触发：实现完成、缺陷修复或交付前。责任单元：code_reviewer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：任务包、完整diff、AC、源码和执行证据。

输出：分级发现、审查范围、结论及复查。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

证据版本过期或范围不足时NEEDS_REVIEW；不凭子Agent回复确认完成。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

报告指出runner只跑命令子集仍误判完成，提供复现包、预期PARTIAL和实际状态，修复后独立复验。

### 异常或反例

“代码看起来不错”无范围和测试，或自己改实现后签独立验收。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：所有阻断发现已修复并复查，审查范围/版本/未覆盖和证据完整。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/testing/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





