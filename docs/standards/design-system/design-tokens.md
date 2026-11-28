---
id: SPEC-DESIGN-TOKENS
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: ui_ux_designer
---

# Design Tokens

规划对象：Design；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

设计变量与代码变量的命名、层级、主题和治理。触发：新视觉值、主题或令牌变化。责任单元：ui_ux_designer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：现有Figma变量、CSS变量、TOK-01和组件需求。

输出：令牌字典、Figma/代码映射和迁移说明。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DESIGN-TOKENS-01 | MUST | 区分原始值、语义值和组件值，业务代码优先语义令牌 | 查无绕过语义层的新增硬编码 |
| SPEC-DESIGN-TOKENS-02 | MUST | 命名表达用途和状态如color.text.error，不绑定具体页面或色相 | 同用途跨页面复用 |
| SPEC-DESIGN-TOKENS-03 | MUST | 记录类型、单位、默认、主题、来源、用途和废弃替代 | 字典字段完整且引用可解析 |
| SPEC-DESIGN-TOKENS-04 | MUST | Figma变量与CSS变量一一映射，主题切换同时覆盖前景和背景 | 主题组合对比度检查 |
| SPEC-DESIGN-TOKENS-05 | MUST | 间距/排版/圆角采用项目批准尺度，不自行引入新尺度 | 新值有理由和批准状态 |
| SPEC-DESIGN-TOKENS-06 | MUST | 令牌变更列出受影响组件、对比度与迁移，旧名废弃保兼容期 | 引用查找无悬空名称 |
| SPEC-DESIGN-TOKENS-07 | MUST | TOK-01检查设计合规，Stylelint检查语法，两者分别记录 | Stylelint通过不代替令牌审查 |
| SPEC-DESIGN-TOKENS-08 | MUST | 没有令牌自动门禁脚本时明确人工映射检查，不虚构检测命令 | 报告写明检查文件和步骤 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 盘点实际变量和硬编码，建立来源映射
3. 补齐语义和状态，提出需新增的值及影响
4. 检查主题、对比度、引用和迁移，提交设计系统评审
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

不可访问设计变量标未核验；无批准不得将建议色板批量覆盖现有设计。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

color.text.error映射CSS --color-text-error，组件仅引用该变量；主题模式分别提供颜色并验算背景组合。

### 异常或反例

把每页颜色分别定义成page1-red/page2-red，或用Stylelint无错误宣称TOK-01已通过。

## 8. 验证、工具和交付验收

适用工具：repository、figma、playwright、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：新增令牌有类型/用途/映射/主题/状态，引用闭合且变更影响和正反例可复验。

证据目录：.artifacts/agent-system/<task>/design-tokens/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/ui-design.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/design-system/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





