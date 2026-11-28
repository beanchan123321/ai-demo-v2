---
id: SPEC-INTERACTION-DESIGN
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: ui_ux_designer
---

# 交互规范

规划对象：Design；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

操作反馈、表单、弹层、异步和键盘交互。触发：新增交互或状态变化。责任单元：ui_ux_designer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：流程、状态表、组件和AC。

输出：事件状态表、反馈/焦点/恢复规则。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-INTERACTION-DESIGN-01 | MUST | 每个动作定义触发、前置、等待、成功、失败和取消 | 事件→状态→反馈可完整走查 |
| SPEC-INTERACTION-DESIGN-02 | MUST | 异步处理中防重复副作用，说明可取消性和重试行为 | 连点/慢响应/重试结果一致 |
| SPEC-INTERACTION-DESIGN-03 | MUST | 输入校验区分即时格式与提交业务校验，错误贴字段且可读 | 键盘定位首个错误 |
| SPEC-INTERACTION-DESIGN-04 | MUST | 模态框打开移动焦点，关闭回原触发点，Esc/遮罩按风险定义 | 焦点循环且背景不可操作 |
| SPEC-INTERACTION-DESIGN-05 | MUST | 状态变更用适当可访问通知，不以toast作为唯一长期错误信息 | 读屏和错误恢复检查 |
| SPEC-INTERACTION-DESIGN-06 | MUST | 破坏操作标明对象与影响，能撤销则定义时限/结果，不能假装撤销 | 取消/撤销无误作用 |
| SPEC-INTERACTION-DESIGN-07 | MUST | 路由离开、刷新和并发编辑定义草稿或丢失提示，按业务需求保留数据 | 未保存内容路径检查 |
| SPEC-INTERACTION-DESIGN-08 | MUST | 动效服从reduced-motion，不能阻断操作或制造不可停止闪烁 | 系统减弱动效时验证 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 列动作与状态转换，补慢网络和重复输入
3. 标注弹层焦点、错误定位和取消/重试
4. 用键盘及失败注入走查每个分支
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

未约定并发或取消语义不得只做视觉按钮；失败先修交互状态与真实行为差异。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

保存按钮loading时禁重复提交，失败后仍显示输入与字段错误；弹窗关闭把焦点送回“编辑”按钮。

### 异常或反例

保存失败却关闭弹窗显示成功，或打开弹窗后焦点仍在背景删除按钮。

## 8. 验证、工具和交付验收

适用工具：repository、figma、playwright、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：正常/等待/失败/取消/重复/键盘路径均有预期和证据，反馈与真实数据状态一致。

证据目录：.artifacts/agent-system/<task>/interaction-design/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/ui-design.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/interaction/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





