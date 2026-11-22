---
id: SPEC-DELIVERY-ACCEPTANCE
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: main_orchestrator
---

# 交付验收规范

规划对象：Main Orchestrator；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

主控整合、交付完整性、独立验证与最终结论。触发：任务实现完成或阶段性交付。责任单元：main_orchestrator；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：有效任务包、全部实际文件、原始报告、输入输出摘要和批准记录。

输出：交付报告、独立验收报告、文件清单及未完成清单。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DELIVERY-ACCEPTANCE-01 | MUST | 交付逐AC映射实现文件、验证命令、期望/实际和证据；摘要不能代替原始输出。 | 随机AC可追到可读日志和当前文件。 |
| SPEC-DELIVERY-ACCEPTANCE-02 | MUST | 分别记录modified/new与实际原因；包含未跟踪文件，不只git diff。 | 文件清单与目录/内容摘要一致。 |
| SPEC-DELIVERY-ACCEPTANCE-03 | MUST | 命令状态、任务状态、标准审批状态三者分开；COMMANDS_PASS不等于任务PASS。 | runner子集显示PARTIAL，task_status保持NEEDS_REVIEW。 |
| SPEC-DELIVERY-ACCEPTANCE-04 | MUST | 缺必需命令、交付文件、有效测试发现数或输入漂移，均不能完整验收。 | 负例测试覆盖并检查manifest。 |
| SPEC-DELIVERY-ACCEPTANCE-05 | MUST | 独立验收者未参与同一实现，重新读取实际文件和原始证据，必要时重跑。 | 报告有执行者、范围、命令和发现，不是复制作者总结。 |
| SPEC-DELIVERY-ACCEPTANCE-06 | MUST | 全量门禁有FAIL时总体标NEEDS_REVIEW或FAIL，局部成功仍单列。 | 最终结论不出现“全部通过”掩盖Hook lint失败。 |
| SPEC-DELIVERY-ACCEPTANCE-07 | MUST | 风险记录现有问题/本次引入/环境缺口与下一步；不制造安全或完成保证。 | UNFINISHED有负责人和可执行后续。 |
| SPEC-DELIVERY-ACCEPTANCE-08 | MUST | 明确未执行Git/生产发布，原始证据.artifacts归档；默认target产物复制不擅改框架。 | 归档hash与报告一致，可复跑。 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 检查文件、日志、发现数、摘要和AC完整性。
3. 组织独立复核，缺项修复后只重跑相关检查。
4. 整合工具/标准/Workflow/真实任务/未完成清单，明确当前总状态。
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

证据缺失先补实际验证；无法补足则保留未验收，不以输出长度或文档数量替代。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

报告分别列21个治理测试通过、实际服务通过、全量ESLint因受保护Hook失败、59规范内容完成待批准。

### 异常或反例

命令只运行一个子集就写整个任务完成，或规范已写却自动标APPROVED。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system、jira、notion。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：用户能独立查看完整交付、复跑验证、识别剩余风险和批准边界；无隐藏阻断。

证据目录：.artifacts/agent-system/<task>/delivery-acceptance/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





