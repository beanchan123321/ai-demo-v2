---
id: SPEC-ACCEPTANCE-CRITERIA
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: product_manager
---

# 验收标准规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

将需求转换为确定的输入、操作、预期及证据。触发：需求进入READY前或验收口径变化。责任单元：product_manager；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：REQ/STORY、边界/权限/失败状态。

输出：AC表、测试映射和未覆盖清单。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

期望冲突或指标缺失时保持NEEDS_REVIEW并定位业务决策；禁止让测试实现反过来定义业务。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

AC-HEALTH-404：给定/actuator/health返回404与JSON.status=UP，运行健康检查，期望命令退出非0且报告包含实际404。

### 异常或反例

“HTTP小于500即通过”使401、404误判成功；没有原始输出的“已人工验收”不成立。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：所有必需AC可复验，至少覆盖正例、反例、边界，AC→实现→测试→原始证据完整。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/product/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





