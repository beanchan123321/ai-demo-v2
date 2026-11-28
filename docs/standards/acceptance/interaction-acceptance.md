---
id: SPEC-INTERACTION-ACCEPTANCE
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: acceptance
---

# 交互验收规范

规划对象：Acceptance；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

输入、反馈、异步、弹层和恢复行为的独立验收。触发：交互功能完成或缺陷复测。责任单元：acceptance；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：交互状态表、AC、运行页面和权限数据。

输出：逐路径结果、录屏/trace和缺陷。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

无可运行页面标阻塞；不能用设计原型交互代替应用行为验收。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

保存失败保留输入并聚焦错误；取消弹窗不发写请求且焦点回触发按钮。

### 异常或反例

弹窗关闭便判成功，实际上请求500且输入全部丢失。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system、playwright、newman、figma。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：核心/失败/取消/重复/竞态/键盘转换有真实证据且无错误副作用。

证据目录：.artifacts/agent-system/<task>/interaction-acceptance/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/responsive-check.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





