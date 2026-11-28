---
id: SPEC-TEST-STRATEGY
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: ai_test_engineer
---

# 测试策略规范

规划对象：AI Test；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

按风险安排单元、集成、API、UI、性能与安全验证。触发：新需求、回归范围或验收计划。责任单元：ai_test_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：REQ/AC、架构风险、变更范围和环境。

输出：风险矩阵、层次策略、数据/环境和退出条件。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

环境阻塞不改期望；不为低影响文档变更机械添加业务测试。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

健康检查修复用真实Playwright正反例、真实jar和Newman交叉验证；没有页面则不包含UI视觉通过。

### 异常或反例

只用mock HTTP200并把结果写成真实服务E2E全通过。

## 8. 验证、工具和交付验收

适用工具：repository、maven、playwright、newman、jmeter、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-tests、health-regression、e2e-list。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：关键风险都有可执行验证或明确阻塞依据，测试层次、数据和退出条件可复验。

证据目录：.artifacts/agent-system/<task>/test-strategy/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/test-generation.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/testing/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





