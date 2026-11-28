---
id: SPEC-TEST-CASES
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: ai_test_engineer
---

# 测试用例规范

规划对象：AI Test；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

可重复的用例、数据、断言和证据。触发：生成、维护或评审用例。责任单元：ai_test_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：AC、状态/权限/边界和历史缺陷。

输出：用例表、数据集、执行与缺陷映射。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-TEST-CASES-01 | MUST | 用例唯一ID关联AC/风险，包含前提、输入、步骤、预期和清理 | 独立接手者可执行 |
| SPEC-TEST-CASES-02 | MUST | 正例与负例分开，采用边界值/等价类而非堆重复样本 | 用例差异有覆盖意义 |
| SPEC-TEST-CASES-03 | MUST | 断言检查状态码、结构、关键值及副作用，不仅检查不抛错 | 错误数据必失败 |
| SPEC-TEST-CASES-04 | MUST | 测试数据无生产敏感内容，租户/身份/时间可控 | 数据来源与隔离说明 |
| SPEC-TEST-CASES-05 | MUST | 用例互相独立不依赖执行顺序，资源命名唯一 | 并行/重跑结果一致 |
| SPEC-TEST-CASES-06 | MUST | 涉及时间和随机明确固定时钟/seed或容差，禁止脆弱sleep | 重复执行无偶发失败 |
| SPEC-TEST-CASES-07 | MUST | 自动化失败保留期望/实际、日志/trace和输入，敏感值脱敏 | 证据可定位 |
| SPEC-TEST-CASES-08 | MUST | 测试本身须有反向验证，删除关键条件应能被用例发现 | 用坏响应或故障注入验证有效性 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 把AC转成正例、反例和边界数据
3. 明确每步可观察结果和副作用检查
4. 执行并用已知坏输入确认测试确实失败
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

测试失败先分应用缺陷/用例缺陷/环境，不能直接重试到通过。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

健康用例包含200/UP两种JSON媒体正例及401/404/503/DOWN/坏JSON/text负例，验证真实命令退出码。

### 异常或反例

test(() => expect(true).toBe(true))或只检查返回对象存在。

## 8. 验证、工具和交付验收

适用工具：repository、maven、playwright、newman、jmeter、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-tests、health-regression。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：全部用例有AC、输入和明确预期，关键反例证明确实可捕获缺陷。

证据目录：.artifacts/agent-system/<task>/test-cases/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/test-generation.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/testing/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





