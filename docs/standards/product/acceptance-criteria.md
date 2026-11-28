---
id: SPEC-ACCEPTANCE-CRITERIA
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: product_manager
---

# 验收标准规范

规划对象：Requirements；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

将需求转换为确定的输入、操作、预期及证据。触发：需求进入READY前或验收口径变化。责任单元：product_manager；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：REQ/STORY、边界/权限/失败状态。

输出：AC表、测试映射和未覆盖清单。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-ACCEPTANCE-CRITERIA-01 | MUST | 每个AC使用稳定ID并表达Given/When/Then或等价三要素 | 含明确前提、动作和唯一可判定期望 |
| SPEC-ACCEPTANCE-CRITERIA-02 | MUST | 正常与异常分开编号，不使用“正常/合理/友好”等模糊期望 | 检查结果可判PASS或FAIL |
| SPEC-ACCEPTANCE-CRITERIA-03 | MUST | 阈值附单位、样本、时段、环境、误差与数据来源 | 性能AC可由同条件复验 |
| SPEC-ACCEPTANCE-CRITERIA-04 | MUST | 权限AC覆盖未登录、无权、跨租户及对象归属，返回约定错误且无副作用 | 拒绝后数据/日志敏感性核对 |
| SPEC-ACCEPTANCE-CRITERIA-05 | MUST | 界面AC覆盖键盘、焦点、错误恢复、布局与视口，引用Figma节点 | 有节点/视口/状态和截图证据 |
| SPEC-ACCEPTANCE-CRITERIA-06 | MUST | 每个必需AC指定验证方法、原始产物和责任人 | 未注册自动化明确为人工检查 |
| SPEC-ACCEPTANCE-CRITERIA-07 | MUST | FAIL/BLOCKED/NOT_APPLICABLE分开；N/A需要范围依据 | 无工具/零用例不得标PASS |
| SPEC-ACCEPTANCE-CRITERIA-08 | MUST | 变更AC保留旧版本和批准来源，并重评关联实现及测试 | 不能为现有失败反向降低AC |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 从需求抽取成功、失败和边界条件
3. 为每个条件编写最小输入、预期与证据位置
4. 评审可测性，执行后记录期望实际和修复复验
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

期望冲突或指标缺失时保持NEEDS_REVIEW并定位业务决策；禁止让测试实现反过来定义业务。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

AC-HEALTH-404：给定/actuator/health返回404与JSON.status=UP，运行健康检查，期望命令退出非0且报告包含实际404。

### 异常或反例

“HTTP小于500即通过”使401、404误判成功；没有原始输出的“已人工验收”不成立。

## 8. 验证、工具和交付验收

适用工具：repository、ones、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：所有必需AC可复验，至少覆盖正例、反例、边界，AC→实现→测试→原始证据完整。

证据目录：.artifacts/agent-system/<task>/acceptance-criteria/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/requirement-analysis.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/product/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





