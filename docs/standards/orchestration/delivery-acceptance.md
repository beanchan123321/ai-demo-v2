---
id: SPEC-DELIVERY-ACCEPTANCE
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: main_orchestrator
---

# 交付验收规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

主控整合、交付完整性、独立验证与最终结论。触发：任务实现完成或阶段性交付。责任单元：main_orchestrator；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：有效任务包、全部实际文件、原始报告、输入输出摘要和批准记录。

输出：交付报告、独立验收报告、文件清单及未完成清单。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

证据缺失先补实际验证；无法补足则保留未验收，不以输出长度或文档数量替代。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

报告分别列21个治理测试通过、实际服务通过、全量ESLint因受保护Hook失败、59规范内容完成待批准。

### 异常或反例

命令只运行一个子集就写整个任务完成，或规范已写却自动标APPROVED。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：用户能独立查看完整交付、复跑验证、识别剩余风险和批准边界；无隐藏阻断。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





