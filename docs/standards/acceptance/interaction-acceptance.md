---
id: SPEC-INTERACTION-ACCEPTANCE
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: acceptance
---

# 交互验收规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

输入、反馈、异步、弹层和恢复行为的独立验收。触发：交互功能完成或缺陷复测。责任单元：acceptance；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：交互状态表、AC、运行页面和权限数据。

输出：逐路径结果、录屏/trace和缺陷。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-INTERACTION-ACCEPTANCE-01 | MUST | 按触发→等待→成功/失败/取消完整验证，不止点击后有响应 | 每转换有实际结果 |
| SPEC-INTERACTION-ACCEPTANCE-02 | MUST | 连点/重复提交不产生额外副作用，重试符合幂等约定 | 数据和请求次数核对 |
| SPEC-INTERACTION-ACCEPTANCE-03 | MUST | 表单错误可定位可修正，不丢合法输入且读屏可获知 | 键盘及错误恢复检查 |
| SPEC-INTERACTION-ACCEPTANCE-04 | MUST | 弹层焦点进入/循环/退出正确，Esc/遮罩符合风险设计 | 焦点与背景不可操作验证 |
| SPEC-INTERACTION-ACCEPTANCE-05 | MUST | 慢请求、乱序、断网和返回导航不产生过期状态 | 故障注入和竞态重现 |
| SPEC-INTERACTION-ACCEPTANCE-06 | MUST | 权限/只读/禁用状态与真实服务端结果一致 | 绕过UI拒绝仍正确 |
| SPEC-INTERACTION-ACCEPTANCE-07 | MUST | 操作反馈与数据实际一致，toast不代替持久错误 | 成功/失败与真实数据核对 |
| SPEC-INTERACTION-ACCEPTANCE-08 | MUST | 动效、触控、键盘和reduced-motion按需求覆盖 | 输入方式与未测范围记录 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 从状态表枚举核心和异常转换
3. 独立执行慢网、重复、焦点与恢复路径
4. 核对副作用和反馈，复测修复后的相同场景
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

无可运行页面标阻塞；不能用设计原型交互代替应用行为验收。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

保存失败保留输入并聚焦错误；取消弹窗不发写请求且焦点回触发按钮。

### 异常或反例

弹窗关闭便判成功，实际上请求500且输入全部丢失。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：核心/失败/取消/重复/竞态/键盘转换有真实证据且无错误副作用。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





