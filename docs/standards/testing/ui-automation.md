---
id: SPEC-UI-AUTOMATION
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: ai_test_engineer
---

# UI 自动化规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

真实浏览器用户行为自动化。触发：页面交互开发、回归或独立验收。责任单元：ai_test_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：可运行页面、Figma节点、AC和测试身份。

输出：Playwright测试、trace/截图和报告。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

当前没有Vue页面，不扩张健康HTTP测试结论；缺浏览器/服务则标未覆盖。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

有页面后通过getByRole定位“保存”，提交非法表单应聚焦错误，合法提交后显示真实记录。此为未来页面用例。

### 异常或反例

只测试page.title非空就声称功能/UI/Figma/响应式全部通过。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：实际浏览器交互与业务结果相符，负例有效、trace可查且浏览器/视口范围准确。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/testing/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





