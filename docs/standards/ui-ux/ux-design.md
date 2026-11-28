---
id: SPEC-UX-DESIGN
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: ui_ux_designer
---

# UX 设计规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

用户旅程、信息架构、任务效率与可访问性。触发：新流程、导航变化或体验问题。责任单元：ui_ux_designer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：用户目标、业务流程、角色权限和证据。

输出：任务路径、信息架构、原型及可用性检查。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-UX-DESIGN-01 | MUST | 从用户目标定义主路径、次路径与结束条件，不以菜单数量代表范围 | 每路径关联REQ/AC |
| SPEC-UX-DESIGN-02 | MUST | 导航和术语与业务一致，说明当前位置、返回与保留状态 | 可从深链接进入并恢复任务 |
| SPEC-UX-DESIGN-03 | MUST | 先呈现关键动作和反馈，复杂步骤说明进度/保存状态 | 等待与离开后状态可理解 |
| SPEC-UX-DESIGN-04 | MUST | 表单显示必填、格式、示例和贴近字段错误，不清空已填有效数据 | 错误提交和重试走查 |
| SPEC-UX-DESIGN-05 | MUST | 高影响操作说明对象/影响和恢复条件，确认仅用于确有损失动作 | 取消不产生副作用 |
| SPEC-UX-DESIGN-06 | MUST | 支持键盘顺序、可见焦点、语义标签和读屏，视觉顺序与操作顺序一致 | 无鼠标完成核心路径 |
| SPEC-UX-DESIGN-07 | MUST | 权限不足、空数据、网络失败提供可执行下一步 | 每失败状态至少一个有效恢复动作 |
| SPEC-UX-DESIGN-08 | MUST | 体验结论来自走查/用户证据，标样本与局限，不虚构用户研究 | 证据日期、任务、参与者范围明确 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 梳理用户路径和内容层级，定位中断点
3. 原型覆盖错误恢复、键盘和权限差异
4. 用真实任务走查记录成功率/阻塞点，反馈到AC
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

无用户研究则标专家走查/假设，不把个人偏好写成已证实需求。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

上传失败保留所选文件与合法表单值，显示原因和重试；用户能返回列表并看到仍在处理的状态。

### 异常或反例

接口超时只显示“发生错误”，刷新后丢失全部输入和处理进度。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：核心任务从入口到结果可完成，异常可恢复，键盘可达且每个体验结论有来源或明确假设。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/ui-ux/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





