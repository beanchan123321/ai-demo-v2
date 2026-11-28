---
id: SPEC-TEST-STRATEGY
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: ai_test_engineer
---

# 测试策略规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

按风险安排单元、集成、API、UI、性能与安全验证。触发：新需求、回归范围或验收计划。责任单元：ai_test_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：REQ/AC、架构风险、变更范围和环境。

输出：风险矩阵、层次策略、数据/环境和退出条件。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-TEST-STRATEGY-01 | MUST | AC和风险驱动测试层次，避免所有验证都堆E2E | 每风险有合适层次与理由 |
| SPEC-TEST-STRATEGY-02 | MUST | 区分单元、集成、服务API和浏览器交互，mock明确标识 | 报告不得混用实际与替身 |
| SPEC-TEST-STRATEGY-03 | MUST | 定义测试环境、数据、依赖、版本与隔离方法 | 他人可复建条件 |
| SPEC-TEST-STRATEGY-04 | MUST | 正常、边界、失败、权限、并发、重试覆盖按风险选择 | 覆盖矩阵无关键漏项 |
| SPEC-TEST-STRATEGY-05 | MUST | 入口/退出条件包括必需测试、阻断缺陷与未覆盖接受依据 | 未执行不算通过 |
| SPEC-TEST-STRATEGY-06 | MUST | 自动生成用例先人工/独立审查断言和业务期望，禁止镜像实现 | 每断言能抓真实失败 |
| SPEC-TEST-STRATEGY-07 | MUST | 性能预算和安全范围先定，v1脚本不可直接当v2有效负载 | 端点和负载核对 |
| SPEC-TEST-STRATEGY-08 | MUST | 当前无Failsafe/ArchUnit执行及Vue测试框架须列能力缺口 | POM/scripts事实验证 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 从diff和AC识别高风险失效模式
3. 选最小有效验证组合与测试数据/环境
4. 明确退出条件并把未覆盖写入交付
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

环境阻塞不改期望；不为低影响文档变更机械添加业务测试。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

健康检查修复用真实Playwright正反例、真实jar和Newman交叉验证；没有页面则不包含UI视觉通过。

### 异常或反例

只用mock HTTP200并把结果写成真实服务E2E全通过。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：关键风险都有可执行验证或明确阻塞依据，测试层次、数据和退出条件可复验。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/testing/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





