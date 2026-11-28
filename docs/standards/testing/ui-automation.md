---
id: SPEC-UI-AUTOMATION
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: ai_test_engineer
---

# UI 自动化规范

规划对象：AI Test；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

真实浏览器用户行为自动化。触发：页面交互开发、回归或独立验收。责任单元：ai_test_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：可运行页面、Figma节点、AC和测试身份。

输出：Playwright测试、trace/截图和报告。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-UI-AUTOMATION-01 | MUST | 明确页面已存在且服务可达；HTTP请求测试不冒充浏览器UI测试 | 报告测试类型与实际页面 |
| SPEC-UI-AUTOMATION-02 | MUST | 优先role/label/test-id稳定定位，避免依赖像素或层级选择器 | 定位与可访问语义一致 |
| SPEC-UI-AUTOMATION-03 | MUST | 按用户事件断言结果，不只检查页面title/HTTP<500 | 登录错误页不能当业务成功 |
| SPEC-UI-AUTOMATION-04 | MUST | 使用条件等待与自动重试断言，不以固定sleep替代同步 | 慢网络下可重复 |
| SPEC-UI-AUTOMATION-05 | MUST | 身份/租户/数据隔离，测试清理只针对授权临时数据 | 重跑不污染其他测试 |
| SPEC-UI-AUTOMATION-06 | MUST | 失败保留trace、截图、控制台/网络错误并脱敏 | 报告含浏览器版本和视口 |
| SPEC-UI-AUTOMATION-07 | MUST | 覆盖键盘、焦点、表单错误、弹层和核心响应式状态 | 核心路径有正反例 |
| SPEC-UI-AUTOMATION-08 | MUST | 浏览器矩阵实跑才报告兼容，--list仅发现，零测试不通过 | 真实通过数与项目配置对应 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 确认页面入口和真实业务数据，核对Figma与AC
3. 编写核心成功/失败和键盘路径
4. 在目标浏览器运行并检查报告、trace和截图
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

当前没有Vue页面，不扩张健康HTTP测试结论；缺浏览器/服务则标未覆盖。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

有页面后通过getByRole定位“保存”，提交非法表单应聚焦错误，合法提交后显示真实记录。此为未来页面用例。

### 异常或反例

只测试page.title非空就声称功能/UI/Figma/响应式全部通过。

## 8. 验证、工具和交付验收

适用工具：repository、maven、playwright、newman、jmeter、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：e2e-list。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：实际浏览器交互与业务结果相符，负例有效、trace可查且浏览器/视口范围准确。

证据目录：.artifacts/agent-system/<task>/ui-automation/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/test-generation.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/testing/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





